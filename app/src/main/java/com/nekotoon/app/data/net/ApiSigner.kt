package com.nekotoon.app.data.net

import com.nekotoon.app.data.api.dto.ApiEnvelope
import com.nekotoon.app.data.api.dto.HandshakeData
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.random.Random
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * 接口签名。官方 App 1.2.4 起所有 `ctl=api` 请求都要带 `X-Token` / `X-Ts` / `X-Sign`。
 *
 * 流程与官方 `handshake` / `signHeaders` 一致：
 * 1. `POST {origin}/?ctl=api&act=handshake`，body 用固定密钥签
 *    `device|ts|nonce`，换回 `token` + `session_key`（有效期见 `expires`）。
 * 2. 之后每个请求带 `X-Sign = HMAC-SHA256(session_key, "{act}|{ts}|{token}")` ——
 *    ⚠️ **只签 act，不签参数**，所以同名接口的签名与 URL 其余部分无关。
 *
 * token 按 **origin** 缓存：各条线路是不同 host，官方换线路时也会 `resetToken()`。
 */
class ApiSigner(
    /** 握手专用 client：**不能**挂 [ApiSigningInterceptor]（否则递归）。 */
    private val client: OkHttpClient,
    private val deviceId: () -> String,
    private val json: Json,
) {

    private class Token(val value: String, val sessionKey: String, val expiresAtMs: Long)

    private val tokens = ConcurrentHashMap<String, Token>()
    private val originLocks = ConcurrentHashMap<String, Any>()

    /** 给 `ctl=api&act=[act]` 的请求生成签名头。拿不到 token 时返回空表（请求照发）。 */
    fun headersFor(url: HttpUrl, act: String): Map<String, String> {
        val token = runCatching { token(url) }.getOrNull() ?: return emptyMap()
        val ts = System.currentTimeMillis() / 1000
        return mapOf(
            "X-Token" to token.value,
            "X-Ts" to ts.toString(),
            "X-Sign" to hmacSha256(token.sessionKey, "$act|$ts|${token.value}"),
        )
    }

    /**
     * 提前握手。线路测速要在**计时之前**调用 ——
     * 否则首个请求会把一次额外的往返算进 RTT，让那条线路显得很慢。
     */
    fun warmUp(baseUrl: String) {
        val url = baseUrl.toHttpUrlOrNull() ?: return
        runCatching { token(url) }
    }

    /** token 被服务端拒绝（`code=403`）时调用，下一次请求会重新握手。 */
    fun invalidate(baseUrl: String) {
        baseUrl.toHttpUrlOrNull()?.let { tokens.remove(originOf(it)) }
    }

    private fun token(url: HttpUrl): Token {
        val origin = originOf(url)
        val now = System.currentTimeMillis()
        tokens[origin]?.let { if (now < it.expiresAtMs - REFRESH_MARGIN_MS) return it }
        // 同一条线路只允许一个握手在飞：测速串行时多个请求会同时撞进来
        return synchronized(originLocks.getOrPut(origin) { Any() }) {
            val cached = tokens[origin]
            val current = System.currentTimeMillis()
            if (cached != null && current < cached.expiresAtMs - REFRESH_MARGIN_MS) {
                cached
            } else {
                handshake(origin).also { tokens[origin] = it }
            }
        }
    }

    private fun handshake(origin: String): Token {
        val ts = System.currentTimeMillis() / 1000
        val nonce = randomBase36(NONCE_LENGTH)
        val device = deviceId()
        val body = FormBody.Builder()
            .add("device", device)
            .add("ts", ts.toString())
            .add("nonce", nonce)
            .add("sign", hmacSha256(SIGNING_KEY, "$device|$ts|$nonce"))
            .build()
        val request = Request.Builder()
            .url("$origin/?ctl=api&act=handshake")
            .post(body)
            .build()

        client.newCall(request).execute().use { response ->
            val envelope = json.decodeFromString<ApiEnvelope<HandshakeData>>(response.body.string())
            val data = envelope.data ?: error("handshake 被拒绝（code=${envelope.code}）")
            val ttlSeconds = data.expires?.takeIf { it > 0 } ?: DEFAULT_TTL_SECONDS
            return Token(data.token, data.sessionKey, System.currentTimeMillis() + ttlSeconds * 1000)
        }
    }

    companion object {
        /** 官方 App 里写死的握手密钥。 */
        private const val SIGNING_KEY = "wnacg_b7e2f9a1c83d6045e9f2a7c4b8d13e60"
        private const val DEFAULT_TTL_SECONDS = 7200L

        /** 提前多久换 token。官方 `ensureToken` 也是 60 秒。 */
        private const val REFRESH_MARGIN_MS = 60_000L
        private const val NONCE_LENGTH = 10
        private const val BASE36 = "0123456789abcdefghijklmnopqrstuvwxyz"

        /** 与官方 `getDeviceId` 同形：`d` + 毫秒时间戳的 36 进制 + 10 位随机。 */
        fun newDeviceId(): String =
            "d" + System.currentTimeMillis().toString(36) + randomBase36(NONCE_LENGTH)

        internal fun hmacSha256(key: String, message: String): String {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(key.toByteArray(Charsets.UTF_8), "HmacSHA256"))
            return mac.doFinal(message.toByteArray(Charsets.UTF_8))
                .joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
        }

        private fun randomBase36(length: Int): String =
            (0 until length).map { BASE36[Random.nextInt(BASE36.length)] }.joinToString("")

        private fun originOf(url: HttpUrl): String {
            val defaultPort = if (url.scheme == "https") 443 else 80
            val port = if (url.port == defaultPort) "" else ":${url.port}"
            return "${url.scheme}://${url.host}$port"
        }
    }
}

/** 给 `ctl=api` 请求加签名头与登录态头（`X-Pwa-Auth`）；图片等其余请求原样放行。 */
class ApiSigningInterceptor(
    private val signer: ApiSigner,
    private val pwaAuth: () -> String = { "" },
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val url = request.url
        if (url.queryParameter("ctl") != "api") return chain.proceed(request)
        val act = url.queryParameter("act") ?: return chain.proceed(request)

        val headers = signer.headersFor(url, act)
        val auth = pwaAuth()
        if (headers.isEmpty() && auth.isBlank()) return chain.proceed(request)
        return chain.proceed(
            request.newBuilder().apply {
                if (auth.isNotBlank()) header("X-Pwa-Auth", auth)
                headers.forEach { (name, value) -> header(name, value) }
            }.build()
        )
    }
}
