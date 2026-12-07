package com.nekotoon.app.data.repo

import com.nekotoon.app.data.api.ApiException
import com.nekotoon.app.data.api.WnacgService
import com.nekotoon.app.data.api.apiUrl
import com.nekotoon.app.data.api.dto.AccountData
import com.nekotoon.app.data.api.unwrap
import com.nekotoon.app.data.net.LineManager
import com.nekotoon.app.data.prefs.AccountStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first

/** 登录态。`Unknown` = 还没读回本地凭据（冷启动最初一瞬）。 */
sealed interface AccountState {
    data object Unknown : AccountState
    data object LoggedOut : AccountState
    data class LoggedIn(val user: AccountUser) : AccountState
}

/** 已登录账号的最小展示信息。头像已补成绝对 URL（可能为空 = 没有头像）。 */
data class AccountUser(
    val uid: Long,
    val username: String,
    val account: String,
    val avatar: String,
)

/**
 * 官方站点账号。
 *
 * **只服务于需要登录的能力**（AI 翻译 / AI 上色等）。本地书架（收藏 / 分组 / 进度）
 * 完全独立，不因登录而改动 —— 这一点是这次接入的前提。
 *
 * ## 登录态挂在设备 token 上
 *
 * 官方客户端的登录流程是 `handshake` → `login`，登录成功后**不返回额外的会话令牌**
 * （见 1.2.5 bundle 的 `login` / `setUser`）。后续请求照旧只带
 * `X-Token` / `X-Ts` / `X-Sign`，服务端按握手时的 `device` 识别登录态。
 *
 * 代价是 token 只在内存里：进程一死就要重新登录。官方为此把账号密码存进
 * `auth_cred_v1`、启动时 `silentRelogin`；本类同样在 [bootstrap] 里做一次静默重登。
 */
class AccountRepo(
    private val service: WnacgService,
    private val lines: LineManager,
    private val store: AccountStore,
    private val pwaAuthRef: java.util.concurrent.atomic.AtomicReference<String> =
        java.util.concurrent.atomic.AtomicReference(""),
) {

    private val _state = MutableStateFlow<AccountState>(AccountState.Unknown)
    val state: StateFlow<AccountState> = _state.asStateFlow()

    /** 正在提交登录（界面用来禁用按钮、避免重复提交）。 */
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private var bootstrapped = false

    /** 内存中的 `X-Pwa-Auth`，由拦截器同步读取；登出时清空。 */
    var pwaAuth: String
        get() = pwaAuthRef.get()
        private set(value) {
            pwaAuthRef.set(value)
        }

    /**
     * 冷启动静默重登。
     *
     * ⚠️ **必须由 `ProxyGate` 放行之后调用**（同 `bootstrapDownloads`）：
     * 代理检测门禁还没放行时不能发任何请求。
     *
     * 没有本地凭据时只置 [AccountState.LoggedOut]，不发请求。
     * 重登失败也置 [AccountState.LoggedOut] —— 凭据**保留**，失败可能只是网络问题，
     * 下次冷启动还会再试。真正作废凭据只在 [logout] 里。
     */
    suspend fun bootstrap() {
        if (bootstrapped) return
        bootstrapped = true
        if (_state.value !is AccountState.Unknown) return

        runCatching { store.pwaAuth.first() }.getOrNull()?.takeIf { it.isNotBlank() }?.let {
            pwaAuth = it
        }
        val credential = runCatching { store.credentials.first() }.getOrNull()
        if (credential == null) {
            _state.value = AccountState.LoggedOut
            return
        }
        runCatching { login(credential.account, credential.password) }
            .onFailure { if (_state.value is AccountState.Unknown) _state.value = AccountState.LoggedOut }
    }

    /** 账号密码登录。成功后落盘凭据与 `pwa_auth`，供 [bootstrap] 静默重登。 */
    suspend fun login(account: String, password: String): AccountUser {
        _busy.value = true
        try {
            val (user, auth) = lines.withLine { base ->
                val data = service.login(loginUrl(base), account, password).unwrap()
                data.toUser(base) to data.pwa_auth
            }
            if (auth.isNotBlank()) pwaAuth = auth
            runCatching { store.save(account, password, auth) }
            _state.value = AccountState.LoggedIn(user)
            return user
        } finally {
            _busy.value = false
        }
    }

    /** 遇 401 时拿本地凭据静默重登一次（对应官方 `tryReloginOnce`）。 */
    suspend fun reloginOnce(): Boolean {
        val credential = runCatching { store.credentials.first() }.getOrNull() ?: return false
        return runCatching { login(credential.account, credential.password); true }.getOrDefault(false)
    }

    /**
     * 拉一次 `act=me`，刷新资料。
     *
     * `code=401` = 服务端认为这台设备未登录（token 换了 / 会话过期），
     * 置 [AccountState.LoggedOut] 并返回 `null`；其余失败原样抛出。
     */
    suspend fun refresh(): AccountUser? = lines.withLine { base ->
        val data = try {
            service.me(apiUrl(base, "me")).unwrap()
        } catch (e: ApiException) {
            if (e.code == UNAUTHORIZED) {
                _state.value = AccountState.LoggedOut
                return@withLine null
            }
            throw e
        }
        if (data.pwa_auth.isNotBlank()) {
            pwaAuth = data.pwa_auth
            runCatching { store.savePwaAuth(data.pwa_auth) }
        }
        data.toUser(base).also { _state.value = AccountState.LoggedIn(it) }
    }

    /**
     * 登出。**本地一定清干净**，服务端那次请求失败也不影响结果
     * （凭据已经作废，下次冷启动不会再拿它去登）。
     */
    suspend fun logout() {
        runCatching { lines.withLine { base -> service.logout(apiUrl(base, "logout")) } }
        pwaAuth = ""
        runCatching { store.clear() }
        _state.value = AccountState.LoggedOut
    }

    private fun AccountData.toUser(base: String) = AccountUser(
        uid = uid,
        // `username` 为空时退回账号名，界面至少有个能认的标识
        username = username.ifBlank { account },
        account = account,
        avatar = normalizeAvatar(base, avatar),
    )

    private companion object {
        /** `stub` 侧 `ApiEnvelope` 的未登录码（`{"code":401,"msg":"未登入"}`）。 */
        const val UNAUTHORIZED = 401
    }
}

/**
 * `act=login` 的 URL。
 *
 * ⚠️ **参数不在 URL 里** —— 官方这个 action 是 POST + form body，
 * 账号密码由 [WnacgService.login] 的 `@Field` 放进请求体。
 * 把这些参数拼进 query 会得到一个「未输入账号密码」的响应。
 *
 * 独立成函数是为了让单测能钉住这条边界。
 */
internal fun loginUrl(base: String): String = apiUrl(base, "login")

/** 官方 `normAvatar` 的规则：空串与占位图（`no_avatar` / `nopic`）都当「没有头像」。 */
private val NO_AVATAR = Regex("no_avatar|nopic", RegexOption.IGNORE_CASE)

/**
 * 头像路径 → 绝对 URL。规则同官方 `setUser`：先 trim，再排掉占位图，
 * 最后按 [resolveApiAsset] 拼 base。
 */
internal fun normalizeAvatar(base: String, raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty() || NO_AVATAR.containsMatchIn(trimmed)) return ""
    return resolveApiAsset(base, trimmed)
}
