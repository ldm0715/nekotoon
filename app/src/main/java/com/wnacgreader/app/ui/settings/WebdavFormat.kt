package com.wnacgreader.app.ui.settings

import com.wnacgreader.app.data.backup.parseBackupDate
import com.wnacgreader.app.data.net.BaseUrl
import com.wnacgreader.app.data.net.joinBase
import com.wnacgreader.app.data.net.normalizeBase
import com.wnacgreader.app.data.net.urlOrNull
import com.wnacgreader.app.data.prefs.BackupStamp
import com.wnacgreader.app.data.prefs.WebdavSettings
import com.wnacgreader.app.ui.common.formatDate
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * 距上次成功备份超过这么多天就在设置主页那行加一句「建议备份」。
 *
 * 7 天是个拍出来的数，**不要当它是从哪算出来的**：选它的理由只是「一周没备份」
 * 是大多数人能自己感觉到的一个刻度。它只影响一行文案，不影响任何行为。
 */
const val WEBDAV_STALE_DAYS = 7L

/**
 * 入口地址 + 选中的文件夹 = 实际用的基址。`null` = 配不成（地址空 / 非法 / 文件夹带 `..`）。
 *
 * **全 App 只在这里拼这两段** —— `BackupRepo` 也走它，免得两处规则漂移。
 */
fun webdavBase(settings: WebdavSettings): String? =
    normalizeBase(joinBase(settings.url, settings.folder).orEmpty()).urlOrNull()

/** 配置能不能用。**密码留空是合法的** —— 有些 WebDAV 服务对局域网开放。 */
fun webdavConfigured(settings: WebdavSettings): Boolean =
    settings.user.isNotBlank() && webdavBase(settings) != null

/** 「文件夹」那一行的摘要。空 = 直接用入口地址。 */
fun webdavFolderLabel(folder: String): String =
    folder.trim().trim('/').ifEmpty { "用入口地址" }

/** 地址是不是不安全的 `http://`。界面据此决定要不要出那条常驻的明文风险说明。 */
fun isInsecureHttp(url: String): Boolean = normalizeBase(url) is BaseUrl.InsecureHttp

/**
 * 设置主页那一行的摘要。
 *
 * 这行就是需求里说的「状态行会提醒」—— 它是用户唯一会无意中看见的东西，
 * 二级页里的详情得他自己点进去。所以这里哪怕短，也必须把**失败**说出来。
 */
fun webdavSummary(settings: WebdavSettings, stamp: BackupStamp?, now: Long): String = when {
    !settings.enabled -> "未启用"
    !webdavConfigured(settings) -> "还没填完"
    stamp == null -> "还没备份过"
    stamp.failed -> "上次备份失败"
    !stamp.hasSuccess -> "还没备份过"
    else -> {
        val days = daysBetween(stamp.okAt, now)
        when {
            days <= 0L -> "今天备份过"
            days == 1L -> "昨天备份过"
            days >= WEBDAV_STALE_DAYS -> "上次备份 $days 天前 · 建议备份"
            else -> "上次备份 $days 天前"
        }
    }
}

/**
 * 备份列表里一行的日期文案。
 *
 * 输入是**文件名**（`2026-09-20.json`）而不是时间戳 —— 我们刻意不解析服务器的
 * `getlastmodified`，少一处解析失败面（见 `parsePropfind`）。
 *
 * 超过 30 天就不再说「几天前」了：那时候「2 个月前 / 3 个月前」既分不出先后
 * 也没有信息量，不如直接给日期（同 `formatDate` 的理由）。
 */
fun backupNameLabel(name: String, today: LocalDate): String {
    val date = parseBackupDate(name) ?: return name
    return when (val days = ChronoUnit.DAYS.between(date, today)) {
        0L -> "今天"
        1L -> "昨天"
        in 2L..29L -> "$days 天前"
        else -> date.toString()
    }
}

/** 两个时间戳之间差几个**自然日**（按本地日期算，不是按 24 小时算）。 */
fun daysBetween(from: Long, to: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
    val a = Instant.ofEpochMilli(from).atZone(zone).toLocalDate()
    val b = Instant.ofEpochMilli(to).atZone(zone).toLocalDate()
    return ChronoUnit.DAYS.between(a, b)
}

/** 失败 / 成功时间戳 → `2026-09-20 14:32`。 */
fun webdavStamp(at: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val zoned = Instant.ofEpochMilli(at).atZone(zone)
    return "${formatDate(at, zone)} ${"%02d".format(zoned.hour)}:${"%02d".format(zoned.minute)}"
}

// ---------------- 输入框的行内校验 ----------------

/**
 * 服务器地址的错误提示。**逐条给出具体原因**（空 / 协议不对 / 带 query / 带 userinfo…），
 * 不要笼统地写「地址无效」—— 用户改的时候需要知道往哪个方向改。
 */
fun webdavUrlError(raw: String): String? =
    when (val base = normalizeBase(raw)) {
        is BaseUrl.Invalid -> base.reason
        else -> null
    }

fun webdavUserError(raw: String): String? =
    if (raw.isBlank()) "账号不能为空" else null

/** 新建文件夹时名字的长度上限。**是显示约束不是协议约束** —— 主流的文件系统给到 255 字节， */
/** 但一个几十个字的文件夹名在面包屑和设备上都没法看，64 已经远超需要。 */
private const val MAX_FOLDER_NAME = 64

/**
 * 新建文件夹的名字能不能用。
 *
 * ⚠️ 挡掉斜杠是**必须的**：名字会被拼进路径（`addPathSegment` 会把它编码掉，
 * 所以带斜杠的名字在协议上是合法的），但它进了路径之后**再列出来就变成了两层** ——
 * 用户看到一个自己没建过的层级结构，而面包屑和「相对路径」全都对不上。
 */
fun webdavFolderNameError(raw: String): String? {
    val name = raw.trim()
    return when {
        name.isEmpty() -> "名字不能为空"
        name.contains('/') || name.contains('\\') -> "名字里不能有斜杠"
        name == "." || name == ".." -> "这个名字用不了，换一个"
        name.length > MAX_FOLDER_NAME -> "最多 $MAX_FOLDER_NAME 个字"
        else -> null
    }
}
