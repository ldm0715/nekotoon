package com.nekotoon.app.data.net

import java.net.URLEncoder
import kotlinx.serialization.Serializable

/** 中国直连加速（VIP 图片通道）用户偏好，默认全开（仅在有效月包且大陆直连时生效）。 */
@Serializable
data class CnDirectPrefs(
    /** 总开关：关闭后一律走普通图片线路，不消耗直连额度。 */
    val enabled: Boolean = true,
    /** 封面缩略图（1x 计费）。 */
    val thumb: Boolean = true,
    /** 低画质阅读（1x 计费）。 */
    val webp: Boolean = true,
    /** 原图阅读（2x 计费）。 */
    val orig: Boolean = true,
    /** 离线下载（2x 计费）。 */
    val dl: Boolean = true,
)

/** 持久化的直连状态快照（不含临时 `vt` 令牌），用于跨冷启动跳过对未开通账号的重复请求。 */
@Serializable
data class CnDirectSnapshot(
    val uid: Long = 0L,
    val serviceOn: Boolean = false,
    val hasPkg: Boolean = false,
    val expired: Boolean = false,
    val expireAt: Long = 0L,
    val expireDate: String = "",
    val quotaBytes: Long = 0L,
    val usedBytes: Long = 0L,
    val remainBytes: Long = 0L,
    val exhausted: Boolean = false,
)

/**
 * 冷启动 / 进设置页时是否需要自动请求 `cn_direct_status`。
 *
 * - 同一账号首次未查过 → 查一次确认是否开通。
 * - 已确认未开通、已过期、流量耗尽或总开关关闭 → 跳过自动请求（仅手动点「刷新」时重查）。
 * - 已开通有效月包且总开关开启 → 需同步拿新鲜 `vt` 与 `/geo` 状态。
 */
internal fun shouldAutoSyncCnDirect(
    snapshot: CnDirectSnapshot?,
    currentUid: Long,
    prefs: CnDirectPrefs,
    nowSec: Long = System.currentTimeMillis() / 1000L,
): Boolean {
    if (currentUid <= 0L) return false
    if (snapshot == null || snapshot.uid != currentUid) return true
    if (!prefs.enabled) return false
    if (!snapshot.hasPkg || snapshot.expired) return false
    if (snapshot.expireAt > 0L && nowSec >= snapshot.expireAt) return false
    if (snapshot.exhausted || snapshot.remainBytes <= 0L) return false
    return true
}

/** 中国直连加速运行态。 */
data class CnDirectState(
    val loaded: Boolean = false,
    val loading: Boolean = false,
    val probing: Boolean = false,
    val error: Throwable? = null,
    /** 服务端直连功能总开关（false 表示维护或未开放）。 */
    val serviceOn: Boolean = false,
    val loggedIn: Boolean = false,
    val regionOk: Boolean = false,
    /** 经 `/geo` 实测确认当前出口处于中国大陆直连环境且有可用节点与令牌。 */
    val routeDirect: Boolean = false,
    val hasPkg: Boolean = false,
    val expired: Boolean = false,
    val expireAt: Long = 0L,
    val expireDate: String = "",
    val quotaBytes: Long = 0L,
    val usedBytes: Long = 0L,
    val remainBytes: Long = 0L,
    val exhausted: Boolean = false,
    val host: String = "",
    val probeHost: String = "",
    val vt: String = "",
    val vtExp: Long = 0L,
    /** 最近一次手动测速结果（毫秒）；`null` = 未测速，`-1L` = 不可达或非直连。 */
    val probeRttMs: Long? = null,
) {
    /** 当前是否具备直连加速条件（不含用户开关）。 */
    val canAccelerate: Boolean
        get() = serviceOn && hasPkg && !exhausted && remainBytes > 0L &&
            routeDirect && host.isNotBlank() && vt.isNotBlank()

    /** 剩余流量比例（0..1）；无套餐或总量为 0 时返回 `null`。 */
    fun remainingProgress(): Float? {
        if (!hasPkg || quotaBytes <= 0L) return null
        return (remainBytes.toDouble() / quotaBytes.toDouble()).toFloat().coerceIn(0f, 1f)
    }
}

private val DIRECT_HOST_REGEX = Regex("""^https?://.+""", RegexOption.IGNORE_CASE)
private val DIRECT_SOURCE_REGEX =
    Regex("""^(?:https?:)?//((?:t|img)[1-5]|webp)\.[^/]+(/data/.*)$""", RegexOption.IGNORE_CASE)
private val DIRECT_VT_REGEX =
    Regex("""[?&]vt=[a-z0-9]+\.\d+\.\d+\.[0-9a-f]{40}""", RegexOption.IGNORE_CASE)

/** 校验并规范化服务端下发的直连 host，非法时返回空串。 */
internal fun normalizeDirectHost(raw: String): String {
    val cleaned = raw.trim().trimEnd('/')
    return if (DIRECT_HOST_REGEX.matches(cleaned)) cleaned else ""
}

/** 拼装大陆直连环境探测 URL：`{probeHost}/geo?_t={nowMs}`。 */
internal fun cnDirectGeoUrl(probeHost: String, nowMs: Long): String {
    val base = normalizeDirectHost(probeHost)
    if (base.isEmpty()) return ""
    return "$base/geo?_t=$nowMs"
}

/**
 * 将普通图床 URL 改写为直连加速 URL；不满足条件或未启用对应场景时返回 `null`。
 *
 * 规则对齐官方 1.2.5 OTA：
 * - 普通图片：`{host}/{sub}{path}[?&]vt={encoded}`（`t*` 看 `thumb`，`webp` 看 `webp`，`img*` 看 `orig`）
 * - 离线下载：`{host}/dl/{sub}{path}[?&]vt={encoded}`（看 `dl`）
 */
internal fun rewriteDirectImageUrl(
    url: String,
    host: String,
    vt: String,
    prefs: CnDirectPrefs,
    offline: Boolean,
): String? {
    if (!prefs.enabled) return null
    val normalizedHost = normalizeDirectHost(host)
    if (normalizedHost.isEmpty() || vt.isBlank()) return null

    val match = DIRECT_SOURCE_REGEX.matchEntire(url) ?: return null
    val sub = match.groupValues[1].lowercase()
    val path = match.groupValues[2]

    val allowed = if (offline) {
        prefs.dl
    } else {
        when {
            sub.startsWith("t") -> prefs.thumb
            sub == "webp" -> prefs.webp
            sub.startsWith("img") -> prefs.orig
            else -> false
        }
    }
    if (!allowed) return null

    val sep = if ('?' in path) '&' else '?'
    val encodedVt = URLEncoder.encode(vt, "UTF-8")
    val prefix = if (offline) "/dl/" else "/"
    return "$normalizedHost$prefix$sub$path${sep}vt=$encodedVt"
}

/** 判断 URL 是否为直连加速 URL。 */
internal fun isDirectImageUrl(url: String, host: String = ""): Boolean {
    if (url.isBlank()) return false
    val normalizedHost = normalizeDirectHost(host)
    if (normalizedHost.isNotEmpty() && url.startsWith("$normalizedHost/")) return true
    return DIRECT_VT_REGEX.containsMatchIn(url)
}
