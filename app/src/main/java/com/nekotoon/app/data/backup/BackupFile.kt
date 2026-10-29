package com.nekotoon.app.data.backup

import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** 备份文件的 `format` 标记。对不上就是「这不是本应用的备份」。 */
const val BACKUP_FORMAT = "wnacgreader.favorites"

/**
 * 当前写出的备份版本。
 *
 * ## ⚠️ 加字段时的规矩
 *
 * 备份文件是**只读输入**，我们不会去改写用户服务器上已有的那份。所以将来加 v2 时，
 * **唯一的兼容手段是「新字段带默认值」**，不做任何文件级迁移。这意味着：
 *
 * - [BackupFile.format] / [BackupFile.version] 这两个**判据字段永远不给默认值**
 *   （不给默认值 → 编码时一定写得出去；解码时缺了它就抛异常，正是我们要的「拒绝」）；
 * - **其余每一个字段都必须有默认值**，否则新版本加一个字段，老备份就再也解不出来了。
 *
 * 只要 [SUPPORTED_VERSION] 还没涨，上面这条只约束「给已有字段加东西」的情况；
 * 一旦涨到 2，老版本（v1）的备份必须仍然能读进来。
 */
const val SUPPORTED_VERSION = 1

/** 备份文件的后缀。文件名本身是本地日期，见 [backupFileName]。 */
const val BACKUP_FILE_SUFFIX = ".json"

/**
 * 一份备份的全部内容。
 *
 * ## 为什么带作品元数据
 *
 * `favorites` 表里只有 `aid` + `addedAt`，标题和封面的唯一来源是 `albums` 表，
 * 而书架收藏列表是 `favorites JOIN albums` 的**内连接**。只导出 aid 的话，恢复之后
 * 首页每张卡片都亮着 ♥（`observeFavoriteIds` 只读收藏表），书架收藏 tab 却空空如也 ——
 * 所以每条收藏都带一份元数据快照。
 *
 * **不重新拉 API**：恢复 500 本 = 500 个请求，会直接撞上限流。
 */
@Serializable
data class BackupFile(
    val format: String,
    val version: Int,
    val exportedAt: Long,
    val appVersion: String = "",
    val groups: List<BackupGroup> = emptyList(),
    /** 标签分组。加在标签之前的那一版备份没有这一项，落空表。 */
    val tagGroups: List<BackupTagGroup> = emptyList(),
    /** 收藏标签。旧备份没有这一项，落空表。 */
    val tags: List<BackupTag> = emptyList(),
    val favorites: List<BackupFavorite> = emptyList(),
)

/**
 * 一个分组。
 *
 * ⚠️ **只有名字，没有 id。** `favorite_groups.id` 是 `AUTOINCREMENT`，只在本机这一个库里
 * 有意义 —— 卸载重装后会从 1 重新发号，换机后更是完全对不上。导入时按**名字**认领。
 *
 * ⚠️ 也不能拿 [createdAt] 当身份：`LibraryDao.setGroups` 里同一次保存新建的多个分组
 * **共用同一个时间戳**，它不唯一。这里保留它只是为了导入时**保住分组的显示顺序**。
 *
 * ⚠️ 代价（已知，不打算修）：在 A 机把「待读」改名成「稍后读」，B 机导入时会多出一个
 * 「待读」。用户删掉即可。
 */
@Serializable
data class BackupGroup(
    val name: String,
    val createdAt: Long,
    val pinned: Boolean = true,
)

/**
 * 一个标签分组。
 *
 * ⚠️ 只有名字，没有 id（同 [BackupGroup]）：id 只在本机这一个库里有意义，导入按名字认领。
 * [createdAt] 只用来保住抽屉顺序。
 */
@Serializable
data class BackupTagGroup(
    val name: String,
    val createdAt: Long = 0,
)

/**
 * 一个收藏标签。
 *
 * ⚠️ 身份就是 [name]，没有 id。[addedAt] 只用来保住列表顺序（书架「标签」列倒序），
 * 认领按名字 —— 同名的标签不会因为时间不同而变成两条。
 *
 * [group] 是**分组名**；`null` = 未分组。引用了备份里没声明的分组名时，导入按未分组处理。
 */
@Serializable
data class BackupTag(
    val name: String,
    val addedAt: Long = 0,
    val group: String? = null,
)

/**
 * 一条收藏。
 *
 * [groups] 是**分组名**的列表；[album] 是元数据快照。
 *
 * ⚠️ [addedAt] 必须原样写回，**不能在导入时用 `now()`** —— 收藏列表按 `addedAt` 倒序排，
 * 全部写成导入时刻等于把用户攒了几个月的人肉排序一次抹平。
 */
@Serializable
data class BackupFavorite(
    val aid: Long,
    val addedAt: Long,
    val groups: List<String> = emptyList(),
    val album: BackupAlbum? = null,
)

/**
 * 作品元数据快照。
 *
 * ⚠️ [cover] 存的是 **API 原样的 `//img*.wnacg.download/…`**，绝不存换过域名的 URL
 * （同 `AlbumEntity` 的类注释：换过域名的 URL 一落库就死了）。渲染时一律过 `coverUrl()`。
 */
@Serializable
data class BackupAlbum(
    val title: String,
    val cover: String,
    val category: String = "",
    val pages: Int = 0,
    val author: String = "",
    /** 合集（`pages` 是话数）。旧备份没有这一项，落 `false`。 */
    val isSeries: Boolean = false,
)

/** 解码结果。**不抛异常** —— 调用方每次都要把它翻成一句给用户看的话。 */
sealed interface BackupParse {
    data class Ok(val file: BackupFile) : BackupParse

    /** [reason] 是可以直接显示给用户的整句。 */
    data class Bad(val reason: String) : BackupParse
}

// ---------------- 文件名 ----------------

/**
 * `2026-09-20` → `2026-09-20.json`。
 *
 * 用**本地日期**：用户看到的是「今天」，跨时区旅行带来的歧义可以忽略
 * （那天多一份或少一份，不影响恢复）。
 *
 * 定长数字串的字典序就是时间序，所以列举时按文件名倒序排即可，
 * **不需要去解析 WebDAV 的 `getlastmodified`**（少一处解析失败面）。
 */
fun backupFileName(date: LocalDate): String = "$date$BACKUP_FILE_SUFFIX"

private val BACKUP_NAME = Regex("""(\d{4})-(\d{2})-(\d{2})\Q$BACKUP_FILE_SUFFIX\E""")

/** 文件名 → 日期。不是本应用命名的文件返回 `null`（列举时据此过滤）。 */
fun parseBackupDate(name: String): LocalDate? {
    val m = BACKUP_NAME.matchEntire(name) ?: return null
    return runCatching {
        LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
    }.getOrNull()
}

// ---------------- 编解码 ----------------

fun encodeBackup(file: BackupFile, json: Json): String = json.encodeToString(file)

/**
 * 解码并校验。
 *
 * 三道门，**每一道失败都要给出用户看得懂的理由**：
 * 1. 能解成 [BackupFile]（`format` / `version` 没有默认值，缺了就在这里抛）；
 * 2. `format` 是 [BACKUP_FORMAT]；
 * 3. `version` 是我们认识的（`> SUPPORTED_VERSION` 明确说「来自更新版本的应用」，
 *    而不是含混地归到「不是本应用的备份」）。
 */
fun decodeBackup(text: String, json: Json): BackupParse {
    val file = runCatching { json.decodeFromString<BackupFile>(text) }.getOrElse {
        return BackupParse.Bad("这不是本应用的备份文件")
    }
    if (file.format != BACKUP_FORMAT) return BackupParse.Bad("这不是本应用的备份文件")
    if (file.version > SUPPORTED_VERSION) {
        return BackupParse.Bad("这个备份来自更新版本的应用（v${file.version}），当前只认到 v$SUPPORTED_VERSION")
    }
    if (file.version < 1) return BackupParse.Bad("这个备份的版本号读不出来（v${file.version}）")
    return BackupParse.Ok(file)
}
