package com.nekotoon.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

/**
 * ⚠️ **单独一个 DataStore，和 `settings` 分开**（见 `SettingsStore.kt` 顶部那个）。
 *
 * ## 为什么不在 `settings` 里加两个 key
 *
 * `allowBackup="true"`，而 `res/xml/backup_rules.xml` /
 * `data_extraction_rules.xml` 的 `<exclude>` **只能按文件排**，排不了单独的 key。
 * 塞进 `settings` 就只有两个选择：
 *
 * 1. 密码哈希被云备份带走 —— 一个「防旁人」的锁没必要把凭据送到别人的服务器上；
 * 2. 整个 `settings` 都不再参与备份 —— 主题、线路、搜索历史全丢，代价太大。
 *
 * 单独一个文件才能只排它一个。
 */
private val Context.lockDataStore: DataStore<Preferences> by preferencesDataStore(name = "app_lock")

/**
 * 启动密码的存储。
 *
 * ## 默认值取的是「**不锁**」这一侧
 *
 * 这和项目里其它隐私项**刚好相反** —— `hideRecents` / `workMode` 都是「读不到就
 * 先藏起来」。这里不行：读不到就锁住 = 把用户永久关在自己 App 外面，那是最糟的
 * 失败方式。所以数据损坏时退化成「没有锁」，而不是「打不开」。
 *
 * 但**「还没读回来」和「确实没设锁」必须分开** —— 那是 [AppLockState.Unknown]
 * 存在的理由。把它当成「没锁」，冷启动就会先亮一帧内容再盖锁屏。
 */
class LockStore(
    private val context: Context,
    private val json: Json,
) {

    private object Keys {
        val CREDENTIAL = stringPreferencesKey("credential")
        val BIOMETRIC = booleanPreferencesKey("biometric")
    }

    /**
     * 当前凭据，以及生物识别快捷解锁的开关。
     *
     * ⚠️ 两个键在**同一次 `map`** 里一起取，调用方拿到的永远是一份自洽的快照。
     * 见 [AppLockState.On] 上的说明。
     *
     * ⚠️ 解析失败时返回 [AppLockState.Off]（= 不锁），这是**有意**的：
     * 哈希都解不出来的时候，用户本来也没有任何办法进来，锁住只是把 App 变成砖。
     * 唯一的触发场景是代码改动导致 `LockCredential` 的字段变了 —— 那是评审时该发现的事。
     */
    val state: Flow<AppLockState> = context.lockDataStore.data.map { prefs ->
        val raw = prefs[Keys.CREDENTIAL] ?: return@map AppLockState.Off
        runCatching { json.decodeFromString<LockCredential>(raw) }
            .map { AppLockState.On(it, prefs[Keys.BIOMETRIC] ?: false) }
            .getOrElse { AppLockState.Off }
    }

    /**
     * 生物识别快捷解锁的开关。只有设了凭据时才有意义。
     *
     * 设置页读这条实时流；**门禁不要用它** —— 门禁取的是 [state] 快照里的那一份。
     */
    val biometricEnabled: Flow<Boolean> =
        context.lockDataStore.data.map { it[Keys.BIOMETRIC] ?: false }

    /**
     * 设置或清除凭据。传 `null` 就是**关掉启动密码**。
     *
     * 关掉时**连生物识别开关一起清**：留着一个没有主凭据的生物识别开关，下次重新设密码时
     * 会「莫名其妙地已经开着」，而用户在关锁那一刻的意图显然是「全都不要了」。
     */
    suspend fun setCredential(credential: LockCredential?) = edit { prefs ->
        if (credential == null) {
            prefs.remove(Keys.CREDENTIAL)
            prefs.remove(Keys.BIOMETRIC)
        } else {
            prefs[Keys.CREDENTIAL] = json.encodeToString(credential)
        }
    }

    suspend fun setBiometricEnabled(enabled: Boolean) = edit { it[Keys.BIOMETRIC] = enabled }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.lockDataStore.edit(block)
    }
}
