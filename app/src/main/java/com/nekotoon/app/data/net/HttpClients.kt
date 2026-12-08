package com.nekotoon.app.data.net

import android.util.Log
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Semaphore
import okhttp3.ConnectionPool
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.logging.HttpLoggingInterceptor
import java.util.concurrent.TimeUnit

/**
 * 上游在 Cloudflare 后面，**速率限制未验证**（`reader-api.md` §10 有意不做压测）。
 * 所以按保守值实现，宁可慢一点也别触发风控。
 */
object HttpClients {

    /** `reader-api.md` §10：全局并发 ≤ 4，同一域名请求间隔 ≥ 200ms。 */
    private const val API_MIN_INTERVAL_MILLIS = 200L
    private const val API_MAX_CONCURRENT = 4

    /**
     * 图片并发。取官方阅读器 `net_conc_v1` 里 `img` 的默认值（3）。
     *
     * 官方值域是 1–6，默认 3；同一份配置里还有 `pf`（预读并发，默认 2）。
     * 官方 UI 上写得很直白：「網絡差時不要調太高 —— 連接數越多越互相搶帶寬，
     * 反而每張都下不完。卡頓或經常載入失敗時請往下調。」
     *
     * 图片量大，不做同域名间隔限制 —— 官方也没有同域间隔，它靠**逐页退避**
     * （见 [com.nekotoon.app.data.net.RetryBackoff]）来给失败重试节流。
     */
    private const val IMAGE_MAX_CONCURRENT = 3

    /**
     * 后台下载的**每请求**并发上限。**要和阅读器分开**，见 [download] 的说明。
     *
     * ⚠️ 三个容易混的东西，别当成一回事：
     *
     * - **这个 2** = 同时几个**请求**的 permit 上限。
     * - `DownloadScheduler.MAX_CONCURRENT` = 同时几**本**（现在是 1，严格串行）。
     * - 官方 `dl_conc_v1` = 同时几**页**（默认 2，范围 1–3，见 `docs/rate-limit.md` §1.3）。
     *
     * 数字 2 是对着官方那个默认值抄的，但**含义不同**。而本项目一本之内逐页串行、
     * 同时只下一本，所以**实际只有 1 个请求在飞，这 2 个 permit 用不满** ——
     * 这是刻意的（串行是产品语义）。改 `MAX_CONCURRENT` 时它会重新变得有意义。
     */
    private const val DOWNLOAD_MAX_CONCURRENT = 2
    private const val DOWNLOAD_MIN_INTERVAL_MILLIS = 200L

    /**
     * 引导客户端：**不挂 DohDns，用系统 DNS**。
     *
     * DoH 端点自身必须靠它解析，否则解析 DoH 又需要 DoH —— 死循环。
     */
    fun bootstrap(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .addInterceptor(RequestCounter.interceptor("doh"))
        .build()

    /**
     * 探测客户端 —— 只用于线路 / 图片域名测速，**刻意与 [api] 不同**：
     *
     * 1. **不挂 [ThrottleInterceptor]**。挂上之后 7 条线路并发探测只有 4 个 permit，
     *    后 3 条会把**排队时间**算进 RTT：「最快的线路」于是有了随机性。
     *    代价是这串请求**完全没有本地节流** —— 所以调用方必须走
     *    [probeSequentially]，由它在两条之间 `delay(PROBE_GAP_MILLIS)`。
     *    那是这个 client 唯一的风控，**别绕过它直接循环调探测**。
     * 2. **不复用连接**（连接池容量 0）。否则第二次探测同一 host 省掉 TLS 握手，
     *    RTT 明显偏低且横向不可比。
     * 3. 超时收到 5s —— 探测要的是快速失败，等 10s 没有意义。
     */
    fun probe(dns: okhttp3.Dns, signing: Interceptor): OkHttpClient =
        base(dns, connectSeconds = 5, readSeconds = 5)
            .connectionPool(ConnectionPool(0, 1, TimeUnit.MILLISECONDS))
            .addInterceptor(RequestCounter.interceptor("probe"))
            .addInterceptor(signing)
            .build()

    /** API 客户端：走 [dns]，带全局限速与接口签名（[signing]）。 */
    fun api(dns: okhttp3.Dns, debugLogging: Boolean, signing: Interceptor): OkHttpClient =
        base(dns, connectSeconds = 10, readSeconds = 20)
            .addInterceptor(RequestCounter.interceptor("api"))
            .addInterceptor(signing)
            .addInterceptor(ThrottleInterceptor(API_MIN_INTERVAL_MILLIS, API_MAX_CONCURRENT))
            .apply { if (debugLogging) addInterceptor(logger()) }
            .build()

    /**
     * 签名握手专用。**不能挂 [ApiSigningInterceptor]** —— 握手自己要签名的是 body，
     * 挂上就是无限递归。只发一次，也不需要限速器。
     */
    fun auth(dns: okhttp3.Dns): OkHttpClient =
        base(dns, connectSeconds = 10, readSeconds = 15)
            .addInterceptor(RequestCounter.interceptor("auth"))
            .build()

    /**
     * 图片客户端：同样走 [dns]（图片域名与 API 域名共用一套解析策略），
     * 但**不做同域名间隔限制**（一次要拉几十上百张），只限并发。
     *
     * [debugLogging] 打开后每张图的请求/响应都会进 logcat（tag `Http`）——
     * 这是「怎么确认图片真的加载了」最直接的证据，
     * 尤其在马赛克模式下肉眼分不清「糊」和「没加载」的时候。
     */
    fun image(
        dns: okhttp3.Dns,
        debugLogging: Boolean,
        directInterceptor: Interceptor? = null,
    ): OkHttpClient =
        base(dns, connectSeconds = 15, readSeconds = 60)
            .addInterceptor(RequestCounter.interceptor("image"))
            .addInterceptor(ThrottleInterceptor(0L, IMAGE_MAX_CONCURRENT))
            .apply {
                if (directInterceptor != null) addInterceptor(directInterceptor)
                if (debugLogging) addInterceptor(logger())
            }
            .build()

    /**
     * 后台下载客户端。
     *
     * ⚠️ **不要复用 [image]**：它的信号量只有 4 个 permit，后台下载会长期占满，
     * 阅读器每翻一页都要排在若干个 60s 超时的下载后面 —— 阅读体验直接崩掉。
     * 这里用独立 client（独立连接池 / 超时 / permit），并发压到 2。
     *
     * 代价是理论峰值变成 2 + 4 = 6，超过 `reader-api.md` §10 建议的「全局 ≤ 4」。
     * 但那条本身是未经压测的保守估计（现有的 API 4 + 图片 4 = 8 早已超过），
     * 且下载是用户主动触发、并发只有 2。真撞上 429/403 风控就把两者改成共享一个信号量。
     */
    fun download(
        dns: okhttp3.Dns,
        directInterceptor: Interceptor? = null,
    ): OkHttpClient =
        base(dns, connectSeconds = 15, readSeconds = 60)
            .addInterceptor(RequestCounter.interceptor("download"))
            .addInterceptor(ThrottleInterceptor(DOWNLOAD_MIN_INTERVAL_MILLIS, DOWNLOAD_MAX_CONCURRENT))
            .apply { if (directInterceptor != null) addInterceptor(directInterceptor) }
            .build()

    /**
     * 用户自己的 WebDAV 服务器（收藏备份）。
     *
     * ## ⚠️ 它和上面四个**完全不同**：这里打的是用户自己的服务器
     *
     * 所以**不挂 [DohDns] 也不挂 [ThrottleInterceptor]**，两条都是硬要求：
     *
     * - `DohDns` 把域名解析导向 wnacg 的 DoH 端点，用户自己的服务器走那套只会解析失败；
     * - `ThrottleInterceptor` 是给上游风控用的（200ms 间隔 + 4 个 permit），
     *   用户的 WebDAV 不该被它拖慢，更不该去抢那几个 permit。
     *
     * 顺带一个好处：**这条路径完全不打 wnacg 的接口，不消耗出口 IP 的配额。**
     *
     * ## 不跟随重定向
     *
     * 3xx 一律当失败（见 [WebdavClient.httpErrorMessage]）。静默跟随的后果是把备份
     * PUT 到别的地方、而返回码看着还是成功的 —— 和 SAF 那次 `renameDocument`
     * 静默改名是同一类坑。
     *
     * 不要复用 [base]：它强制要一个 `Dns`，而这里要的是系统 DNS。
     */
    fun webdav(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(true)
        .addInterceptor(RequestCounter.interceptor("webdav"))
        .build()

    /**
     * 检查更新 / 下载新 APK。打的是 **GitHub**，不是 wnacg。
     *
     * 所以同 [webdav]：**不挂 [DohDns]**（那是把域名导向 wnacg 的 DoH 端点的，
     * `api.github.com` 走它只会解析失败），也**不挂 [ThrottleInterceptor]**
     * （那是给上游风控用的，GitHub 的请求不该去抢那几个 permit）。
     *
     * ## ⚠️ 与 [webdav] 正好相反：**这里必须跟随重定向**
     *
     * release asset 的直链会 302 到 `objects.githubusercontent.com`。不跟随的话
     * 拿回来的是一个空 body 配 3xx，下载静默失败 —— webdav 那边特意要避免的正是这个，
     * 而在这个场景它是**错的**。改这一句之前先想清楚是哪一种请求。
     *
     * [userAgent] 显式给：GitHub API 只要求它非空（OkHttp 默认那个也能过），
     * 但自己发出去的请求写上自己是谁更合适。
     */
    fun update(userAgent: String): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", userAgent).build())
        }
        .addInterceptor(RequestCounter.interceptor("update"))
        .build()

    private fun base(dns: okhttp3.Dns, connectSeconds: Long, readSeconds: Long) =
        OkHttpClient.Builder()
            .dns(dns)
            .connectTimeout(connectSeconds, TimeUnit.SECONDS)
            .readTimeout(readSeconds, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)

    private fun logger() = HttpLoggingInterceptor { Log.d("Http", redactCredentials(it)) }
        .apply { level = HttpLoggingInterceptor.Level.BASIC }
}

/**
 * 打日志前抹掉凭据类查询参数。
 *
 * ⚠️ `Level.BASIC` 打的是**完整 URL**，而 `act=login` 把账号密码放在 query 里
 * （官方协议如此，不是我们能改的）。不抹的话 release 包也会把密码写进 logcat ——
 * `apiClient` 的 `debugLogging` 是常量 `true`。
 *
 * 只认这三个参数名：`account` / `password` / `slider_pass`。`internal` 是为了单测能钉住。
 */
internal fun redactCredentials(message: String): String =
    CREDENTIAL_PARAM.replace(message) { m -> m.groupValues[1] + "***" }

private val CREDENTIAL_PARAM = Regex("((?:account|password|slider_pass|vt)=)[^&\\s]*")

/**
 * 中国直连加速（VIP 图片通道）透明拦截器。
 *
 * 直连满足条件时改写请求 URL；直连抛网络异常或返回非 2xx 时，
 * 记录失败并立即以原始普通线路 URL 重试一次，保证阅读与下载不中断。
 */
internal class CnDirectImageInterceptor(
    private val resolve: (url: String, offline: Boolean) -> String?,
    private val onResult: (ok: Boolean) -> Unit,
    private val offline: Boolean,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val directUrl = resolve(original.url.toString(), offline)
            ?: return chain.proceed(original)

        val directRequest = original.newBuilder().url(directUrl).build()
        val directResponse = try {
            chain.proceed(directRequest)
        } catch (_: IOException) {
            onResult(false)
            return chain.proceed(original)
        }

        if (directResponse.isSuccessful) {
            onResult(true)
            return directResponse
        }

        directResponse.close()
        onResult(false)
        return chain.proceed(original)
    }
}

/**
 * 限并发 + 同域名最小间隔。
 *
 * 用信号量在请求进行中占位，所以 `Thread.sleep` 是安全的 —— OkHttp 的拦截器本来就在
 * 各自的 IO 线程上跑。
 */
private class ThrottleInterceptor(
    private val minIntervalMillis: Long,
    maxConcurrent: Int,
) : Interceptor {

    private val permits = Semaphore(maxConcurrent)
    private val lastRequestAt = ConcurrentHashMap<String, Long>()

    override fun intercept(chain: Interceptor.Chain): Response {
        permits.acquire()
        try {
            if (minIntervalMillis > 0) throttle(chain.request().url.host)
            return chain.proceed(chain.request())
        } finally {
            permits.release()
        }
    }

    private fun throttle(host: String) {
        synchronized(lastRequestAt) {
            val now = System.currentTimeMillis()
            val wait = minIntervalMillis - (now - (lastRequestAt[host] ?: 0L))
            if (wait > 0) {
                try {
                    Thread.sleep(wait)
                } catch (e: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw IOException("限速等待被中断", e)
                }
            }
            lastRequestAt[host] = System.currentTimeMillis()
        }
    }
}
