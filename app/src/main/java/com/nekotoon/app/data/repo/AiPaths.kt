package com.nekotoon.app.data.repo

import com.nekotoon.app.data.api.ApiException
import com.nekotoon.app.data.api.dto.MtrResultData
import com.nekotoon.app.data.net.ImageHostMapper
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

private val SCHEME_HOST = Regex("^[a-zA-Z]+://[^/]+")
private val QUERY_OR_HASH = Regex("[?#].*$")
private val LQ_SUFFIX = Regex("\\.w\\d+\\.webp$", RegexOption.IGNORE_CASE)
private val RETRYABLE_AI_ERR =
    Regex("network|timeout|abort|failed to fetch|request failed|http\\s*5|connect|reset|eof|unable to resolve", RegexOption.IGNORE_CASE)
private val PROGRESS_RATIO = Regex("""(\d+)\s*/\s*(\d+)""")
private val SHORT_STAGE_PREFIX = Regex("""^(辨識|辨识|翻譯|翻译|排版|檢測|检测|修圖|修图)(?=\s|\d)""")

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

/** 同一图片路径在不同风格或结果版本下可能返回不同字节。 */
internal data class McolorImage(val url: String, val style: String, val version: Int) {
    val cacheKey: String get() = "mcolor:${style.length}:$style:$version:${ImageHostMapper.cacheKey(url)}"
}

internal fun mcolorQuery(aid: Long, style: String): Map<String, String> = buildMap {
    put("aid", aid.toString())
    style.trim().takeIf { it.isNotEmpty() }?.let { put("style", it) }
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

/**
 * 补全 AI 中心列表封面地址（对齐官方 `AiCenterScreen`）：
 * `//` 补 `https:`，完整 `http(s)://` 原样保留（交由上层 `coverUrl` 换图床域名），其余相对路径拼 `apiBase`。
 */
fun resolveAiCoverUrl(apiBase: String, raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    return when {
        trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) -> trimmed
        trimmed.startsWith("//") -> "https:$trimmed"
        trimmed.startsWith("/") -> apiBase.trimEnd('/') + trimmed
        else -> apiBase.trimEnd('/') + "/" + trimmed
    }
}

/** 众筹投入的 3 个快捷档位（25% / 50% / 最大可投），对齐官方 `AiCenterScreen`。 */
data class CrowdPresets(
    val quarter: Int,
    val half: Int,
    val maxCan: Int,
)

fun crowdPresets(leftNeed: Int, availQuota: Int): CrowdPresets {
    val need = max(1, leftNeed)
    val q25 = max(1, min(need, ceil(need * 0.25).toInt()))
    val q50 = max(1, min(need, ceil(need * 0.50).toInt()))
    val maxCan = max(1, min(need, max(1, availQuota)))
    return CrowdPresets(quarter = q25, half = q50, maxCan = maxCan)
}

/** 众筹投入弹窗默认预填页数。 */
fun crowdDefaultPages(leftNeed: Int, availQuota: Int): Int {
    val need = max(1, leftNeed)
    val maxCan = max(1, min(need, max(1, availQuota)))
    return min(maxCan, need)
}

/** 校验众筹投入页数；返回错误提示，`null` 表示合法。 */
fun validateCrowdContrib(pages: Int, leftNeed: Int, availQuota: Int): String? = when {
    pages <= 0 -> "请输入大于 0 的投入页数"
    availQuota <= 0 -> "当前没有可用额度"
    pages > leftNeed -> "最多仅需 $leftNeed 页即可集齐满额"
    pages > availQuota -> "可用额度不足，当前仅有 $availQuota 页"
    else -> null
}

/** 从服务端进度文案提取出的结构化进度。 */
data class AiProgressInfo(
    val done: Int,
    val total: Int,
    val fraction: Float,
    val compactText: String,
)

/**
 * 从服务端进度文案（如 `"GPU上色中（58/68）"`、`"第 15 / 34 頁（跳過2）"`、`"辨識 535/710"`）
 * 提取 0..1 进度比例与精简展示文本，避免卡片底栏窄位被冗长前缀截断。
 */
fun parseAiProgress(raw: String): AiProgressInfo? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val match = PROGRESS_RATIO.find(trimmed) ?: return null
    val done = match.groupValues[1].toIntOrNull() ?: return null
    val total = match.groupValues[2].toIntOrNull() ?: return null
    if (total <= 0) return null
    val fraction = (done.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    val stage = SHORT_STAGE_PREFIX.find(trimmed)?.groupValues?.get(1)
    val compact = if (stage != null) "$stage $done/$total" else "$done/$total 页"
    return AiProgressInfo(done = done, total = total, fraction = fraction, compactText = compact)
}

/** 网络/超时/5xx 类错误继续退避轮询，业务错误（未登录/不支持等）直接停止轮询。 */
internal fun isRetryableAiError(message: String?): Boolean {
    if (message.isNullOrBlank()) return true
    return RETRYABLE_AI_ERR.containsMatchIn(message)
}
