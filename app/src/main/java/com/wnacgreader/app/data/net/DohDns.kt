package com.wnacgreader.app.data.net

import android.util.Log
import java.net.InetAddress
import java.net.UnknownHostException
import java.nio.ByteBuffer
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 带 DoH 兜底的 DNS 解析器。
 *
 * ## 为什么是「系统 DNS 优先」而不是 DoH 优先
 *
 * 实测（2026-09-17，本机网络）：
 * - `1.1.1.1` / `8.8.8.8` / `dns.google` **全部超时**，DoH 优先会让每次解析先白等一轮超时
 * - 国内 DoH（alidns / doh.pub / 360）可达
 * - 而真正不可达的 `*.wnacg.download`，在干净解析器下返回的是 **NXDOMAIN** ——
 *   它**根本不存在**，DoH 也拿不到东西（这也正是必须做图片域名替换的原因）
 * - 反过来，API 线路与图片域名 `qy0.ru` **系统 DNS 就能正常解析**
 *
 * 所以 DoH 的定位是**异常网络的兜底**，不是主路径。
 *
 * ## 实现要点
 * - 端点**可配置**，逐个尝试，全失败才抛 [UnknownHostException]
 * - 结果带 TTL 缓存，不每次请求都打 DoH
 * - 解析 DoH 端点自身用的是 [bootstrap]（系统 DNS），避免死循环
 * - [client] 必须是**不挂本 Dns 的**独立 OkHttpClient
 */
class DohDns(
    private val client: OkHttpClient,
    initialEndpoints: List<String> = DEFAULT_ENDPOINTS,
    private val bootstrap: Dns = Dns.SYSTEM,
    private val ttlMillis: Long = DEFAULT_TTL_MILLIS,
) : Dns {

    /** 端点可在运行时替换（用户在设置里改）。 */
    @Volatile
    var endpoints: List<String> = initialEndpoints
        private set

    fun updateEndpoints(list: List<String>) {
        if (list.isNotEmpty()) endpoints = list
    }

    private class Entry(val addresses: List<InetAddress>, val expiresAt: Long)

    private val cache = ConcurrentHashMap<String, Entry>()

    /**
     * 清空解析缓存。
     *
     * 已解析的条目本来就会按 TTL 过期，所以这不是修 bug —— 是给「换了端点」和
     * 「手动重试解析」这类**显式动作**用的：环境变了就该立刻重新解析，
     * 而不是最多再等 5 分钟。
     */
    fun clearCache() {
        cache.clear()
    }

    override fun lookup(hostname: String): List<InetAddress> {
        val now = System.currentTimeMillis()
        cache[hostname]?.let { if (it.expiresAt > now) return it.addresses else cache.remove(hostname) }

        // ① 系统 DNS —— 主路径，快且在本机网络下完全够用
        runCatching { bootstrap.lookup(hostname) }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() }
            ?.let { return put(hostname, it) }

        // ② DoH 兜底 —— 逐个端点尝试
        for (endpoint in endpoints) {
            val addrs = runCatching { resolveViaDoh(endpoint, hostname) }
                .onFailure { Log.d(TAG, "DoH $endpoint 解析 $hostname 失败: ${it.message}") }
                .getOrNull()
            if (!addrs.isNullOrEmpty()) {
                Log.i(TAG, "系统 DNS 失败，DoH $endpoint 解析 $hostname -> $addrs")
                return put(hostname, addrs)
            }
        }

        throw UnknownHostException("$hostname 解析失败（系统 DNS 与 ${endpoints.size} 个 DoH 端点均无结果）")
    }

    private fun put(hostname: String, addresses: List<InetAddress>): List<InetAddress> {
        cache[hostname] = Entry(addresses, System.currentTimeMillis() + ttlMillis)
        return addresses
    }

    private fun resolveViaDoh(endpoint: String, hostname: String): List<InetAddress> {
        // 先 A 记录；没有再退 AAAA
        query(endpoint, hostname, TYPE_A).takeIf { it.isNotEmpty() }?.let { return it }
        return query(endpoint, hostname, TYPE_AAAA)
    }

    private fun query(endpoint: String, hostname: String, type: Int): List<InetAddress> {
        val dns = Base64.getUrlEncoder().withoutPadding().encodeToString(buildQuery(hostname, type))
        val url = endpoint + (if (endpoint.contains('?')) "&" else "?") + "dns=$dns"
        val request = Request.Builder()
            .url(url)
            .header("Accept", DNS_MESSAGE)
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw UnknownHostException("DoH $endpoint 返回 HTTP ${response.code}")
            // 先看 Content-Type：DoH 端点被劫持时可能返回 HTML 而不是 dns-message
            if (response.header("Content-Type")?.startsWith(DNS_MESSAGE) == false) {
                throw UnknownHostException("DoH $endpoint 返回了非 dns-message 内容")
            }
            return parseAnswers(response.body.bytes())
        }
    }

    // ---- DNS wire format（RFC 1035 / RFC 8484）----

    private fun buildQuery(hostname: String, type: Int): ByteArray {
        val labels = hostname.trimEnd('.').split('.')
        val size = 12 + labels.sumOf { it.length + 1 } + 1 + 4
        val buf = ByteBuffer.allocate(size)
        buf.putShort(nextId())              // ID
        buf.putShort(0x0100)                // RD=1（期望递归）
        buf.putShort(1)                     // QDCOUNT
        buf.putShort(0)                     // ANCOUNT
        buf.putShort(0)                     // NSCOUNT
        buf.putShort(0)                     // ARCOUNT
        for (label in labels) {
            val b = label.toByteArray(Charsets.US_ASCII)
            buf.put(b.size.toByte())
            buf.put(b)
        }
        buf.put(0)                          // QNAME 结束
        buf.putShort(type.toShort())
        buf.putShort(1)                     // QCLASS = IN
        return buf.array()
    }

    private fun parseAnswers(buf: ByteArray): List<InetAddress> {
        if (buf.size < 12) return emptyList()
        val bb = ByteBuffer.wrap(buf)
        bb.position(2)
        val flags = bb.short.toInt() and 0xFFFF
        if (flags and 0x8000 == 0) return emptyList()       // QR=0，不是响应
        val rcode = flags and 0x000F
        val qdCount = bb.short.toInt() and 0xFFFF
        val anCount = bb.short.toInt() and 0xFFFF
        bb.short; bb.short                                   // NSCOUNT / ARCOUNT
        if (rcode != 0) return emptyList()                   // NXDOMAIN / SERVFAIL 等

        repeat(qdCount) { skipName(bb); bb.position(bb.position() + 4) }  // 跳过 question（type+class）

        val result = ArrayList<InetAddress>(anCount)
        repeat(anCount) {
            skipName(bb)
            if (bb.remaining() < 10) return result
            val type = bb.short.toInt() and 0xFFFF
            bb.short                                          // CLASS
            bb.int                                            // TTL
            val rdLength = bb.short.toInt() and 0xFFFF
            if (bb.remaining() < rdLength) return result
            if ((type == TYPE_A && rdLength == 4) || (type == TYPE_AAAA && rdLength == 16)) {
                val addr = ByteArray(rdLength)
                bb.get(addr)
                result += InetAddress.getByAddress(addr)
            } else {
                bb.position(bb.position() + rdLength)
            }
        }
        return result
    }

    /** 跳过域名，处理 0xC0 压缩指针（指针占 2 字节且即结束）。 */
    private fun skipName(bb: ByteBuffer) {
        while (bb.hasRemaining()) {
            val len = bb.get().toInt() and 0xFF
            if (len == 0) return
            if (len and 0xC0 == 0xC0) { bb.get(); return }
            bb.position(bb.position() + len)
        }
    }

    private fun nextId(): Short = (idCounter.getAndIncrement() and 0xFFFF).toShort()

    private val idCounter = java.util.concurrent.atomic.AtomicInteger(1)

    companion object {
        private const val TAG = "DohDns"
        private const val TYPE_A = 1
        private const val TYPE_AAAA = 28
        private const val DNS_MESSAGE = "application/dns-message"
        private const val DEFAULT_TTL_MILLIS = 5 * 60 * 1000L

        /**
         * 国内端点在前（实测可达），`1.1.1.1` 兜底放最后
         * —— 官方 App 字符串表里只有它，但在本机网络下不可达。
         */
        val DEFAULT_ENDPOINTS = listOf(
            "https://dns.alidns.com/dns-query",
            "https://doh.pub/dns-query",
            "https://doh.360.cn/dns-query",
            "https://1.1.1.1/dns-query",
        )
    }
}

/**
 * 把用户在设置页手敲的一行整理成一个端点，**整理不出来就返回 `null`**。
 *
 * 「整理」只有两件事：
 *
 * 1. 去掉首尾空白；空串 → `null`
 * 2. **没写协议就补 `https://`** —— 输入法是英文的，没人会自觉敲那八个字符，
 *    而缺了协议的地址在 OkHttp 里会直接抛 `IllegalArgumentException`，
 *    症状是「加进去了但解析从来没成功过」，非常难查
 *
 * 抽成顶层纯函数是为了能单测 —— 它守着「用户敲进来的字符串」变成「真实请求的 URL」
 * 这一步，是这一页唯一会产生畸形数据的地方。
 *
 * ⚠️ **不校验主机名、不校验路径**。DoH 端点是什么形状由服务端说了算，
 * 这里拦一道只会挡住将来可能合法的写法（比如带端口的 `https://host:8443/dns-query`）。
 * 敲错了的症状是「这个端点永远解析失败，后面的接着用」—— 那是可接受的失败方式。
 */
internal fun normalizeDohEndpoint(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
        trimmed
    } else {
        "https://$trimmed"
    }
}
