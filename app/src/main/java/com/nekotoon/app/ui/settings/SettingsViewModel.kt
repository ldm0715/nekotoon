package com.nekotoon.app.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.nekotoon.app.data.download.DownloadMigrationWorker
import com.nekotoon.app.data.download.DownloadScheduler
import com.nekotoon.app.data.api.ApiException
import com.nekotoon.app.data.api.dto.UserSex
import com.nekotoon.app.data.api.dto.McolorQuotaData
import com.nekotoon.app.data.api.dto.MtrQuotaData
import com.nekotoon.app.data.log.ErrorLog
import com.nekotoon.app.data.log.ErrorLogEntry
import com.nekotoon.app.data.net.CnDirectPrefs
import com.nekotoon.app.data.net.CnDirectState
import com.nekotoon.app.data.net.DohProvider
import com.nekotoon.app.data.net.RemoteBackup
import com.nekotoon.app.data.net.RemoteFolder
import com.nekotoon.app.data.net.LinesUiState
import com.nekotoon.app.data.prefs.AppLockState
import com.nekotoon.app.data.prefs.AutoSpeed
import com.nekotoon.app.data.prefs.BackupStamp
import com.nekotoon.app.data.prefs.DEFAULT_CACHE_LIMIT_MB
import com.nekotoon.app.data.prefs.DEFAULT_THEME_SEED_ARGB
import com.nekotoon.app.data.prefs.DEFAULT_THEME_STYLE
import com.nekotoon.app.data.prefs.LockMethod
import com.nekotoon.app.data.prefs.ReaderDirection
import com.nekotoon.app.data.prefs.ReaderMode
import com.nekotoon.app.data.prefs.SearchHistoryLimit
import com.nekotoon.app.data.prefs.SettingsStore
import com.nekotoon.app.data.prefs.ShelfMode
import com.nekotoon.app.data.prefs.StartTab
import com.nekotoon.app.data.prefs.ThemeColorSpec
import com.nekotoon.app.data.prefs.ThemeMode
import com.nekotoon.app.data.prefs.ThemeSource
import com.nekotoon.app.data.prefs.WebdavSettings
import com.nekotoon.app.data.prefs.WorkMode
import com.nekotoon.app.data.prefs.createCredential
import com.nekotoon.app.data.repo.AccountState
import com.nekotoon.app.data.repo.BackupPreview
import com.nekotoon.app.data.repo.BackupRepo
import com.nekotoon.app.data.repo.OfficialSyncState
import com.nekotoon.app.data.repo.RestorePreview
import com.nekotoon.app.di.AppContainer
import com.nekotoon.app.ui.common.Notice
import com.nekotoon.app.ui.common.brief
import com.nekotoon.app.ui.common.toUiError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SettingsViewModel(private val container: AppContainer) : ViewModel() {

    val lines: StateFlow<LinesUiState> = container.lineManager.state

    /** 配色模式。默认跟随系统。 */
    val themeMode: StateFlow<ThemeMode> = container.settings.themeMode
        .stateIn(viewModelScope, SharingStarted.Eagerly, ThemeMode.SYSTEM)

    /** 配色色板 id。空串 = 默认色板（未知 id 一律回落默认）。 */
    val themeSource: StateFlow<ThemeSource> = container.settings.themeSource
        .stateIn(viewModelScope, SharingStarted.Eagerly, ThemeSource.CUSTOM)

    /** 自定义配色的种子色（ARGB）。存量的旧色板 id 已在 store 层迁移。 */
    val themeSeed: StateFlow<Int> = container.settings.themeSeed
        .stateIn(viewModelScope, SharingStarted.Eagerly, DEFAULT_THEME_SEED_ARGB)

    /** 配色风格名（`PaletteStyle.name`）。 */
    val themeStyle: StateFlow<String> = container.settings.themeStyle
        .stateIn(viewModelScope, SharingStarted.Eagerly, DEFAULT_THEME_STYLE)

    /** 色彩规范版本（2021 / 2025）。 */
    val themeColorSpec: StateFlow<ThemeColorSpec> = container.settings.themeColorSpec
        .stateIn(viewModelScope, SharingStarted.Eagerly, ThemeColorSpec.SPEC_2025)

    /** 用户通过「+」添加的自定义颜色预设列表。 */
    val customThemeSeeds: StateFlow<List<Int>> = container.settings.customThemeSeeds
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** 工作场合模式。默认 MOSAIC。 */
    val workMode: StateFlow<WorkMode> = container.settings.workMode
        .stateIn(viewModelScope, SharingStarted.Eagerly, WorkMode.MOSAIC)

    /** 在「最近任务」里隐藏内容。默认 `true`，仅 Android 13+ 生效。 */
    val hideRecents: StateFlow<Boolean> = container.settings.hideRecents
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    /**
     * 禁止截图（`FLAG_SECURE`）。
     *
     * ⚠️ 初值取 `false`，与 [hideRecents] 的「安全侧」约定**相反**：它同时挡掉用户自己
     * 按截屏键，属显式 opt-in，见 `SettingsStore.blockScreenshots`。
     */
    val blockScreenshots: StateFlow<Boolean> = container.settings.blockScreenshots
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /**
     * 启动时检查代理。
     *
     * ⚠️ 初值取 `false`，与 [hideRecents] 的「安全侧」约定**相反**：该功能为显式 opt-in，
     * 读取完成前必须如实显示「已关闭」，不得先按已启用渲染。
     */
    val proxyGuard: StateFlow<Boolean> = container.settings.proxyGuard
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** 图片磁盘缓存的上限（MB）。非安全设置，初值直接取 [DEFAULT_CACHE_LIMIT_MB]。 */
    val cacheLimitMb: StateFlow<Int> = container.settings.cacheLimitMb
        .stateIn(viewModelScope, SharingStarted.Eagerly, DEFAULT_CACHE_LIMIT_MB)

    /**
     * 启动密码的凭据。
     *
     * ⚠️ 初值必须取 [AppLockState.Unknown] 而非 `Off`：将「尚未读取完成」当作「未设锁」，
     * 界面会先渲染为「未设置」再跳变至「数字密码」。`AppLockGate` 同样使用 `Unknown`。
     */
    val lockState: StateFlow<AppLockState> = container.lockStore.state
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppLockState.Unknown)

    /** 生物识别快捷解锁的开关。 */
    val lockBiometric: StateFlow<Boolean> = container.lockStore.biometricEnabled
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /**
     * 官方站点登录态。
     *
     * ⚠️ 初值取 [AccountState.Unknown]（同 `lockState`）：把「还没读回凭据」当成
     * 「未登录」，账号页会先闪一下登录表单再变成已登录。
     */
    val account: StateFlow<AccountState> = container.accountRepo.state
    internal val contentBlocks = ContentBlockController(
        scope = viewModelScope,
        account = account,
        request = container.accountRepo::contentBlocks,
        postNotice = ::postNotice,
        onChanged = container.accountRepo::invalidateBlockedContent,
    )

    /** 当前书架模式（本地 / 官方）。 */
    val shelfMode: StateFlow<ShelfMode> = container.settings.shelfMode
        .stateIn(viewModelScope, SharingStarted.Eagerly, ShelfMode.LOCAL)

    val officialSyncState: StateFlow<OfficialSyncState> = container.shelfCoordinator.officialSyncState

    val officialSyncMeta: StateFlow<SettingsStore.OfficialSyncMeta> =
        container.shelfCoordinator.officialSyncMeta
            .stateIn(viewModelScope, SharingStarted.Eagerly, SettingsStore.OfficialSyncMeta())

    /** 官方书架的分类列表（供「默认书架」下拉选择）。 */
    val officialFavClasses: StateFlow<List<com.nekotoon.app.data.db.FavoriteGroupEntity>> =
        container.officialShelfRepo.observeGroups()
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** 官方模式快捷收藏（点 ♥ 不选分组）的默认分类 ID；0 表示未分组。 */
    val officialDefaultFavcid: StateFlow<Long> = container.settings.officialDefaultFavcid
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0L)

    fun setOfficialDefaultFavcid(favcid: Long) {
        viewModelScope.launch { container.settings.setOfficialDefaultFavcid(favcid) }
    }

    fun setShelfMode(mode: ShelfMode) {
        viewModelScope.launch {
            container.settings.setShelfMode(mode)
            if (mode == ShelfMode.OFFICIAL && account.value is AccountState.LoggedIn) {
                container.shelfCoordinator.syncOfficialFavorites()
                container.shelfCoordinator.syncOfficialHistory()
            }
        }
    }

    fun syncOfficialShelf(forceFull: Boolean = false) {
        if (account.value !is AccountState.LoggedIn) {
            postNotice("请先登录官方账号")
            return
        }
        viewModelScope.launch {
            val favRes = container.shelfCoordinator.syncOfficialFavorites(forceFull = forceFull)
            val hisRes = container.shelfCoordinator.syncOfficialHistory()
            val err = favRes.exceptionOrNull() ?: hisRes.exceptionOrNull()
            if (err != null) {
                postNotice(err.toUiError().message)
            } else {
                postNotice(if (forceFull) "官方书架已全量同步" else "官方书架已同步")
            }
        }
    }

    /** 正在提交登录。 */
    val accountBusy: StateFlow<Boolean> = container.accountRepo.busy

    /** 登录失败的原因。内联显示在表单里，成功后由新状态顶掉。 */
    private val _accountError = MutableStateFlow<String?>(null)
    val accountError: StateFlow<String?> = _accountError

    /** 编辑资料保存中 / 头像上传中 / 内联报错。 */
    private val _profileBusy = MutableStateFlow(false)
    val profileBusy: StateFlow<Boolean> = _profileBusy

    private val _avatarBusy = MutableStateFlow(false)
    val avatarBusy: StateFlow<Boolean> = _avatarBusy

    private val _profileError = MutableStateFlow<String?>(null)
    val profileError: StateFlow<String?> = _profileError

    private var profileRefreshedUid: Long? = null

    /** 当前登录账号的 AI 翻译 / AI 上色额度状态。 */
    private val _aiQuota = MutableStateFlow(AiQuotaUiState())
    val aiQuota: StateFlow<AiQuotaUiState> = _aiQuota

    /** 中国直连加速（VIP 图片通道）运行态与流量额度。 */
    val cnDirect: StateFlow<CnDirectState> = container.cnDirectManager.state

    /** 中国直连加速用户开关偏好。 */
    val cnDirectPrefs: StateFlow<CnDirectPrefs> = container.cnDirectManager.prefs

    fun dismissAccountError() {
        _accountError.value = null
    }

    fun dismissProfileError() {
        _profileError.value = null
    }

    /** 进入账号页时同步一次 `act=me`，补齐签名与性别等完整个人资料。 */
    fun refreshAccountProfileIfNeeded() {
        val user = (account.value as? AccountState.LoggedIn)?.user ?: return
        if (profileRefreshedUid == user.uid) return
        profileRefreshedUid = user.uid
        viewModelScope.launch {
            runCatching { container.accountRepo.refresh() }
                .onFailure { profileRefreshedUid = null }
        }
    }

    fun updateProfile(
        nickname: String,
        signature: String,
        sex: UserSex,
        onSuccess: () -> Unit,
    ) {
        if (_profileBusy.value) return
        _profileError.value = null
        _profileBusy.value = true
        viewModelScope.launch {
            runCatching { container.accountRepo.updateProfile(nickname, signature, sex) }
                .onSuccess {
                    _profileBusy.value = false
                    postNotice("资料已更新")
                    onSuccess()
                }
                .onFailure { e ->
                    _profileBusy.value = false
                    _profileError.value = profileErrorText(e)
                }
        }
    }

    fun uploadAvatar(imgBase64: String) {
        if (_avatarBusy.value) return
        _profileError.value = null
        _avatarBusy.value = true
        viewModelScope.launch {
            runCatching { container.accountRepo.uploadAvatar(imgBase64) }
                .onSuccess {
                    _avatarBusy.value = false
                    postNotice("头像已更新")
                }
                .onFailure { e ->
                    _avatarBusy.value = false
                    _profileError.value = profileErrorText(e)
                }
        }
    }

    fun reportProfileError(message: String) {
        _profileError.value = message
    }

    fun loginAccount(account: String, password: String) {
        if (account.isBlank() || password.isBlank()) return
        _accountError.value = null
        viewModelScope.launch {
            runCatching { container.accountRepo.login(account.trim(), password) }
                .onSuccess {
                    profileRefreshedUid = null
                    postNotice("已登录")
                    refreshAiQuota()
                    refreshCnDirect()
                }
                .onFailure { _accountError.value = accountErrorText(it) }
        }
    }

    fun logoutAccount() {
        _accountError.value = null
        _profileError.value = null
        profileRefreshedUid = null
        _aiQuota.value = AiQuotaUiState()
        container.cnDirectManager.clear()
        viewModelScope.launch {
            container.accountRepo.logout()
            runCatching { container.shelfCoordinator.clearOfficialMirror() }
            postNotice("已退出登录")
        }
    }

    /** 已登录且尚未加载过直连状态时按本地快照决定是否同步。 */
    fun loadCnDirectIfNeeded() {
        val user = (account.value as? AccountState.LoggedIn)?.user ?: return
        val cur = cnDirect.value
        if (cur.loading || cur.loaded) return
        viewModelScope.launch { container.cnDirectManager.restoreAndSyncIfNeeded(user.uid) }
    }

    /** 手动刷新直连状态、流量额度与大陆直连环境探测。 */
    fun refreshCnDirect() {
        if (account.value !is AccountState.LoggedIn) return
        viewModelScope.launch { container.cnDirectManager.sync(force = true) }
    }

    /** 手动测试当前网络到直连节点的延迟。 */
    fun probeCnDirect() {
        if (account.value !is AccountState.LoggedIn) return
        viewModelScope.launch {
            val res = container.cnDirectManager.probeNode()
            postNotice(
                if (res.cn) "直连节点延迟 ${res.ms} ms"
                else "直连不可用，已使用普通线路",
            )
        }
    }

    fun setCnDirectEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.cnDirectManager.updatePrefs { it.copy(enabled = enabled) }
            val s = cnDirect.value
            if (enabled && s.hasPkg && !s.expired && s.vt.isBlank()) {
                container.cnDirectManager.sync(force = true)
            }
        }
    }

    fun setCnDirectThumb(enabled: Boolean) {
        viewModelScope.launch { container.cnDirectManager.updatePrefs { it.copy(thumb = enabled) } }
    }

    fun setCnDirectWebp(enabled: Boolean) {
        viewModelScope.launch { container.cnDirectManager.updatePrefs { it.copy(webp = enabled) } }
    }

    fun setCnDirectOrig(enabled: Boolean) {
        viewModelScope.launch { container.cnDirectManager.updatePrefs { it.copy(orig = enabled) } }
    }

    fun setCnDirectDl(enabled: Boolean) {
        viewModelScope.launch { container.cnDirectManager.updatePrefs { it.copy(dl = enabled) } }
    }

    /** 已登录且尚未加载过额度时拉取一次。 */
    fun loadAiQuotaIfNeeded() {
        if (account.value !is AccountState.LoggedIn) return
        val cur = _aiQuota.value
        if (cur.loading || cur.loaded) return
        refreshAiQuota()
    }

    /** 手动刷新 AI 翻译与 AI 上色额度。 */
    fun refreshAiQuota() {
        if (account.value !is AccountState.LoggedIn) return
        if (_aiQuota.value.loading) return
        _aiQuota.value = _aiQuota.value.copy(loading = true, error = null)
        viewModelScope.launch {
            runCatching { container.aiRepo.aiCenterSummary() }
                .onSuccess { data ->
                    _aiQuota.value = AiQuotaUiState(
                        loaded = true,
                        mtr = data.mtr_quota,
                        color = data.color_quota,
                        mtrMaint = data.mtr_maint?.maint ?: 0,
                        colorMaint = data.color_maint?.maint ?: 0,
                    )
                }
                .onFailure { e ->
                    _aiQuota.value = _aiQuota.value.copy(
                        loading = false,
                        error = e.toUiError().message,
                    )
                }
        }
    }

    /** 用翻译月卡天数兑换 AI 上色额度。 */
    fun exchangeMcolorQuota(days: Int) {
        if (_aiQuota.value.exchanging) return
        _aiQuota.value = _aiQuota.value.copy(exchanging = true)
        viewModelScope.launch {
            runCatching { container.aiRepo.mcolorExchange(days) }
                .onSuccess { env ->
                    if (env.code == 0) {
                        val updated = env.data?.quota
                        if (updated != null) {
                            _aiQuota.value = _aiQuota.value.copy(color = updated, exchanging = false)
                        } else {
                            _aiQuota.value = _aiQuota.value.copy(exchanging = false)
                            refreshAiQuota()
                        }
                        postNotice(env.data?.msg?.takeIf { it.isNotBlank() } ?: "兑换成功")
                    } else {
                        _aiQuota.value = _aiQuota.value.copy(exchanging = false)
                        postNotice(env.msg?.takeIf { it.isNotBlank() } ?: "兑换失败")
                    }
                }
                .onFailure {
                    _aiQuota.value = _aiQuota.value.copy(exchanging = false)
                    postNotice("兑换失败，请稍后再试")
                }
        }
    }

    /** DoH 服务商。系统 DNS 优先，失败时才用它兜底。 */
    val dohProvider: StateFlow<DohProvider> = container.settings.dohProvider
        .stateIn(viewModelScope, SharingStarted.Eagerly, DohProvider.DEFAULT)

    init {
        // ⚠️ 仅恢复持久化状态，**不探测**。全项目不存在自动探测点 ——
        // 探测全部线路会一次性发出 8~10 个请求，出口 IP 被限速时还会形成自锁。
        viewModelScope.launch {
            container.lineManager.bootstrapIfNeeded()
        }
    }

    /**
     * ⚠️ 探测方法均为 `suspend`，**刻意不在 `viewModelScope` 内 launch**：该作用域属于
     * Activity，在其内启动协程会导致退出线路页后测速继续执行。应由调用方以
     * `rememberCoroutineScope()` 启动，组合销毁即取消。`select*` / `reset*` 保持不变。
     */
    suspend fun refreshLines() = container.lineManager.refresh()

    suspend fun probeOne(base: String) = container.lineManager.probeOne(base)

    /** 手动固定。固定后 `refresh()` 不再抢占，仅探测不可达时解除。 */
    fun selectLine(base: String) {
        viewModelScope.launch { container.lineManager.select(base) }
    }

    fun resetLines() {
        viewModelScope.launch { container.lineManager.reset() }
    }

    suspend fun probeImgDomains() = container.lineManager.probeImgDomains()

    suspend fun probeImgDomain(domain: String) = container.lineManager.probeImgDomain(domain)

    fun selectImgDomain(domain: String) {
        viewModelScope.launch { container.lineManager.selectImgDomain(domain) }
    }

    fun resetImgDomain() {
        viewModelScope.launch { container.lineManager.resetImgDomain() }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { container.settings.setThemeMode(mode) }
    }

    fun setThemeSource(source: ThemeSource) {
        viewModelScope.launch { container.settings.setThemeSource(source) }
    }

    fun setThemeSeed(argb: Int) {
        viewModelScope.launch { container.settings.setThemeSeed(argb) }
    }

    fun setThemeStyle(name: String) {
        viewModelScope.launch { container.settings.setThemeStyle(name) }
    }

    fun setThemeColorSpec(spec: ThemeColorSpec) {
        viewModelScope.launch { container.settings.setThemeColorSpec(spec) }
    }

    fun addCustomThemeSeed(argb: Int) {
        viewModelScope.launch {
            container.settings.addCustomThemeSeed(argb)
            container.settings.setThemeSeed(argb)
            container.settings.setThemeSource(ThemeSource.CUSTOM)
        }
    }

    fun removeCustomThemeSeed(argb: Int) {
        viewModelScope.launch { container.settings.removeCustomThemeSeed(argb) }
    }

    /**
     * 界面用打包进来的字体，默认 `true`。
     *
     * `MainActivity` 订阅同一个 Flow 并把值传进 `NekoToonTheme` ——
     * 所以写入后下一帧整屏文字自行换字形，不需要重启。
     */
    val bundledFont: StateFlow<Boolean> = container.settings.bundledFont
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    fun setBundledFont(enabled: Boolean) {
        viewModelScope.launch { container.settings.setBundledFont(enabled) }
    }

    /**
     * 主底栏随滚动收起，默认 `false`。
     *
     * `AppNavHost` 订阅它（驱动底栏显隐），所以写入后立刻生效，不用重进页面。
     */
    val chromeAutoHide: StateFlow<Boolean> = container.settings.chromeAutoHide
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun setChromeAutoHide(enabled: Boolean) {
        viewModelScope.launch { container.settings.setChromeAutoHide(enabled) }
    }

    /** 沉浸式视图总开关（首页精选轮播 + 详情页全幅头图）。 */
    val immersiveView: StateFlow<Boolean> = container.settings.immersiveView
        .stateIn(viewModelScope, SharingStarted.Eagerly, container.settings.mirroredImmersiveView())

    fun setImmersiveView(enabled: Boolean) {
        viewModelScope.launch { container.settings.setImmersiveView(enabled) }
    }

    fun setWorkMode(mode: WorkMode) {
        viewModelScope.launch { container.settings.setWorkMode(mode) }
    }

    // ---------- 阅读设置的默认值 ----------
    //
    // ⚠️ 这几个是**默认值**，只由本页写。阅读器弹层里改的方式 / 画质 / 方向 / 自动速度
    // 只对本次阅读生效，不写回这里（见 `ReaderViewModel.setMode`）。

    val readerMode: StateFlow<ReaderMode> = container.settings.readerMode
        .stateIn(viewModelScope, SharingStarted.Eagerly, ReaderMode.VERTICAL)

    val readerHighSpeed: StateFlow<Boolean> = container.settings.highSpeed
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val readerDirection: StateFlow<ReaderDirection> = container.settings.readerDirection
        .stateIn(viewModelScope, SharingStarted.Eagerly, ReaderDirection.LTR)

    val readerAutoSpeed: StateFlow<AutoSpeed> = container.settings.readerAutoSpeed
        .stateIn(viewModelScope, SharingStarted.Eagerly, AutoSpeed.NORMAL)

    /** ⚠️ 初值必须与 `SettingsStore` 的默认值一致，否则首帧会闪一下。 */
    val readerVolumeKey: StateFlow<Boolean> = container.settings.readerVolumeKey
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** 默认打开的 tab。⚠️ 写入后**当次进程不生效**，新值于下次冷启动生效。 */
    val startTab: StateFlow<StartTab> = container.settings.startTab
        .stateIn(viewModelScope, SharingStarted.Eagerly, StartTab.HOME)

    fun setReaderMode(mode: ReaderMode) {
        viewModelScope.launch { container.settings.setReaderMode(mode) }
    }

    fun setReaderHighSpeed(highSpeed: Boolean) {
        viewModelScope.launch { container.settings.setHighSpeed(highSpeed) }
    }

    fun setReaderDirection(direction: ReaderDirection) {
        viewModelScope.launch { container.settings.setReaderDirection(direction) }
    }

    fun setReaderAutoSpeed(speed: AutoSpeed) {
        viewModelScope.launch { container.settings.setReaderAutoSpeed(speed) }
    }

    fun setReaderVolumeKey(enabled: Boolean) {
        viewModelScope.launch { container.settings.setReaderVolumeKey(enabled) }
    }

    fun setStartTab(tab: StartTab) {
        viewModelScope.launch { container.settings.setStartTab(tab) }
    }

    // ---------- 搜索历史 ----------

    /**
     * 搜索历史保留档位。
     *
     * ⚠️ 与上面那五个「默认值」不同：它**改完立刻生效**，改小的那次就把超出的记录裁掉了
     * （`SettingsStore.setSearchHistoryLimit`），所以没有「下次启动生效」一说。
     * 放在阅读设置那一组下面只是入口位置，跟阅读器无关。
     */
    val searchHistoryLimit: StateFlow<SearchHistoryLimit> = container.settings.searchHistoryLimit
        .stateIn(viewModelScope, SharingStarted.Eagerly, SearchHistoryLimit.DEFAULT)

    fun setSearchHistoryLimit(limit: SearchHistoryLimit) {
        viewModelScope.launch { container.settings.setSearchHistoryLimit(limit) }
    }

    /**
     * 修改「最近任务隐藏内容」。
     *
     * ⚠️ 无需像 [setDohEndpoints] 那样显式回灌：`MainActivity` 订阅了该 Flow，
     * 写入后下一帧自行生效。
     */
    fun setHideRecents(enabled: Boolean) {
        viewModelScope.launch { container.settings.setHideRecents(enabled) }
    }

    /**
     * 修改「禁止截图」。同 [setHideRecents]，无需显式回灌：`MainActivity` 订阅了该 Flow。
     */
    fun setBlockScreenshots(enabled: Boolean) {
        viewModelScope.launch { container.settings.setBlockScreenshots(enabled) }
    }

    /**
     * 修改「启动时检查代理」。
     *
     * ⚠️ 同 [setHideRecents]，无需显式回灌；当次进程不重新探测，新值于下次冷启动生效。
     */
    fun setProxyGuard(enabled: Boolean) {
        viewModelScope.launch { container.settings.setProxyGuard(enabled) }
    }

    /**
     * 修改图片缓存上限。
     *
     * ⚠️ **下次启动方生效** —— Coil 的 `DiskCache.maxSize` 为 `val`，运行时不可修改。
     * 界面必须写明这一点。
     */
    fun setCacheLimitMb(mb: Int) {
        viewModelScope.launch { container.settings.setCacheLimitMb(mb) }
    }

    /**
     * 清空图片磁盘缓存。**唯一操作 Coil 磁盘缓存的位置。**
     *
     * ⚠️ 声明为 `suspend`：调用方需等待清理完成后再统计占用。
     *
     * ⚠️ 仅清理磁盘，不得触碰内存缓存（会导致屏幕内已有图片重新解码）。
     *
     * ⚠️ 不得修改 `ImageRequest` 链路（`diskCacheKey` 由 `WorkSafe.kt` 设置），
     * 否则会触发 `WorkSafeGuardTest` 的源码守卫。
     */
    suspend fun clearImageCache() {
        withContext(Dispatchers.IO) {
            runCatching { container.imageLoader.diskCache?.clear() }
        }
    }

    // ---- 下载位置 ----

    /**
     * 当前下载位置及是否存在挂起的迁移。
     *
     * ⚠️ **两个值必须来自同一个 Flow**（`SettingsStore.downloadLocation`）：拆分为两条流时，
     * 界面会先渲染「已切换」再渲染「迁移中」，中间帧与实际状态不符。
     */
    val downloadLocation: StateFlow<SettingsStore.DownloadLocationState> = container.settings.downloadLocation
        .stateIn(viewModelScope, SharingStarted.Eagerly, SettingsStore.DownloadLocationState())

    /** 当前位置的显示名。私有目录为固定文案，SAF 下为「内部存储 / Documents / wnacg」。 */
    val downloadLocationLabel: StateFlow<String> = container.settings.downloadLocation
        .map { container.downloadLocation.storeFor(it.treeUri).label }
        .stateIn(viewModelScope, SharingStarted.Eagerly, container.downloadLocation.privateDirectory.label)

    /**
     * 迁移任务的实时状态。`null` = 无迁移排队或执行中。
     *
     * ⚠️ 无通知、无前台服务：迁移支持中断续跑（判据全部位于磁盘），被系统终止不构成数据事故。
     */
    val migration: StateFlow<WorkInfo?> = WorkManager.getInstance(container.appContext)
        .getWorkInfosForUniqueWorkFlow(DownloadMigrationWorker.UNIQUE_NAME)
        .map { list -> list.firstOrNull { !it.state.isFinished } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * 系统文件选择器返回结果。
     *
     * ⚠️ 授权必须自行取得：`OpenDocumentTree` 的 `parseResult` 仅返回 `Uri` 并丢弃 Intent
     * flags，故先尝试 `READ or WRITE`，失败后退回 `READ`，再经 `persistedUriPermissions`
     * 反查**写**权限。缺少写权限则功能无法成立：不反查会得到「设置成功」但下载全部失败的应用。
     *
     * @param onRejected 取得 uri 但未取得写权限时的回调（界面弹提示）。
     */
    fun chooseDownloadTree(uri: Uri, onRejected: () -> Unit) {
        viewModelScope.launch {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            val taken = runCatching {
                container.appContext.contentResolver.takePersistableUriPermission(uri, flags)
            }.isSuccess ||
                runCatching {
                    container.appContext.contentResolver
                        .takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }.isSuccess

            val writable = taken && container.appContext.contentResolver.persistedUriPermissions
                .any { it.uri == uri && it.isWritePermission }
            if (!writable) {
                onRejected()
                return@launch
            }

            val from = container.settings.downloadLocation.first().treeUri
            beginMigration(from = from, to = uri.toString())
        }
    }

    /** 恢复默认（应用私有目录）。复用**同一条迁移**路径，源可能为 SAF 目录。 */
    fun resetDownloadTree() {
        viewModelScope.launch {
            val from = container.settings.downloadLocation.first().treeUri ?: return@launch
            beginMigration(from = from, to = null)
        }
    }

    /**
     * 记录本次迁移并交由 WorkManager 执行。
     *
     * ⚠️ **不得在此修改 `DOWNLOAD_TREE_URI`** —— 它必须始终指向「当前实际使用的目录」。
     * 提前修改后若迁移中途失败，数据将分处两个目录，而应用只读取新目录。切换在 Worker 收尾。
     */
    private suspend fun beginMigration(from: String?, to: String?) {
        container.settings.setPendingMigration(
            SettingsStore.PendingMigration(fromTreeUri = from, toTreeUri = to),
        )
        // ⚠️ 立即关闸，以堵住「已写入 pending 但 Worker 尚未被调度」窗口内的下载入队
        DownloadScheduler.closeGate()
        DownloadMigrationWorker.enqueue(container.appContext)
    }

    fun retryMigration() {
        DownloadScheduler.closeGate()
        DownloadMigrationWorker.enqueue(container.appContext)
    }

    /** 存储页统计「已下载作品」使用。迁移中**源与目标均计入**。 */
    suspend fun downloadsBytes(): Long =
        container.downloadLocation.measuredBytes() + container.aiRepo.offlineColors.measuredBytes()

    // ---- 错误日志 ----
    //
    // 页面不直接碰 `data/log`，一律从这里转手 —— 同 `downloadsBytes` / `clearImageCache`。
    // 每个都是几 KB 的文件操作，切 IO 是必须的（主线程上做目录列举是 ANR 的经典来源）。

    suspend fun errorLogs(): List<ErrorLogEntry> = withContext(Dispatchers.IO) { ErrorLog.list() }

    suspend fun errorLogText(entry: ErrorLogEntry): String =
        withContext(Dispatchers.IO) { ErrorLog.read(entry) }

    suspend fun deleteErrorLog(entry: ErrorLogEntry) {
        withContext(Dispatchers.IO) { ErrorLog.delete(entry) }
    }

    suspend fun clearErrorLogs() {
        withContext(Dispatchers.IO) { ErrorLog.clear() }
    }

    /**
     * 设置主页那一行要的条数。
     *
     * 一次 `readdir`，**不进子目录、不算字节** —— 与存储页那条「不在主页做 IO」的规则
     * 不冲突（那边要的是递归求和，这边只是数文件名，20 个条目）。
     */
    private val _errorLogCount = MutableStateFlow(0)
    val errorLogCount: StateFlow<Int> = _errorLogCount

    fun refreshErrorLogCount() {
        viewModelScope.launch {
            _errorLogCount.value = withContext(Dispatchers.IO) { ErrorLog.count() }
        }
    }

    /** 迁移中即源与目标同时存在数据，存储页据此追加说明。 */
    val migrationSpansTwoLocations: StateFlow<Boolean> = container.settings.downloadLocation
        .map { it.migration != null }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /**
     * 放弃迁移：清除 pending 并删除目标中已创建的 `{aid}` 目录。
     *
     * ⚠️ **仅删除由本应用创建的 `{aid}`**，用户自行放置在目标根目录的文件不得改动。
     */
    fun abandonMigration() {
        viewModelScope.launch {
            val pending = container.settings.downloadLocation.first().migration ?: return@launch
            WorkManager.getInstance(container.appContext)
                .cancelUniqueWork(DownloadMigrationWorker.UNIQUE_NAME)

            runCatching {
                val target = container.downloadLocation.storeFor(pending.toTreeUri)
                target.albumIds().forEach { runCatching { target.deleteAlbum(it) } }
            }
            container.settings.clearPendingMigration()
            // ⚠️ 目标的 grant 不再需要，必须释放；from 的 grant **不得**在此释放，
            // 它对应当前正在使用的目录。
            pending.toTreeUri?.let { uri ->
                runCatching {
                    container.appContext.contentResolver.releasePersistableUriPermission(
                        Uri.parse(uri),
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                    )
                }
            }
            // ⚠️ 取消为异步操作，Worker 的 `finally` 也会开闸；此处先行开闸一次，
            // 避免「已取消但下载队列持续关闭」的中间态
            DownloadScheduler.openGate()
        }
    }

    // ---- 启动密码 ----

    /**
     * 设置新凭据。
     * ⚠️ 哈希（PBKDF2 十万次迭代）为同步计算，必须置于 `Dispatchers.Default`；
     * 在 `viewModelScope.launch` 内直接计算将阻塞主线程。
     */
    fun setAppLock(method: LockMethod, secret: String) {
        viewModelScope.launch {
            val credential = withContext(Dispatchers.Default) { createCredential(method, secret) }
            container.lockStore.setCredential(credential)
            postNotice("已设置启动密码")
        }
    }

    /**
     * 关闭启动密码。生物识别开关一并清除（见 `LockStore.setCredential`）。
     *
     * 不发提示：关掉之后本页的开关会翻回关闭态，那本身就是可见反馈。
     */
    fun clearAppLock() {
        viewModelScope.launch { container.lockStore.setCredential(null) }
    }

    fun setLockBiometric(enabled: Boolean) {
        viewModelScope.launch { container.lockStore.setBiometricEnabled(enabled) }
    }

    /**
     * 修改 DoH 服务商。
     *
     * ⚠️ `AppContainer.init` 只在启动时读一次 DataStore，写入后必须**显式回灌**
     * `DohDns`，否则要重启应用才生效。
     */
    fun setDohProvider(provider: DohProvider) {
        viewModelScope.launch {
            container.settings.setDohProvider(provider)
            container.dohDns.updateEndpoint(provider.endpoint)
            // 换端点后按新端点重新解析，不等缓存 TTL 到期
            container.dohDns.clearCache()
        }
    }

    // ---- WebDAV 备份 ----

    val webdavSettings: StateFlow<WebdavSettings> = container.webdavStore.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, WebdavSettings())

    /** 上一次备份的结果。**成功与失败各自持有时间戳**，见 `BackupStamp`。 */
    val lastBackup: StateFlow<BackupStamp?> = container.webdavStore.last
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * 是否有备份 / 恢复正在执行。
     * ⚠️ 该状态为**内存态**，不落盘（见 `BackupRepo.running`）：落盘后进程被终止将永久
     * 停留在「进行中」，界面按钮不可再触发。
     */
    val webdavRunning: StateFlow<BackupRepo.Running?> = container.backupRepo.running

    /** 单次操作的结果 / 失败原因，界面弹窗一次后由 [consumeWebdavNotice] 清除。 */
    private val _webdavNotice = MutableStateFlow<String?>(null)
    val webdavNotice: StateFlow<String?> = _webdavNotice

    fun consumeWebdavNotice() {
        _webdavNotice.value = null
    }

    /**
     * 一次性提示（提示条），由 `AppNavHost` 顶层转发给 `LocalNotifier`。
     *
     * 只服务于**拿不到完成时刻**的写入 —— 页面能自己判断成功的（清理缓存、批量删除…
     * 判据就在调用点）直接调 `LocalNotifier`，不必绕到这里。
     *
     * ⚠️ 全 App 只在 `SettingsViewModel` 上开一份：它是全 App 唯一实例、`AppNavHost`
     * 直接持有。别的 ViewModel 需要发提示时，优先看能不能在调用点判断。
     */
    private var noticeSeq = 0L
    private val _notice = MutableStateFlow<Notice?>(null)
    val notice: StateFlow<Notice?> = _notice

    fun consumeNotice() {
        _notice.value = null
    }

    /** `id` 递增：同一条文案连着发两次也要能触发第二次（`StateFlow` 靠相等性去重）。 */
    private fun postNotice(message: String) {
        _notice.value = Notice(++noticeSeq, message)
    }

    /** 恢复确认框所需的预览数据。`null` = 无待确认的恢复。 */
    private val _restorePreview = MutableStateFlow<RestorePreview?>(null)
    val restorePreview: StateFlow<RestorePreview?> = _restorePreview

    fun dismissRestorePreview() {
        _restorePreview.value = null
    }

    /** 覆盖确认框所需的对比数据。`null` = 无待确认的备份（今天还没有那份时也是 `null`）。 */
    private val _backupPreview = MutableStateFlow<BackupPreview?>(null)
    val backupPreview: StateFlow<BackupPreview?> = _backupPreview

    fun setWebdavEnabled(enabled: Boolean) {
        viewModelScope.launch { container.webdavStore.setEnabled(enabled) }
    }

    fun setWebdavUrl(url: String) {
        viewModelScope.launch {
            container.webdavStore.setUrl(url)
            // 更换服务器后，「上次备份」时间戳指向的是**另一个位置**的备份，应清除。
            // 同 [setWebdavFolder]。
            container.webdavStore.setLast(BackupStamp())
        }
    }

    fun setWebdavUser(user: String) {
        viewModelScope.launch { container.webdavStore.setUser(user) }
    }

    /**
     * 浏览页选中的文件夹（相对入口地址的路径）。空串 = 直接使用入口地址。
     *
     * ⚠️ 修改文件夹后**不保留**「上次备份」状态：更换目录后该时间戳指向**另一位置**的备份。
     */
    fun setWebdavFolder(folder: String) {
        viewModelScope.launch {
            container.webdavStore.setFolder(folder)
            container.webdavStore.setLast(BackupStamp())
        }
    }

    fun setWebdavPassword(password: String) {
        viewModelScope.launch { container.webdavStore.setPassword(password) }
    }

    /**
     * 「测试连接」。
     *
     * ⚠️ 使用**已保存的**配置而非界面正在编辑的值：待测地址为 `入口地址 + 选中的文件夹`，
     * 仅测入口地址时选中不存在的文件夹也会报告「连接正常」。
     *
     * @return 是否连通。界面据此决定要不要把总开关关掉（配置弹窗的「确定」= 存盘 + 测试）。
     */
    suspend fun testWebdav(): Boolean {
        val settings = webdavSettings.value
        val result = container.backupRepo.probe(
            url = settings.url,
            folder = settings.folder,
            user = settings.user,
            password = settings.password,
        )
        _webdavNotice.value = result.fold(
            // 成功不弹窗（弹窗关掉本身就是「配置被接受」的信号），改发一条提示条。
            onSuccess = {
                postNotice("连接正常")
                null
            },
            // ⚠️ **不得添加「连不上」之类的统一前缀。** 失败文案本身即完整语句且各不相同
            // （401 / 403 / 404 / 405 / 301 / 超时等），添加前缀会把真实原因移至第二行。
            onFailure = { it.brief() },
        )
        return result.isSuccess
    }

    /**
     * 「立即备份」。**先看一眼云端再写。**
     *
     * 今天那份已经存在时**不直接覆盖**：把两边的内容交给页面弹确认框（[backupPreview]），
     * 用户点「覆盖」才走 [confirmBackup]。今天还没有那份时是**新增**，不覆盖任何东西，
     * 也就没有可对比的两栏 —— 直接写。
     *
     * ⚠️ 本函数只管到「弹不弹框」为止，**真正的写入在 [writeBackup]**：那一趟才是
     * 不可取消的，跑在 `appScope` 上；这一步什么都没写，跑在页面自己的协程里，
     * 用户退出页面就跟着取消，正是想要的。
     */
    suspend fun startBackup() {
        container.backupRepo.backupPreview().fold(
            onSuccess = { preview ->
                if (preview.cloud == null) writeBackup() else _backupPreview.value = preview
            },
            onFailure = { _webdavNotice.value = "备份失败：${it.brief()}" },
        )
    }

    /** 用户在覆盖确认框里点了「覆盖」。 */
    fun confirmBackup() {
        _backupPreview.value = null
        writeBackup()
    }

    fun dismissBackupPreview() {
        _backupPreview.value = null
    }

    /**
     * 真正把备份推上去。**运行于 appScope 而非 viewModelScope**：用户可能中途离开设置页，
     * 取消会留下「结果未知」的状态。结果本身落在 DataStore 上，页面仅订阅该状态。
     */
    private fun writeBackup() {
        container.appScope.launch {
            val result = container.backupRepo.backup()
            _webdavNotice.value = result.fold(
                onSuccess = {
                    val stamp = container.webdavStore.last.first()
                    "备份完成：收藏 ${stamp?.favorites ?: 0} 本 · 分组 ${stamp?.groups ?: 0} 个 · 标签 ${stamp?.tags ?: 0} 个"
                },
                onFailure = { "备份失败：${it.brief()}" },
            )
        }
    }

    /** 服务器上已有的备份。**只读的一次列举**，随页面生命周期执行即可。 */
    suspend fun listBackups(): Result<List<RemoteBackup>> = container.backupRepo.list()

    /**
     * 「选择文件夹」浏览页使用：列举指定地址下的子文件夹。该操作只读且耗时短，
     * 随页面生命周期执行（`rememberCoroutineScope`）。
     */
    suspend fun listFolders(url: String): Result<List<RemoteFolder>> =
        container.backupRepo.listFolders(url)

    /** 浏览页的「新建文件夹」。成功时返回新文件夹的**地址**（可直接下钻）。 */
    suspend fun createFolder(parentUrl: String, name: String): Result<String> =
        container.backupRepo.createFolder(parentUrl, name.trim())

    /**
     * 下载一份备份并解析其内容。
     *
     * ⚠️ 界面必须**先执行本步骤**并确认文件可解析，**之后**方可弹出确认框：文件损坏应在
     * 此步终止，此时本地数据未发生任何变更。
     */
    suspend fun previewBackup(name: String) {
        container.backupRepo.preview(name).fold(
            onSuccess = { _restorePreview.value = it },
            // ⚠️ 带上文件名：恢复页上用户刚点的就是那一行，不带名字定位不到是哪一份。
            // 判据走 `brief()`，不许只取 `message` —— 它可能是 null，界面上就只剩一个
            // 「读不出来：」后面什么都没有的弹窗（犯过一次）。
            onFailure = { _webdavNotice.value = "「$name」读不出来：${it.brief()}" },
        )
    }

    /** 用户在确认框中选择「恢复」。使用 `appScope`，理由同 [startBackup]。 */
    fun confirmRestore() {
        val preview = _restorePreview.value ?: return
        _restorePreview.value = null
        container.appScope.launch {
            val result = container.backupRepo.restore(preview)
            _webdavNotice.value = result.fold(
                onSuccess = { counts ->
                    buildString {
                        append("恢复完成：新增收藏 ${counts.newFavorites} 本")
                        if (counts.existingFavorites > 0) {
                            append("，本地已有的 ${counts.existingFavorites} 本没动")
                        }
                        if (counts.newGroups > 0) append("；新建分组 ${counts.newGroups} 个")
                        if (counts.reusedGroups > 0) append("；合并进 ${counts.reusedGroups} 个同名分组")
                        if (counts.newTags > 0) append("；新增标签 ${counts.newTags} 个")
                        if (counts.newTagGroups > 0) append("；新建标签分组 ${counts.newTagGroups} 个")
                    }
                },
                onFailure = { "恢复失败：${it.brief()}" },
            )
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { SettingsViewModel(container) }
        }
    }
}

/** 设置页展示的当前账号 AI 翻译 / AI 上色额度汇总。 */
data class AiQuotaUiState(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val exchanging: Boolean = false,
    val error: String? = null,
    val mtr: MtrQuotaData? = null,
    val color: McolorQuotaData? = null,
    val mtrMaint: Int = 0,
    val colorMaint: Int = 0,
) {
    /** AI 翻译剩余比例（0..1）；无上限数据时返回 `null`。 */
    fun mtrProgress(): Float? {
        val q = mtr?.quota ?: return null
        val lim = mtr.limit?.takeIf { it > 0 } ?: return null
        return (q.toFloat() / lim).coerceIn(0f, 1f)
    }

    /** AI 上色剩余比例（0..1）；无兑换额度时按每日免费上限计算，有兑换额度时按免费上限+兑换计算。 */
    fun colorProgress(): Float? {
        val c = color ?: return null
        val free = (c.free ?: 0).coerceAtLeast(0)
        val paid = (c.paid ?: 0).coerceAtLeast(0)
        val total = (c.total ?: (free + paid)).coerceAtLeast(0)
        val daily = (c.daily_gift ?: 2).coerceAtLeast(1)
        val cap = (daily + paid).coerceAtLeast(total).coerceAtLeast(1)
        return (total.toFloat() / cap).coerceIn(0f, 1f)
    }

    fun mtrSummaryText(compact: Boolean = false): String = when {
        loading && !loaded -> if (compact) "…" else "读取中…"
        mtr?.quota != null && mtr.limit != null && mtr.limit > 0 ->
            if (compact) "${mtr.quota}/${mtr.limit}" else "${mtr.quota} / ${mtr.limit} 页"
        mtr?.quota != null -> "${mtr.quota} 页"
        else -> "—"
    }

    fun colorSummaryText(compact: Boolean = false): String {
        if (loading && !loaded) return if (compact) "…" else "读取中…"
        val c = color ?: return "—"
        val total = c.total ?: ((c.free ?: 0) + (c.paid ?: 0))
        val paid = c.paid ?: 0
        val daily = c.daily_gift ?: 2
        return if (paid == 0 && daily > 0) {
            if (compact) "$total/$daily" else "$total / $daily 页"
        } else {
            "$total 页"
        }
    }
}

/** 是否已购买有效的 AI 翻译月卡。 */
internal val AiQuotaUiState.hasTranslationPass: Boolean
    get() = (mtr?.vip ?: 0) > 0 ||
        (color?.vip_active ?: 0) > 0 ||
        (color?.vip_days ?: 0) > 0

/** AI 翻译月卡购买状态文案（账号详情页用）。 */
internal fun AiQuotaUiState.translationPassStatusText(): String = when {
    loading && !loaded -> "读取中…"
    !loaded -> "—"
    hasTranslationPass -> "已购买"
    else -> "未购买"
}

/** AI 翻译月卡剩余天数说明；无数据时返回 `null`。 */
internal fun AiQuotaUiState.translationPassSubtitle(): String? {
    if (!hasTranslationPass) return null
    val days = color?.vip_days ?: 0
    return if (days > 0) "剩 $days 天" else null
}

/** 直连加速月包购买状态文案（账号详情页用）。 */
internal fun CnDirectState.packageStatusText(): String = when {
    loading && !loaded -> "读取中…"
    !loaded -> "—"
    hasPkg && !expired -> "已购买"
    expired -> "已过期"
    else -> "未购买"
}

/** 直连加速月包到期说明；未购买或无日期时返回 `null`。 */
internal fun CnDirectState.packageSubtitle(): String? =
    if (hasPkg && !expired && expireDate.isNotBlank()) "至 $expireDate" else null

/** 直连加速流量额度文案，复用全 App 字节格式化口径。 */
internal fun CnDirectState.quotaSummaryText(
    formatSize: (Long) -> String,
    compact: Boolean = false,
): String = when {
    loading && !loaded -> if (compact) "…" else "读取中…"
    !loaded -> "—"
    !serviceOn -> "维护中"
    hasPkg && quotaBytes > 0L ->
        if (compact) "${formatSize(remainBytes)} / ${formatSize(quotaBytes)}"
        else "剩 ${formatSize(remainBytes)} / ${formatSize(quotaBytes)}"
    expired -> "已过期"
    else -> "未开通"
}

/**
 * 登录失败的人话。
 *
 * `401` 是官方接口的「未登入」—— 在登录场景里它的实际含义就是账号密码不对。
 * 服务端给了 `msg` 就直接用（例如「密碼錯誤」），其余走全 App 同一套 [toUiError]。
 */
private fun accountErrorText(e: Throwable): String {
    if (e is ApiException) {
        if (e.code == 401) return "账号或密码不对"
        e.serverMsg?.takeIf { it.isNotBlank() }?.let { return it }
    }
    return e.toUiError().message
}

private fun profileErrorText(e: Throwable): String {
    if (e is IllegalArgumentException) {
        e.message?.takeIf { it.isNotBlank() }?.let { return it }
    }
    if (e is ApiException) {
        if (e.code == 401) return "登录状态已失效，请重新登录"
        e.serverMsg?.takeIf { it.isNotBlank() }?.let { return it }
    }
    return e.toUiError().message
}
