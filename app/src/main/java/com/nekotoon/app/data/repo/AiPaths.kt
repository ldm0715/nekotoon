package com.nekotoon.app.data.repo

import com.nekotoon.app.data.api.ApiException
import com.nekotoon.app.data.api.dto.MtrResultData
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

private val SCHEME_HOST = Regex("^[a-zA-Z]+://[^/]+")
private val QUERY_OR_HASH = Regex("[?#].*$")
private val LQ_SUFFIX = Regex("\\.w\\d+\\.webp$", RegexOption.IGNORE_CASE)
private val RETRYABLE_AI_ERR =
    Regex("network|timeout|abort|failed to fetch|request failed|http\\s*5|connect|reset|eof|unable to resolve", RegexOption.IGNORE_CASE)

/**
 * 归一化页图路径键（对齐官方 `pageKey`）：
 * 去协议域名 → 去 query/hash → 去 `.w1280.webp` 低画质后缀 → 取 `data/...` 或去前导 `/`。
 */
fun aiPageKey(raw: String): String {
    if (raw.isBlank()) return ""
    var s = raw.trim()
    if (s.startsWith("//")) s = "https:$s"
    s = SCHEME_HOST.replace(s, "")
    s = QUERY_OR_HASH.replace(s, "")
    s = LQ_SUFFIX.replace(s, "")
    val dataIdx = s.indexOf("/data/")
    return if (dataIdx >= 0) s.substring(dataIdx + 1) else s.trimStart('/')
}

/**
 * 补全 AI 上色单页 URL（对齐官方 `resolveColorUrl`）：
 * `//` 补 `https:`，`/` 拼 API base，完整 `http(s)://` 原样返回不换域名。
 */
fun resolveAiColorUrl(apiBase: String, raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    return when {
        trimmed.startsWith("//") -> "https:$trimmed"
        trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
        trimmed.startsWith("/") -> apiBase.trimEnd('/') + trimmed
        else -> trimmed
    }
}

/** 构造 `act=mcolor_request` 的表单参数；`style` 为空时不传（对齐官方 `rMcolorRequest`）。 */
internal fun mcolorRequestFields(
    aid: Long,
    pool: Int,
    contrib: Int,
    style: String,
): Map<String, String> = buildMap {
    put("aid", aid.toString())
    put("pool", pool.toString())
    put("contrib", contrib.toString())
    if (style.isNotBlank()) put("style", style)
}

/**
 * 解析 `act=mtr_result` 原始响应文本（对齐官方 `rMtrResult`）：
 * 顶层可能无 `code` 字段（直接 `{ ver, pages }`），也可能带 `code == 0` 或非 0 错误。
 */
internal fun parseMtrResultJson(raw: String, json: Json): MtrResultData {
    val root = json.parseToJsonElement(raw) as? JsonObject
        ?: throw ApiException(-1, "译文响应格式异常")
    val code = (root["code"] as? JsonPrimitive)?.intOrNull
    if (code != null && code != 0) {
        val msg = (root["msg"] as? JsonPrimitive)?.contentOrNull
        throw ApiException(code, msg ?: "译文读取失败")
    }
    val payload = (root["data"] as? JsonObject) ?: root
    return json.decodeFromJsonElement(MtrResultData.serializer(), payload)
}

/** 网络/超时/5xx 类错误继续退避轮询，业务错误（未登录/不支持等）直接停止轮询。 */
internal fun isRetryableAiError(message: String?): Boolean {
    if (message.isNullOrBlank()) return true
    return RETRYABLE_AI_ERR.containsMatchIn(message)
}
