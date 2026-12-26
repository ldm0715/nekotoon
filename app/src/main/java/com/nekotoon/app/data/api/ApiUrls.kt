package com.nekotoon.app.data.api

import com.nekotoon.app.data.api.dto.ApiEnvelope
import com.nekotoon.app.data.net.ImageHostMapper
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * 拼 `{base}/?ctl=api&act={action}&…`。
 *
 * 全部接口都是 `GET`、无登录。签名头（`X-Token` / `X-Ts` / `X-Sign`）由
 * [com.nekotoon.app.data.net.ApiSigningInterceptor] 统一加，这里只负责拼 URL。
 *
 * @param base 线路 base，如 `https://api.wnacgapp1.date`（服务端下发时**带** `https://` 前缀）
 */
fun apiUrl(base: String, action: String, params: Map<String, String?> = emptyMap()): String {
    val builder = (if (base.endsWith("/")) base else "$base/")
        .toHttpUrl()
        .newBuilder()
        .addQueryParameter("ctl", "api")
        .addQueryParameter("act", action)
    params.forEach { (key, value) -> if (value != null) builder.addQueryParameter(key, value) }
    return builder.build().toString()
}

/**
 * 检查业务返回码。收藏等写操作允许不返回 data。
 *
 * ⚠️ 服务端恒返回 HTTP 200，所以**必须**看 body 的 `code`，不能看 HTTP 状态码。
 * 唯一的例外是 action 不存在（多为参数名写错）—— 那时返回的是 openresty 的 HTTP 404 HTML，
 * 由 Retrofit 抛出 `HttpException`，走不到这里。
 */
fun ApiEnvelope<*>.requireSuccess() {
    if (code != 0) throw ApiException(code, msg)
}

/** 读取数据的接口还必须提供非空的 data。 */
fun <T> ApiEnvelope<T>.unwrap(): T {
    requireSuccess()
    return data ?: throw ApiException(code, "响应缺少 data 字段")
}

/** 把封面 / 页图 URL 换成可达域名。见 [ImageHostMapper]。 */
fun coverUrl(raw: String, imgDomains: List<String>): String? =
    imgDomains.firstOrNull()?.let { ImageHostMapper.map(raw, it) }

/**
 * 只取信封里的 `code`，不做任何 DTO 映射。
 *
 * ⚠️ **这个接口恒返回 HTTP 200，成败只能看 body 的 `code`。**
 * 只看 `response.isSuccessful` 会把限速 / 业务错误全当成成功 ——
 * 线路探测就这么错过一次：被限速的响应因为「服务端直接拒掉、没走后面的逻辑」
 * 反而比正常响应**更快**，于是被选成最快线路，所有线路都显示「很快」却什么都拉不到。
 *
 * 用 `parseToJsonElement` 而不是 decode 成具体 DTO —— 这里只关心 code，
 * 不该被 DTO 的字段变化影响（`app_config` 的 payload 是嵌套字符串，解析本来就重）。
 *
 * @return 拿不到 code 时返回 `null`（调用方按「非限速」降级处理）。
 */
internal fun apiBodyCode(body: String): Int? = runCatching {
    LENIENT_JSON.parseToJsonElement(body).jsonObject["code"]?.jsonPrimitive?.int
}.getOrNull()

private val LENIENT_JSON = Json { ignoreUnknownKeys = true }
