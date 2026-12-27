package com.nekotoon.app.data.net

import com.nekotoon.app.data.backup.BackupDay
import com.nekotoon.app.data.backup.BackupPart
import com.nekotoon.app.data.backup.backupDays
import java.io.IOException
import java.io.StringReader
import java.net.URLDecoder
import java.time.LocalDate
import java.util.Base64
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.Buffer
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource

/**
 * WebDAV 上的一次失败。
 *
 * [status] 是 HTTP 状态码，**网络层失败（连不上 / 超时 / DNS）时为 `null`** ——
 * 调用方靠它区分「服务器说了不」和「根本没连上」。
 * [message] 是可以直接显示给用户的整句。
 */
class WebdavException(
    message: String,
    val status: Int? = null,
    cause: Throwable? = null,
) : Exception(message, cause)

/** 服务器上的一份备份。[sizeBytes] 来自 `getcontentlength`，服务器不给就是 `null`。 */
data class RemoteBackup(val name: String, val sizeBytes: Long?)

/** 服务器上的一个子文件夹。[url] 是**可以直接拿去再列举**的绝对地址。 */
data class RemoteFolder(val name: String, val url: String)

/**
 * 读回来的内容 + 响应头里的 `Content-Encoding`。
 *
 * 带上编码是给**回读校验失败**时用的：OkHttp 只对 gzip / deflate 做透明解压，
 * 服务器用了别的编码时校验会不过，而从状态码上看不出原因（见 [writeNotVerifiedMessage]）。
 */
class Fetched(val bytes: ByteArray, val contentEncoding: String?)

private val XML_MEDIA = "application/xml; charset=utf-8".toMediaType()
private val BINARY_MEDIA = "application/octet-stream".toMediaType()

/** PROPFIND 的响应体跟着目录里的文件数走（几千个文件时可能几 MB），必须限长。 */
private const val MAX_PROPFIND_BYTES = 4L * 1024 * 1024

/** 备份文件本身也不受我们控制（服务器上那份可能是用户手改过的）。 */
private const val MAX_FILE_BYTES = 32L * 1024 * 1024

private val PROPFIND_BODY = """
    <?xml version="1.0" encoding="utf-8"?>
    <D:propfind xmlns:D="DAV:">
      <D:prop>
        <D:displayname/>
        <D:getcontentlength/>
        <D:resourcetype/>
      </D:prop>
    </D:propfind>
""".trimIndent()

/**
 * 一个最小的 WebDAV 客户端：只做本功能需要的六个动作。
 *
 * ## 认证只有 Basic
 *
 * 手动拼 `Authorization` 头而**不用 `Credentials.basic()`** —— 后者在密码含 `:`
 * 时会直接抛异常，而各家网盘的「应用密码」里出现冒号是常事。
 * 用 `java.util.Base64` 而不是 `android.util.Base64`（同 `AppLock.kt` 的理由：纯 JVM 可测）。
 *
 * 凭据按 RFC 7617 用 **UTF-8** 编码。
 *
 * ## ⚠️ 不设 `Accept-Encoding`
 *
 * OkHttp 默认发 `Accept-Encoding: gzip`，并对 gzip / deflate **透明解压** ——
 * `response.body` 拿到的就是原文。回读校验比的是解压之后的字节，可比。
 *
 * **一旦自己设了 `Accept-Encoding: identity`，OkHttp 就会关掉透明解压**，
 * 服务器若强行 gzip，我们反而会拿到压缩字节、校验必然假失败。所以这里一个字都不设。
 *
 * ## 响应体一律限长
 *
 * 不做无上限的 `body.bytes()`。两个上限见 [MAX_PROPFIND_BYTES] / [MAX_FILE_BYTES]。
 */
class WebdavClient(
    private val client: OkHttpClient,
    private val config: WebdavConfig,
) {

    private val auth: String = "Basic " + Base64.getEncoder()
        .encodeToString("${config.user}:${config.password}".toByteArray(Charsets.UTF_8))

    /** 配置校验：目录在不在、认证过不过、是不是 WebDAV。 */
    suspend fun probe() {
        propfind(baseUrl(), depth = 0)
    }

    /** 列出目录下的全部条目。调用方负责过滤（见 [parsePropfind]）。 */
    suspend fun list(): List<RemoteBackup> = parsePropfind(propfind(baseUrl(), depth = 1))

    suspend fun listDays(): List<BackupDay> {
        val root = baseUrl()
        val xml = propfind(root, depth = 1)
        return backupDays(
            parsePropfind(xml).map { it.name },
            parsePropfindFolders(xml, root.toString()).map { it.name },
        )
    }

    /** 子目录始终从用户配置的根地址构造。 */
    fun forDate(date: LocalDate): WebdavClient {
        val url = childUrl(config.base, date.toString()) ?: throw WebdavException("服务器地址无效")
        return WebdavClient(client, config.copy(base = url))
    }

    suspend fun dateExists(date: LocalDate): Boolean {
        try {
            forDate(date).probe()
            return true
        } catch (e: WebdavException) {
            if (e.status == 404) return false
            throw e
        }
    }

    /** 另一台设备可能在预览后创建同一天的目录。 */
    suspend fun ensureDate(date: LocalDate) {
        try {
            mkcol(config.base, date.toString())
        } catch (e: WebdavException) {
            if (e.status != 405) throw e
            forDate(date).probe()
        }
    }

    suspend fun listParts(): Set<BackupPart> {
        val xml = propfind(baseUrl(), depth = 1)
        val names = parsePropfind(xml) { name -> BackupPart.entries.any { it.filename == name } }
        return BackupPart.entries.filterTo(linkedSetOf()) { part -> names.any { it.name == part.filename } }
    }

    /**
     * 列出 [url] 下的**子文件夹** —— 「选择文件夹」那个浏览页用它。
     *
     * 参数是完整的绝对地址而不是相对于 [config] 的路径：浏览页是在用户选的入口地址下面
     * 逐层往下走的，每一层拿的都是上一层的 [RemoteFolder.url]。
     */
    suspend fun listFolders(url: String): List<RemoteFolder> {
        val target = collectionUrl(url) ?: throw WebdavException("服务器地址无效")
        val http = target.toHttpUrlOrNull() ?: throw WebdavException("服务器地址无效")
        return parsePropfindFolders(propfind(http, depth = 1), target)
    }

    /**
     * 新建一个文件夹（`MKCOL`）。返回**新文件夹的地址**，调用方可以直接拿它当当前目录。
     *
     * ⚠️ **405 在这里的含义和别处不一样。** RFC 4918 §9.3.1 规定：MKCOL 的目标已经存在时
     * 回 **405**（不是 409，409 是「中间的层级不存在」）。而 405 在别处是
     * 「这个地址不是 WebDAV 服务」。所以这一条特殊处理放在**这里**，不污染通用映射——
     * 用一句「这个地址不是 WebDAV 服务」去回答「我已经有这个文件夹了」是最糟的。
     */
    suspend fun mkcol(parentUrl: String, name: String): String {
        val target = childUrl(parentUrl, name) ?: throw WebdavException("文件夹名用不了")
        val http = target.toHttpUrlOrNull() ?: throw WebdavException("服务器地址无效")
        val request = Request.Builder()
            .url(http)
            .header("Authorization", auth)
            .method("MKCOL", null)
            .build()
        withResponse(request) { response ->
            when {
                response.isSuccessful -> Unit
                response.code == 405 ->
                    throw WebdavException("已经有一个叫「$name」的文件夹了", status = 405)
                else -> throw httpFailure(response)
            }
        }
        return target
    }

    suspend fun get(name: String): Fetched {
        val request = Request.Builder()
            .url(fileUrl(name))
            .header("Authorization", auth)
            .get()
            .build()
        return withResponse(request) { response ->
            response.requireSuccess()
            Fetched(
                bytes = response.readCapped(MAX_FILE_BYTES),
                contentEncoding = response.header("Content-Encoding"),
            )
        }
    }

    suspend fun put(name: String, bytes: ByteArray) {
        val request = Request.Builder()
            .url(fileUrl(name))
            .header("Authorization", auth)
            .put(bytes.toRequestBody(BINARY_MEDIA))
            .build()
        withResponse(request) { it.requireSuccess() }
    }

    /**
     * `MOVE` + `Overwrite: T`：服务端直接把临时文件改成正式名。
     *
     * 服务器不支持时抛 [WebdavException]，`status` 是 405 或 501 —— 调用方据此
     * 回落到「PUT 正式名 + 失败则回滚」那条路（见 `BackupRepo`）。
     */
    suspend fun move(from: String, to: String) {
        val destination = webdavFileUrl(config.base, to) ?: throw WebdavException("服务器地址无效")
        val request = Request.Builder()
            .url(fileUrl(from))
            .header("Authorization", auth)
            .header("Destination", destination)
            .header("Overwrite", "T")
            .method("MOVE", null)
            .build()
        withResponse(request) { it.requireSuccess() }
    }

    // ---------------- 内部 ----------------

    /**
     * ⚠️ **目录地址必须过 [collectionUrl]** —— 少一个末尾斜杠就会被服务端 301，
     * 而我们不跟随重定向，于是一个字母都没错的配置会整件事失败。
     * 详见 [collectionUrl] 的 KDoc。
     */
    private fun baseUrl(): HttpUrl =
        collectionUrl(config.base)?.toHttpUrlOrNull() ?: throw WebdavException("服务器地址无效")

    private fun fileUrl(name: String): HttpUrl =
        webdavFileUrl(config.base, name)?.toHttpUrlOrNull() ?: throw WebdavException("服务器地址无效")

    private suspend fun propfind(url: HttpUrl, depth: Int): String {
        val request = Request.Builder()
            .url(url)
            .header("Authorization", auth)
            .header("Depth", depth.toString())
            .method("PROPFIND", PROPFIND_BODY.toRequestBody(XML_MEDIA))
            .build()
        return withResponse(request) { response ->
            response.requireSuccess()
            response.readCapped(MAX_PROPFIND_BYTES).toString(Charsets.UTF_8)
        }
    }

    /**
     * 跑一次请求，**并在 IO 线程上把 body 读完**。
     *
     * ⚠️ **读 body 必须留在这个块里。** 只把 `execute()` 放进 `withContext(IO)` 是不够的
     * —— `Response` 出了这个块，后面每一次 `body.source().read(...)` 都发生在调用方的
     * 线程上，而调用方是页面的 `rememberCoroutineScope()`，也就是**主线程**。
     *
     * 症状取决于服务端怎么分包：body 恰好一次读完（探测那种小响应）时看不出来；
     * 一旦需要再读一次 socket（备份文件就是），主线程就抛 `NetworkOnMainThreadException`
     * —— 而**这个异常没有 message**，界面上就是「读不出来：」后面一片空白。
     */
    private suspend fun <T> withResponse(request: Request, block: (Response) -> T): T =
        withContext(Dispatchers.IO) {
            try {
                client.newCall(request).execute().use(block)
            } catch (e: IOException) {
                // ⚠️ 这里的文案必须区别于「服务器返回了 4xx/5xx」——用户能做的事完全不同：
                // 一个是检查网络 / 地址，一个是检查账号 / 路径。
                // 底层的 message 要带上（`Unable to resolve host …` / `timeout` 这些），
                // 不然「连不上」三个字什么也定位不了。
                throw WebdavException(
                    "连不上服务器：${e.message ?: e.javaClass.simpleName}",
                    cause = e,
                )
            }
        }

    private fun Response.requireSuccess() {
        if (!isSuccessful) throw httpFailure(this)
    }

    private fun httpFailure(response: Response): WebdavException =
        WebdavException(
            httpErrorMessage(
                code = response.code,
                location = response.header("Location"),
                url = response.request.url.toString(),
            ),
            status = response.code,
        )
}

/**
 * 按字节数上限读完一个响应体。
 *
 * 不走 `body.bytes()`：那个有多少读多少，服务器上的东西多大不由我们决定。
 * 也不可能先信 `contentLength()` —— 分块编码时它是 -1。
 */
private fun Response.readCapped(max: Long): ByteArray {
    val source = body.source()
    val buffer = Buffer()
    var total = 0L
    while (true) {
        val read = source.read(buffer, 8L * 1024)
        if (read == -1L) break
        total += read
        if (total > max) throw WebdavException("服务器返回的内容超过 ${max / 1024 / 1024} MB，没有读取")
    }
    return buffer.readByteArray()
}

// ---------------- 纯函数（进 JVM 单测） ----------------

/**
 * HTTP 状态码 → 给用户看的一句话。
 *
 * ⚠️ **401 和 403 不能合并。** 401 是凭据不对，403 是凭据对但这个账号／这个目录
 * 不给他写 —— 用户该做的事完全不同（改密码 vs 换目录 / 换账号）。
 *
 * ⚠️ **3xx 一律当失败**，并把 `Location` 原样给出来。静默跟随重定向的后果是把备份
 * PUT 到别的地方（最坏情况是登录页），而返回码看着还是成功的。
 * `http → https` 这种常见跳转也不例外 —— 让用户自己改地址，比我们猜安全。
 */
fun httpErrorMessage(code: Int, location: String?, url: String? = null): String = when {
    code == 401 -> "用户名或密码不对"
    code == 403 -> "这个账号没有写权限"
    // ⚠️ 把**实际打出去的地址**带上。用户填的是一个东西，我们规范化之后请求的是另一个
    // （末尾斜杠、拼接路径…），不给他看这一行的话，「文件夹不存在」就无从查起。
    code == 404 -> url?.let { "目标文件夹在服务器上不存在：$it" } ?: "目标文件夹在服务器上不存在"
    code == 405 || code == 501 -> "这个地址不是 WebDAV 服务"
    code == 409 -> "服务器拒绝了这次操作（409）"
    code == 412 -> "服务器上那个文件被锁住了（412）"
    code in 300..399 -> location
        ?.let { "服务器要求跳转到 $it，请把地址直接改成它" }
        ?: "服务器返回了跳转（$code），但没给出目标地址"
    code in 500..599 -> "服务器出错了（$code）"
    else -> "服务器返回了 $code"
}

/**
 * 服务器是不是**不支持 `MOVE`**。
 *
 * 只有这两个码算「不支持」，其余（4xx 别的情况、5xx）都是真失败，不能悄悄换一条路走。
 * 抽成纯函数是为了能进单测 —— `BackupRepo` 那条分支在设备上很难构造出来。
 */
fun isMoveUnsupported(status: Int?): Boolean = status == 405 || status == 501

/**
 * 回读校验没过时的文案。
 *
 * `Content-Encoding` 要带上：OkHttp 只对 gzip / deflate 做透明解压，
 * 服务器用了别的编码时校验会失败，而原因从状态码上看不出来。
 */
fun writeNotVerifiedMessage(contentEncoding: String?): String =
    "写入没有被服务器保存" +
        if (contentEncoding.isNullOrBlank()) "" else "（响应带 Content-Encoding: $contentEncoding）"

/**
 * 解析 `207 Multi-Status`。
 *
 * ## 为什么按 local name 匹配
 *
 * 前缀是不受控的：`D:`、`d:`、`lp1:`，甚至没有前缀。所以一律取
 * `getNodeName().substringAfterLast(':')`，**不依赖 namespace awareness**（最稳）。
 *
 * ## 只认我们自己命名的文件
 *
 * 返回的条目里，目录本身（`resourcetype` 含 `collection`）和名字不匹配
 * `yyyy-MM-dd.json` 的一律丢掉 —— **用户文件夹里别的东西不是我们的备份，不去碰**。
 */
fun parsePropfind(
    xml: String,
    accept: (String) -> Boolean = { parseBackupNameOrNull(it) != null },
): List<RemoteBackup> {
    val document = parseDocument(xml)

    return document.documentElement
        .childElements("response")
        .mapNotNull { response ->
            if (response.descendants().any { it.tag() == "collection" }) return@mapNotNull null

            val href = response.firstText("href")
            val display = response.firstText("displayname")
            val name = (display ?: href?.trimEnd('/')?.substringAfterLast('/'))
                ?.let(::percentDecode)
                ?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            if (!accept(name)) return@mapNotNull null

            RemoteBackup(name = name, sizeBytes = response.firstText("getcontentlength")?.toLongOrNull())
        }
        .distinctBy { it.name }
}

/**
 * 解析 `207 Multi-Status`，这次只留**目录** —— 给「选择文件夹」那个浏览页用。
 *
 * [parentUrl] 是这次 PROPFIND 打的那个地址，用来把响应里的 `href` 还原成绝对地址。
 *
 * 三件事只在这里做：
 * - **去掉父目录自己**（Depth: 1 的响应里一定有它）；
 * - 每个条目的 [RemoteFolder.url] 必须是**可以直接再列举**的绝对地址 ——
 *   浏览页下一层就是拿它接着 PROPFIND 的；
 * - 按名字排序：目录列表没有别的顺序可言，服务器的返回顺序各家不一样，
 *   不排的话同一次进页面看到的顺序可能和上一次不同。
 */
fun parsePropfindFolders(xml: String, parentUrl: String): List<RemoteFolder> {
    val parent = parentUrl.toHttpUrlOrNull() ?: throw WebdavException("服务器地址无效")
    val parentPath = parent.encodedPath.trimEnd('/')

    return parseDocument(xml).documentElement
        .childElements("response")
        .mapNotNull { response ->
            if (response.descendants().none { it.tag() == "collection" }) return@mapNotNull null
            val href = response.firstText("href") ?: return@mapNotNull null
            val child = resolveHref(parentUrl, href)?.toHttpUrlOrNull() ?: return@mapNotNull null
            if (child.encodedPath.trimEnd('/') == parentPath) return@mapNotNull null

            val name = response.firstText("displayname")
                ?.takeIf { it.isNotBlank() }
                ?: percentDecode(href.trimEnd('/').substringAfterLast('/'))
            if (name.isBlank()) return@mapNotNull null

            RemoteFolder(name = name, url = child.toString())
        }
        .sortedBy { it.name }
        .distinctBy { it.url }
}

/**
 * 把 `href` 还原成绝对地址。
 *
 * 三种形态：绝对 URL、绝对路径（`/dav/wnacg/` —— 绝大多数服务器给的是这个）、
 * 相对路径。**相对路径不猜**（RFC 允许但实测极少见，猜错就是往别处写）。
 *
 * ⚠️ 不能拿 [href] 当普通字符串拼到父地址后面：它可能是绝对路径，
 * 也可能是已经带了自己 authority 的完整 URL。
 */
fun resolveHref(parentUrl: String, href: String): String? {
    val text = href.trim()
    if (text.isEmpty()) return null
    if (text.startsWith("http://", ignoreCase = true) ||
        text.startsWith("https://", ignoreCase = true)
    ) {
        return text.toHttpUrlOrNull()?.toString()
    }
    if (!text.startsWith('/')) return null

    val parent = parentUrl.toHttpUrlOrNull() ?: return null
    return runCatching {
        parent.newBuilder().encodedPath(text).query(null).fragment(null).build().toString()
    }.getOrNull()
}

/** BOM 要剥、XML 声明必须在第一个字节上 —— 见各自的注释。 */
private fun parseDocument(xml: String): Document {
    // ⚠️ XML 声明必须在**第一个字节**上，前面多一个空格就整份解析不了。
    // 而带上 BOM 的响应在真实服务器上不罕见（PHP 写的那些），
    // 所以先剥一层再交给解析器 —— 否则症状是「这家服务商的地址永远读不出来」。
    val text = xml.removePrefix(BOM).trimStart()
    return runCatching {
        secureDocumentBuilderFactory().newDocumentBuilder().parse(InputSource(StringReader(text)))
    }.getOrElse { error ->
        // ⚠️ **必须把解析器自己的话带出来。** 第一版这里只写了一句
        // 「服务器返回的多状态响应读不出来」，把异常、长度、开头长什么样全丢了 ——
        // 结果用户报上来我只能猜。而 XML 解析失败的原因千奇百怪
        // （空 body / 不是 XML / DOCTYPE / 编码不对 / 加固把解析打死了…），
        // 没有这几样就分不出来。
        throw WebdavException(
            buildString {
                append("服务器返回的目录列表读不出来")
                append("（${error.javaClass.simpleName}")
                error.message?.take(140)?.let { append(": $it") }
                append("）")
                append("；长度 ${text.length}")
                if (text.isNotEmpty()) append("，开头是：${snippet(text)}")
            },
            cause = error,
        )
    }
}

/** 错误信息里能塞下的那一点点原文。压掉空白，免得列一堆换行把重点挤没。 */
private fun snippet(text: String, limit: Int = 160): String =
    text.replace(WHITESPACE, " ").trim().take(limit)

private val WHITESPACE = Regex("""\s+""")

/** 有些 PHP 写的 WebDAV 会在响应开头带一个 UTF-8 BOM。 */
private const val BOM = "\uFEFF"

/** 文件名是不是本应用的备份。和 `data/backup` 那条规则是同一个，这里只做过滤用。 */
private val BACKUP_NAME = Regex("""\d{4}-\d{2}-\d{2}\.json""")

private fun parseBackupNameOrNull(name: String) = BACKUP_NAME.matchEntire(name)

/**
 * ⚠️ **解析器必须加固。** 输入来自用户自己的服务器，但「服务器返回的东西」不该
 * 因为一个 DOCTYPE 就能读到本机文件或者被实体膨胀撑爆内存 —— 代价只是几行。
 *
 * 每条都 `runCatching`：某些实现不支持某个 feature 会抛 `ParserConfigurationException`，
 * 而**加固本身不该把解析打死**。
 */
private fun secureDocumentBuilderFactory(): DocumentBuilderFactory =
    DocumentBuilderFactory.newInstance().apply {
        // ⚠️ **每一条都 `runCatching`，包括最后那两个属性。**
        // 某些实现（Android 自带的那个 harmony/Expat 版）不支持某个 feature 时会抛
        // `ParserConfigurationException` / `UnsupportedOperationException` ——
        // 一条漏在外面，整个工厂就建不出来，表现是**所有服务器**的响应都「读不出来」。
        // 加固是为了安全，不该反过来把功能打死。
        runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        runCatching {
            setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
        }
        runCatching { isXIncludeAware = false }
        runCatching { isExpandEntityReferences = false }
    }

private fun Element.tag(): String = nodeName.substringAfterLast(':').lowercase()

private fun Element.childElements(local: String): List<Element> = buildList {
    val nodes = childNodes
    for (i in 0 until nodes.length) {
        val child = nodes.item(i)
        if (child is Element && child.tag() == local) add(child)
    }
}

private fun Element.descendants(): List<Element> = buildList {
    fun walk(node: Node) {
        val nodes = node.childNodes
        for (i in 0 until nodes.length) {
            val child = nodes.item(i)
            if (child is Element) {
                add(child)
                walk(child)
            }
        }
    }
    walk(this@descendants)
}

/**
 * 取第一个**非空**的指定元素文本。
 *
 * 「非空」这个条件是必要的：属性不存在时服务器会回一个空的
 * `<D:getcontentlength/>`（常常还包在 `<D:status>404</D:status>` 的 propstat 里），
 * 而真正的值在另一个 propstat 里。不跳空的就会拿到空串。
 */
private fun Element.firstText(local: String): String? = descendants()
    .firstOrNull { it.tag() == local && !it.textContent.isNullOrBlank() }
    ?.textContent
    ?.trim()

/**
 * `href` 是 percent-encoded 的。
 *
 * ⚠️ 不能直接用 `URLDecoder.decode(s, "UTF-8")` —— 它按
 * `application/x-www-form-urlencoded` 处理，会把路径里的 `+` 当成空格。
 * 我们的文件名（纯数字和短横线）不受影响，但别在这里留一个会咬人的东西。
 */
private fun percentDecode(s: String): String =
    runCatching { URLDecoder.decode(s.replace("+", "%2B"), "UTF-8") }.getOrDefault(s)
