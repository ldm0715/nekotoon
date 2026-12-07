package com.nekotoon.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * ⚠️ **单独一个 DataStore，和 `settings` / `app_lock` / `webdav` 都分开。**
 *
 * `allowBackup="true"`，而备份规则的 `<exclude>` 只能按文件排 —— 官方站点账号密码
 * 属于凭据，不该被云备份带走。单独占一个文件才能只排它一个，理由同 `LockStore` /
 * `WebdavStore`。
 *
 * ## 为什么存明文
 *
 * 跟随 `AppLock.kt` / `WebdavStore` 已定下的边界：**不引 Keystore**（备份 / 恢复或
 * 清除锁屏密码之后会失效，是一条新的失败面）。这里换来的也只是「本机应用私有目录里的
 * 两个字符串」。官方客户端同样只是 XOR + base64 混淆，不是真加密。
 *
 * 密码用于**冷启动静默重登** —— 官方 `silentRelogin` 同款做法：登录态挂在内存里的
 * 握手 token 上，进程一死就没了，只能拿账号密码重新换一次。
 */
private val Context.accountDataStore: DataStore<Preferences> by preferencesDataStore(name = "account")

/** 静默重登用的账号密码。 */
data class AccountCredential(val account: String, val password: String)

class AccountStore(private val context: Context) {

    private object Keys {
        val ACCOUNT = stringPreferencesKey("account")
        val PASSWORD = stringPreferencesKey("password")
    }

    /**
     * 读不到 / 任一字段为空都返回 `null`（= 没有可重登的凭据）。
     *
     * ⚠️ 两个 key 必须从**同一次** `map` 出 —— 分两条流会让界面先看到新账号、
     * 再看到旧密码，中间那一帧是在撒谎（同 `WebdavStore.settings` 的理由）。
     */
    val credentials: Flow<AccountCredential?> = context.accountDataStore.data.map { prefs ->
        val account = prefs[Keys.ACCOUNT].orEmpty()
        val password = prefs[Keys.PASSWORD].orEmpty()
        if (account.isBlank() || password.isBlank()) null else AccountCredential(account, password)
    }

    suspend fun save(account: String, password: String) = context.accountDataStore.edit {
        it[Keys.ACCOUNT] = account
        it[Keys.PASSWORD] = password
    }

    suspend fun clear() = context.accountDataStore.edit {
        it.remove(Keys.ACCOUNT)
        it.remove(Keys.PASSWORD)
    }
}
