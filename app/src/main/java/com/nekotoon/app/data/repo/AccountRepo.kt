package com.nekotoon.app.data.repo

import com.nekotoon.app.data.api.ApiException
import com.nekotoon.app.data.api.WnacgService
import com.nekotoon.app.data.api.apiUrl
import com.nekotoon.app.data.api.dto.AccountData
import com.nekotoon.app.data.api.dto.ContentBlocks
import com.nekotoon.app.data.api.dto.UserSex
import com.nekotoon.app.data.api.unwrap
import com.nekotoon.app.data.net.LineManager
import com.nekotoon.app.data.prefs.AccountStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** 登录态。`Unknown` = 还没读回本地凭据（冷启动最初一瞬）。 */
sealed interface AccountState {
    data object Unknown : AccountState
    data object LoggedOut : AccountState
    data class LoggedIn(val user: AccountUser) : AccountState
}

/** 已登录账号的展示信息。头像已补成绝对 URL（为空表示无头像）。 */
data class AccountUser(
    val uid: Long,
    val username: String,
    val account: String,
    val avatar: String,
    val psign: String = "",
    val sex: UserSex = UserSex.SECRET,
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

    private val blockRevision = MutableStateFlow(0L)

    /** 账号切换或屏蔽规则变化时，已打开的列表需要重新向服务端获取结果。 */
    internal val contentChanges = state.map { (it as? AccountState.LoggedIn)?.user?.uid }
        .distinctUntilChanged()
        .combine(blockRevision) { uid, revision -> uid to revision }
        .drop(1)

    private suspend fun <T> withAccountLine(uid: Long, request: suspend (String) -> T): T = withAuthRetry(uid) {
        lines.withLine { base ->
            if ((_state.value as? AccountState.LoggedIn)?.user?.uid != uid) {
                throw ApiException(UNAUTHORIZED, "账号已变更，请重新加载")
            }
            request(base)
        }
    }

    internal suspend fun contentBlocks(uid: Long, edit: BlockEdit?): ContentBlocks =
        withAccountLine(uid) { service.contentBlocks(it, edit) }

    internal val corrections = object : CorrectionApi {
        override suspend fun suggest(keyword: String) = lines.withLine { service.suggestTags(it, keyword) }

        override suspend fun status(uid: Long, aid: Long) =
            withAccountLine(uid) { service.correctionStatus(it, aid) }

        override suspend fun submit(uid: Long, aid: Long, correction: Correction) =
            withAccountLine(uid) { service.submitCorrection(it, aid, correction) }
    }

    internal fun invalidateBlockedContent() {
        blockRevision.update { it + 1 }
    }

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
     * 修改昵称、个人签名与性别。成功后同步更新内存登录态。
     */
    suspend fun updateProfile(
        nickname: String,
        signature: String,
        sex: UserSex,
    ): AccountUser {
        val valid = when (val check = validateProfileInput(nickname, signature)) {
            is ProfileValidation.Valid -> check
            is ProfileValidation.Invalid -> throw IllegalArgumentException(check.message)
        }
        withAuthRetry {
            lines.withLine { base ->
                service.updateProfile(
                    url = updateProfileUrl(base),
                    nicename = valid.nickname,
                    psign = valid.signature,
                    sex = sex.code,
                ).unwrap()
            }
        }
        val current = (_state.value as? AccountState.LoggedIn)?.user
        val updated = current?.copy(
            username = valid.nickname,
            psign = valid.signature,
            sex = sex,
        ) ?: AccountUser(
            uid = 0L,
            username = valid.nickname,
            account = "",
            avatar = "",
            psign = valid.signature,
            sex = sex,
        )
        _state.value = AccountState.LoggedIn(updated)
        return updated
    }

    /**
     * 上传头像（纯 Base64 JPEG 字节）。成功后更新内存登录态并附加时间戳刷新缓存。
     */
    suspend fun uploadAvatar(
        imgBase64: String,
        nowMs: () -> Long = System::currentTimeMillis,
    ): String {
        require(imgBase64.isNotBlank()) { "无法读取图片" }
        val newAvatarUrl = withAuthRetry {
            lines.withLine { base ->
                val data = service.uploadAvatar(uploadAvatarUrl(base), imgBase64).unwrap()
                val normalized = normalizeAvatar(base, data.url)
                appendAvatarCacheBuster(normalized, nowMs())
            }
        }
        val current = (_state.value as? AccountState.LoggedIn)?.user
        if (current != null && newAvatarUrl.isNotBlank()) {
            _state.value = AccountState.LoggedIn(current.copy(avatar = newAvatarUrl))
        }
        return newAvatarUrl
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

    private suspend fun <T> withAuthRetry(uid: Long? = null, block: suspend () -> T): T = try {
        block()
    } catch (e: ApiException) {
        val sameAccount = uid == null || (_state.value as? AccountState.LoggedIn)?.user?.uid == uid
        if (e.code == UNAUTHORIZED && sameAccount && reloginOnce()) {
            block()
        } else {
            throw e
        }
    }

    private fun AccountData.toUser(base: String) = AccountUser(
        uid = uid,
        // `username` 为空时退回账号名，界面至少有个能认的标识
        username = username.ifBlank { account },
        account = account,
        avatar = normalizeAvatar(base, avatar),
        psign = psign.trim(),
        sex = UserSex.fromCode(sex),
    )

    private companion object {
        /** `stub` 侧 `ApiEnvelope` 的未登录码（`{"code":401,"msg":"未登入"}`）。 */
        const val UNAUTHORIZED = 401
    }
}

/** 昵称最大字数（对齐官方 1.2.5 客户端）。 */
const val PROFILE_NICKNAME_MAX_LENGTH = 20

/** 个人签名最大字数（对齐官方 1.2.5 客户端）。 */
const val PROFILE_SIGNATURE_MAX_LENGTH = 100

/** 编辑资料前端校验结果。 */
sealed interface ProfileValidation {
    data class Valid(val nickname: String, val signature: String) : ProfileValidation
    data class Invalid(val message: String) : ProfileValidation
}

/** 校验昵称与个人签名（trim 后判空与长度上限）。 */
fun validateProfileInput(nickname: String, signature: String): ProfileValidation {
    val trimmedName = nickname.trim()
    val trimmedSign = signature.trim()
    return when {
        trimmedName.isEmpty() -> ProfileValidation.Invalid("昵称不能为空")
        trimmedName.length > PROFILE_NICKNAME_MAX_LENGTH ->
            ProfileValidation.Invalid("昵称最多 $PROFILE_NICKNAME_MAX_LENGTH 个字")
        trimmedSign.length > PROFILE_SIGNATURE_MAX_LENGTH ->
            ProfileValidation.Invalid("个人签名最多 $PROFILE_SIGNATURE_MAX_LENGTH 个字")
        else -> ProfileValidation.Valid(trimmedName, trimmedSign)
    }
}

internal fun loginUrl(base: String): String = apiUrl(base, "login")

internal fun updateProfileUrl(base: String): String = apiUrl(base, "update_profile")

internal fun uploadAvatarUrl(base: String): String = apiUrl(base, "upload_avatar")

/** 给新上传的头像 URL 附加时间戳参数，绕开旧磁盘/内存缓存。 */
internal fun appendAvatarCacheBuster(url: String, timestampMs: Long): String {
    if (url.isBlank()) return ""
    val sep = if ('?' in url) '&' else '?'
    return "$url${sep}t=$timestampMs"
}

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
