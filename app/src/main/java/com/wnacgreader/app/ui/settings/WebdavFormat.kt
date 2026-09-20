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

/** 距上次成功备份超过该天数时，主页对应行追加「建议备份」。仅影响文案，不影响行为。 */
const val WEBDAV_STALE_DAYS = 7L

/**
 * 入口地址 + 选中的文件夹 = 实际使用的基址。`null` = 无法构成（地址空 / 非法 / 含 `..`）。
 * **全项目仅此处拼接这两段** —— `BackupRepo` 亦复用该函数，避免两处规则不一致。
 */
fun webdavBase(settings: WebdavSettings): String? =
    normalizeBase(joinBase(settings.url, settings.folder).orEmpty()).urlOrNull()

/** 配置是否可用。**密码留空合法** —— 部分 WebDAV 服务对局域网开放。 */
fun webdavConfigured(settings: WebdavSettings): Boolean =
    settings.user.isNotBlank() && webdavBase(settings) != null

/** 「文件夹」一行的摘要。空 = 直接使用入口地址。 */
fun webdavFolderLabel(folder: String): String =
    folder.trim().trim('/').ifEmpty { "用入口地址" }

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

/** 失败 / 成功时间戳 → `2026-09-20 14:32`。 */
fun webdavStamp(at: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val zoned = Instant.ofEpochMilli(at).atZone(zone)
    return "${formatDate(at, zone)} ${"%02d".format(zoned.hour)}:${"%02d".format(zoned.minute)}"
}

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
