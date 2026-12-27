package com.nekotoon.app.ui.settings

import com.nekotoon.app.data.backup.BackupPart
import com.nekotoon.app.data.backup.parseBackupDate
import com.nekotoon.app.data.net.BaseUrl
import com.nekotoon.app.data.net.joinBase
import com.nekotoon.app.data.net.normalizeBase
import com.nekotoon.app.data.net.urlOrNull
import com.nekotoon.app.data.prefs.BackupStamp
import com.nekotoon.app.data.prefs.WebdavSettings
import com.nekotoon.app.data.repo.BackupDiff
import com.nekotoon.app.ui.common.formatDate
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** 距上次成功备份超过该天数时，主页对应行追加「建议备份」。仅影响文案，不影响行为。 */
const val WEBDAV_STALE_DAYS = 7L

/**
 * 入口地址 + 选中的文件夹 = 实际使用的基址。`null` = 无法构成（地址空 / 非法 / 含 `..`）。
 * **全项目仅此处拼接这两段** —— `BackupRepo` 亦复用该函数，避免两处规则不一致。
 */
fun webdavBase(settings: WebdavSettings): String? =
    normalizeBase(joinBase(settings.url, settings.folder).orEmpty()).urlOrNull()

/**
 * 三个字段都填了，而且**入口地址**能用 —— **不含文件夹**。
 *
 * ⚠️ 「备份文件夹」那一行用它，不能用 [webdavConfigured]：后者要求文件夹非空，
 * 而那一页正是把文件夹选出来的地方 —— 拿它当判据，文件夹为空时那一行会被自己锁死，
 * 用户永远选不了。
 */
fun webdavCredentialsFilled(settings: WebdavSettings): Boolean =
    settings.user.isNotBlank() &&
        settings.password.isNotBlank() &&
        webdavBase(settings.copy(folder = "")) != null

/**
 * 配置**填完整了**：三样都填了，且已经选好文件夹。
 *
 * ⚠️ **这只是「填完了」，不是「连得上」。** 连接不预检 —— 真连不上的时候，
 * 目录页 / 恢复页 / 备份结果会各自报出来（那才是错误发生的地方）。
 * 预检一次既挡不住下一秒的断网，又会因为网络抖一下就把整块界面锁死。
 *
 * ⚠️ **必须有文件夹。** 备份文件不该散落在服务商的入口目录里；而且「入口地址」
 * 那一层有的服务商根本不给写。`folder` 为空的一律不算 —— 界面上表现为
 * 「立即备份」「从备份中恢复」灰着，出路就是去「备份文件夹」选一个。
 */
fun webdavConfigured(settings: WebdavSettings): Boolean =
    webdavCredentialsFilled(settings) &&
        settings.folder.isNotBlank() &&
        webdavBase(settings) != null

/**
 * 收藏页同步键的引导语：`null` = 可以同步；否则是**缺的那一步**。
 *
 * 顺序与备份页一致：先看总开关，再看凭证，最后才是文件夹 —— 开关没开时先说「还差文件夹」
 * 会把用户引到一条本来就走不通的路上。
 */
fun webdavSyncHint(settings: WebdavSettings): String? = when {
    !settings.enabled -> "先在「设置 → 书架与同步」里打开开关。"
    !webdavCredentialsFilled(settings) -> "先在「设置 → 书架与同步」里填好地址、账号和密码。"
    settings.folder.isBlank() -> "还差一个「备份文件夹」，去「设置 → 书架与同步」里选一个。"
    webdavBase(settings) == null -> "WebDAV 地址不可用，去「设置 → 书架与同步」里检查一下。"
    else -> null
}

/** 「备份文件夹」那一行的摘要。空 = 还没选。 */
fun webdavFolderLabel(folder: String): String =
    folder.trim().trim('/').ifEmpty { "还没选" }

/** 地址是否为不安全的 `http://`。界面据此决定是否显示常驻的明文风险说明。 */
fun isInsecureHttp(url: String): Boolean = normalizeBase(url) is BaseUrl.InsecureHttp

/**
 * 主页对应行的摘要。该行是用户唯一会被动看到的状态提示（二级页详情需主动进入），
 * 因此文案虽短，也必须明确表达**失败**状态。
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
 * 备份列表中一行的日期文案。入参为**文件名**而非时间戳：刻意不解析服务器的
 * `getlastmodified`，以减少解析失败面（见 `parsePropfind`）。超过 30 天直接显示日期。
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

/** 两个时间戳相差的**自然日**数（按本地日期计算，非按 24 小时计）。 */
fun daysBetween(from: Long, to: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
    val a = Instant.ofEpochMilli(from).atZone(zone).toLocalDate()
    val b = Instant.ofEpochMilli(to).atZone(zone).toLocalDate()
    return ChronoUnit.DAYS.between(a, b)
}

private fun BackupPart.countLabel(stamp: BackupStamp): String = when (this) {
    BackupPart.FAVORITES -> "${stamp.favorites} 本收藏"
    BackupPart.TAGS -> "${stamp.tags} 个标签"
}

internal fun backupResultMessage(stamps: Map<BackupPart, BackupStamp>): String {
    val saved = stamps.filterValues { !it.failed }
    val errors = stamps.filterValues { it.failed }
    return buildList {
        if (saved.isNotEmpty()) {
            add(saved.entries.joinToString("、", prefix = "已备份 ") { (part, stamp) -> part.countLabel(stamp) })
        }
        errors.entries.groupBy { it.value.error }.forEach { (error, entries) ->
            add("${entries.joinToString("和") { it.key.label }}备份失败，$error")
        }
    }.joinToString("\n")
}

/** 切换模式或部分失败后，分别显示各项上次成功的时间。 */
internal fun lastBackupSummary(parts: Set<BackupPart>, stamps: Map<BackupPart, BackupStamp>): String {
    val times = parts.associateWith { part ->
        stamps[part]?.takeIf { it.hasSuccess }?.let { webdavStamp(it.okAt) }
    }
    if (times.values.all { it == null }) return "还没有备份过"
    val shared = times.values.distinct().singleOrNull()
    if (shared != null) {
        return parts.joinToString(" · ", prefix = "$shared · ") { it.countLabel(stamps.getValue(it)) }
    }
    return times.entries.joinToString("\n") { (part, time) -> "${part.label} · ${time ?: "还没有备份过"}" }
}

/** 失败 / 成功时间戳 → `2026-09-20 14:32`。 */
fun webdavStamp(at: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val zoned = Instant.ofEpochMilli(at).atZone(zone)
    return "${formatDate(at, zone)} ${"%02d".format(zoned.hour)}:${"%02d".format(zoned.minute)}"
}

/**
 * 覆盖确认框里那句「云端有 **32 本收藏、1 个分组、3 个标签** 不在本机」的中间那段。
 *
 * 只列真的少了的那几项 —— 少的是收藏就别提分组，否则用户会去数一个根本没丢的东西。
 * 全为 0 时返回空串（调用方那一分支不会走到，但不该在这里抛异常）。
 */
fun cloudOnlyLabel(diff: BackupDiff): String = buildList {
    if (diff.cloudOnlyFavorites > 0) add("${diff.cloudOnlyFavorites} 本收藏")
    if (diff.cloudOnlyGroups > 0) add("${diff.cloudOnlyGroups} 个收藏分组")
    if (diff.cloudOnlyTags > 0) add("${diff.cloudOnlyTags} 个标签")
    if (diff.cloudOnlyTagGroups > 0) add("${diff.cloudOnlyTagGroups} 个标签分组")
}.joinToString("、")

// ---------------- 输入框的行内校验 ----------------

/**
 * 服务器地址的错误提示。**逐条给出具体原因**（空 / 协议不符 / 含 query / 含 userinfo 等），
 * 不得笼统使用「地址无效」。
 */
fun webdavUrlError(raw: String): String? =
    when (val base = normalizeBase(raw)) {
        is BaseUrl.Invalid -> base.reason
        else -> null
    }

fun webdavUserError(raw: String): String? =
    if (raw.isBlank()) "账号不能为空" else null

fun webdavPasswordError(raw: String): String? =
    if (raw.isBlank()) "密码不能为空" else null

/** 新建文件夹名称的长度上限。**属显示约束而非协议约束**（主流文件系统提供 255 字节）。 */
private const val MAX_FOLDER_NAME = 64

/**
 * 新建文件夹名称是否可用。
 * ⚠️ 拦截斜杠是**必须的**：含斜杠的名称再次列举时会被解析为两层，用户将看到未创建的
 * 层级结构，且面包屑与相对路径均无法对应。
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
