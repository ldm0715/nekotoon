package com.wnacgreader.app.data.api

import com.wnacgreader.app.data.api.dto.ApiEnvelope
import com.wnacgreader.app.data.net.ImageHostMapper
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * 拼 `{base}/?ctl=api&act={action}&…`。
 *
 * 全部接口都是 `GET`，无签名、无登录。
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
 * 信封解包：`code != 0` 一律抛 [ApiException]。
 *
 * ⚠️ 服务端恒返回 HTTP 200，所以**必须**看 body 的 `code`，不能看 HTTP 状态码。
 * 唯一的例外是 action 不存在（多为参数名写错）—— 那时返回的是 openresty 的 HTTP 404 HTML，
 * 由 Retrofit 抛出 `HttpException`，走不到这里。
 */
fun <T> ApiEnvelope<T>.unwrap(): T {
    if (code != 0) throw ApiException(code, msg)
    return data ?: throw ApiException(code, "响应缺少 data 字段")
}

/** 把封面 / 页图 URL 换成可达域名。见 [ImageHostMapper]。 */
fun coverUrl(raw: String, imgDomains: List<String>): String? =
    imgDomains.firstOrNull()?.let { ImageHostMapper.map(raw, it) }
