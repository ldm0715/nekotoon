package com.nekotoon.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.nekotoon.app.data.backup.BackupPart
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * ⚠️ **单独一个 DataStore，和 `settings` / `app_lock` 都分开。**
 *
 * ## 为什么不能塞进 `settings`
 *
 * `allowBackup="true"`，而 `res/xml/backup_rules.xml` /
 * `data_extraction_rules.xml` 的 `<exclude>` **只能按文件排，排不了单独的 key**。
 * 塞进 `settings` 就只有两个选择：
 *
 * 1. WebDAV 密码被云备份带走 —— 它是**第三方服务的凭据**，泄露面比本地那个启动锁
 *    还大（账号直接被人拿走），不该送到别人的服务器上；
 * 2. 整个 `settings` 都不再参与备份 —— 主题、线路、搜索历史全丢，代价太大。
 *
 * 单独一个文件才能只排它一个。这也是 `LockStore` 单独存在的同一条理由。
 *
 * ## 代价：换机后要重填一次
 *
 * 排除之后，换机 / 重装会连地址和账号一起没掉。这是**有意的**，界面上写明了这一点
 * （「换机或重装后需要重新填写地址和密码」）—— 比起把密码送到云端，让用户重填三次
 * 是这个功能里更划算的一边。
 *
 * ## 为什么是明文
 *
 * 跟随 `AppLock.kt:20-28` 已经定下的边界：**不引 Keystore**。它会在备份 / 恢复或
 * 清除锁屏密码之后失效，那是一条**新的失败面**；而这里换来的只是一句
 * 「本机应用私有目录里的一个字符串」——密码本来就要明文交给 WebDAV 服务器。
 */
private val Context.webdavDataStore: DataStore<Preferences> by preferencesDataStore(name = "webdav")

/** 全新配置的默认备份目录名。见 [webdavFolderOrDefault]。 */
const val DEFAULT_WEBDAV_FOLDER = "nekotoon"

/**
 * 用户的 WebDAV 配置。
 *
 * [url] 和 [folder] 是**两段**：[url] 是服务商给的 WebDAV 入口（用户填 / 粘贴，
 * 例如 `https://dav.jianguoyun.com/dav/`），[folder] 是他在浏览页里**点出来的**
 * 相对目录名（例如 `nekotoon`）。拼成实际基址的规则见 `joinBase`。
 *
 * ⚠️ [folder] 为空串就是「直接用入口地址」—— **老配置就是这个形状**（那一版要求把
 * 文件夹写在地址后面），所以这一项**没有任何迁移**。读不到这个 key 时给什么，
 * 见 [webdavFolderOrDefault] —— 那里不能简单地给个默认名。
 */
@Serializable
data class WebdavSettings(
    val enabled: Boolean = false,
    val url: String = "",
    val folder: String = "",
    val user: String = "",
    val password: String = "",
)

/**
 * 读不到 `folder` 这个 key 时的取值。
 *
 * ⚠️ **必须与 [url] 联动，不能直接给 [DEFAULT_WEBDAV_FOLDER]。** 浏览页出现之前，
 * 用户是把文件夹写在地址里的（`…/dav/我的备份`），那个 key 从来没写过。一律给默认名
 * 会让他们的基址变成 `…/dav/我的备份/nekotoon` —— 一个服务器上不存在的目录，
 * 升一次级就变成「目标文件夹在服务器上不存在」，而他们什么也没改。
 *
 * 所以只有**从没配过**（地址也空）才给默认目录。
 */
fun webdavFolderOrDefault(stored: String?, url: String?): String = when {
    stored != null -> stored
    url.isNullOrBlank() -> DEFAULT_WEBDAV_FOLDER
    else -> ""
}

/**
 * 上一次备份的结果。
 *
 * ⚠️ **成功和失败各有自己的时间戳，谁也不覆盖谁。** 合成一个「最后一次结果」的话，
 * 一次失败就会把「上次成功是三天前」这个信息抹掉，而那正是用户判断
 * 「我还安不安全」时唯一要看的东西。
 *
 * 这里**只记备份**，不记恢复 —— 恢复是用户在页面上按的，结果当场就弹框告诉他了，
 * 不需要一条常驻状态。而备份可能是在他没盯着屏幕的时候失败的。
 */
@Serializable
data class BackupStamp(
    /** 上一次**成功**备份的时刻。`0` = 从来没成功过。 */
    val okAt: Long = 0,
    val favorites: Int = 0,
    val groups: Int = 0,
    val tags: Int = 0,
    val tagGroups: Int = 0,
    /** 上一次**失败**的原因（可直接显示）。`null` = 最近一次是成功的。 */
    val error: String? = null,
    val errorAt: Long = 0,
) {
    val hasSuccess: Boolean get() = okAt > 0
    val failed: Boolean get() = error != null
}

/** 旧版只有一条记录，标签数大于零时可确认该次备份也包含标签。 */
internal fun backupStamps(
    legacy: BackupStamp?,
    favorites: BackupStamp?,
    tags: BackupStamp?,
): Map<BackupPart, BackupStamp> = buildMap {
    (favorites ?: legacy)?.let { put(BackupPart.FAVORITES, it) }
    (tags ?: legacy?.takeIf { it.tags > 0 })?.let { put(BackupPart.TAGS, it) }
}

class WebdavStore(
    private val context: Context,
    private val json: Json,
) {

    private object Keys {
        val ENABLED = booleanPreferencesKey("enabled")
        val URL = stringPreferencesKey("url")
        val FOLDER = stringPreferencesKey("folder")
        val USER = stringPreferencesKey("user")
        val PASSWORD = stringPreferencesKey("password")
        val LAST = stringPreferencesKey("last")
        val FAVORITES_LAST = stringPreferencesKey("favorites_last")
        val TAG_LAST = stringPreferencesKey("tag_last")
    }

    /**
     * 配置。五个值**必须从同一次 `map` 出** —— 分成五条流的话，界面会先显示新地址
     * 再显示旧账号，中间那一帧是在撒谎（同 `SettingsStore.downloadLocation` 的理由）。
     */
    val settings: Flow<WebdavSettings> = context.webdavDataStore.data.map(::readSettings)

    private fun readSettings(prefs: Preferences): WebdavSettings = WebdavSettings(
        enabled = prefs[Keys.ENABLED] ?: false,
        url = prefs[Keys.URL].orEmpty(),
        folder = webdavFolderOrDefault(prefs[Keys.FOLDER], prefs[Keys.URL]),
        user = prefs[Keys.USER].orEmpty(),
        password = prefs[Keys.PASSWORD].orEmpty(),
    )

    /**
     * 上一次备份的结果。
     *
     * 解析失败时返回 `null`（= 当作「还没备份过」），**不是**抛异常也不是显示成失败：
     * 那个字段只是个提示，解不出来的时候最不该做的是拦住整个页面。
     */
    private fun stamp(raw: String?): BackupStamp? =
        raw?.let { runCatching { json.decodeFromString<BackupStamp>(it) }.getOrNull() }

    private fun readStamps(prefs: Preferences) = backupStamps(
        legacy = stamp(prefs[Keys.LAST]),
        favorites = stamp(prefs[Keys.FAVORITES_LAST]),
        tags = stamp(prefs[Keys.TAG_LAST]),
    )

    val last: Flow<Map<BackupPart, BackupStamp>> = context.webdavDataStore.data.map(::readStamps)

    private fun updateLocation(key: Preferences.Key<String>, value: String, prefs: MutablePreferences) {
        if (prefs[key] != value) {
            prefs.remove(Keys.LAST)
            prefs.remove(Keys.FAVORITES_LAST)
            prefs.remove(Keys.TAG_LAST)
            prefs[key] = value
        }
    }

    suspend fun setEnabled(enabled: Boolean) = edit { it[Keys.ENABLED] = enabled }

    suspend fun setUrl(url: String) = edit { updateLocation(Keys.URL, url.trim(), it) }

    /** 浏览页选中的相对路径。空串 = 直接用入口地址。 */
    suspend fun setFolder(folder: String) = edit { updateLocation(Keys.FOLDER, folder.trim().trim('/'), it) }

    suspend fun setUser(user: String) = edit { updateLocation(Keys.USER, user.trim(), it) }

    /** 密码**不 `trim`** —— 首尾空格可能是密码的一部分。 */
    suspend fun setPassword(password: String) = edit { it[Keys.PASSWORD] = password }

    suspend fun setLast(target: WebdavSettings, part: BackupPart, result: BackupStamp) = edit { prefs ->
        if (readSettings(prefs) != target) return@edit
        val key = if (part == BackupPart.TAGS) Keys.TAG_LAST else Keys.FAVORITES_LAST
        val previous = readStamps(prefs)[part] ?: BackupStamp()
        val updated = if (result.failed) {
            previous.copy(error = result.error, errorAt = result.errorAt)
        } else {
            result
        }
        prefs[key] = json.encodeToString(updated)
    }

    private suspend fun edit(
        block: (MutablePreferences) -> Unit,
    ) {
        context.webdavDataStore.edit(block)
    }
}
