package com.nekotoon.app.ui.update

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.nekotoon.app.data.repo.ReleaseInfo
import com.nekotoon.app.data.update.ApkInstaller
import com.nekotoon.app.data.update.UpdateDownload
import com.nekotoon.app.data.update.endOfLocalDay
import com.nekotoon.app.data.update.isNewerVersion
import com.nekotoon.app.di.AppContainer
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 更新弹层的形态。没有弹层时一律是 [Idle]。 */
sealed interface UpdateUiState {
    val info: ReleaseInfo? get() = null

    data object Idle : UpdateUiState

    /**
     * 正在查 GitHub。
     *
     * [manual] 区分是谁发起的，**设置页那枚版本药丸只看这一位**：
     *
     * - `true`（用户点了药丸）→ 药丸显示「检查中…」。他主动问的，得看得见进度。
     * - `false`（冷启动自动查）→ **药丸一个字都不变，仍然是版本号**。
     *
     * ⚠️ 自动检查不许在界面上刷存在感。它会因为失败重试 / 网络慢在空中停十几秒，
     * 而用户根本没要求这次检查 —— 让药丸在这期间变成「检查中…」，
     * 看起来就像「我明明点了『跳过此版本』，它怎么还在查」。
     */
    data class Checking(val manual: Boolean) : UpdateUiState

    /** 查到新版。`skipped` 是「这个版本被跳过过」—— 手动查出来的仍要显示，只是标注一下。 */
    data class Prompt(override val info: ReleaseInfo, val skipped: Boolean = false) : UpdateUiState

    /**
     * 下载这条链（进行中，或已下好等安装）。
     *
     * ⚠️ **进度不在这里** —— 它在 `container.updateDownloader.state`，弹层直接从那儿读。
     * 这里只回答两个问题：弹层该不该画（[hidden]）、标题从哪来（[info]）。
     *
     * 进度留在这里的话就有了第二个写者（进度回调），而 `dismiss()` 只是把弹层关掉 ——
     * 下一次回调会把 [Busy] 写回来，表现就是「弹层关不掉」。
     */
    data class Busy(override val info: ReleaseInfo, val hidden: Boolean = false) : UpdateUiState
}

/**
 * 一次性提示（「已是最新版本」这种）。带单调递增的 [id] 当消费判据 ——
 * 连着两次得到同一句文案时，只有 id 变化才能让下游重新发一次，
 * 同 `ShelfViewModel.ShelfTabRequest` 的道理。
 */
data class UpdateMessage(val id: Long, val text: String)

/**
 * 检查更新。
 *
 * ## ⚠️ 全 App 只能有一个实例
 *
 * 挂在 `AppNavHost` 层（同 `SettingsViewModel` 那条约定）。两个消费者：
 * `AppNavHost` 自己渲染弹层 + 冷启动触发检查，`SettingsScreen` 里点版本药丸手动查。
 * 两处都用 `factory(container)`，靠 `LocalViewModelStoreOwner`（Activity，按类名做 key）
 * 拿到同一个 —— 这条断了，症状是「点药丸弹层不出来」。
 *
 * ## 下载本身不在这里
 *
 * 它跑在 `container.updateDownloader`（appScope）上，本类只做两件事：把下载状态映射成
 * 弹层状态，以及把用户动作转成对它的调用。见 [UpdateUiState.Busy]。
 *
 * ## 自动检查只在**进程**内查一次
 *
 * [AtomicBoolean] 护栏（同 `AppContainer.bootstrapDownloads`），不是「24 小时一次」——
 * 一天冷启动几次就查几次，远低于 GitHub 未认证的 60 次/时。真正决定「别烦我」的
 * 是 [snoozeToday] 与 [skipVersion] 那两个持久化字段，它们压的是**弹层**而不是检查。
 */
class UpdateViewModel(private val container: AppContainer) : ViewModel() {

    /** 本机正在跑的版本。弹层那枚「A → B」胶囊的起点，也比对的右边那个基准。 */
    val localVersion: String = container.appVersionName

    private val _state = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    private val _history = MutableStateFlow<List<ReleaseSection>>(emptyList())
    val history = _history.asStateFlow()

    /**
     * 下载链本身。弹层据此画进度条 / 进度百分比 / 「安装」。
     *
     * ⚠️ 直接透出去而不是抄一份进 [_state] —— 抄一份就是把那个坑再挖一遍。
     */
    val download: StateFlow<UpdateDownload?> = container.updateDownloader.state

    private var messageId = 0L
    private val _message = MutableStateFlow<UpdateMessage?>(null)
    val message: StateFlow<UpdateMessage?> = _message.asStateFlow()

    /**
     * 自动检查的开关注值。设置页那个开关只是写它，读它的是这里的 [check]。
     *
     * ⚠️ 关掉只影响**下次冷启动**：本次进程里 [checkedThisProcess] 已经用掉了，
     * 这一条是有意的（不然关掉再打开会在同一次会话里补查一次，看着像开关没生效）。
     */
    val autoCheck: StateFlow<Boolean> = container.settings.autoCheckUpdate
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    fun setAutoCheck(enabled: Boolean) {
        viewModelScope.launch { container.settings.setAutoCheckUpdate(enabled) }
    }

    private val checkedThisProcess = AtomicBoolean(false)

    /** 已经交给过安装器的那次 [UpdateDownload.Ready]（防自动安装被重放）。 */
    private var autoInstalledId = 0L
    private var seenErrorId = 0L
    private var seenSheetRequest = 0L

    init {
        // 提示出现后再补充历史说明，切换到下载状态时复用同一份内容。
        viewModelScope.launch {
            state.map { it.info?.version }.distinctUntilChanged().collectLatest { version ->
                _history.value = emptyList()
                if (version == null) return@collectLatest
                val notes = container.updateRepo.history(localVersion, version)
                _history.value = withContext(Dispatchers.Default) {
                    notes.map { note ->
                        ReleaseSection(note.version, note.publishedAt, releaseNotesBlocks(note.notes, note.version))
                    }
                }
            }
        }

        // 下载链 → 弹层状态。⚠️ **按相位去重**：进度每写一次都会通知，不去重的话
        // 每 64KB 都要重算一遍，而结果只有进度那个字段变了（那个字段这里根本不读）。
        viewModelScope.launch {
            container.updateDownloader.state
                .distinctUntilChanged { a, b ->
                    a?.id == b?.id && (a is UpdateDownload.Ready) == (b is UpdateDownload.Ready)
                }
                .collect { download ->
                    val prev = _state.value
                    _state.value = if (download == null) {
                        // 下载结束（下完/失败/取消）→ 弹层收起。`prev` 不是 Busy 就别动
                        // —— 这条链与「查更新」是两条独立的路径，别互相顶掉。
                        if (prev is UpdateUiState.Busy) UpdateUiState.Idle else prev
                    } else {
                        // `hidden` 从上一态继承：用户关过就一直关着，直到他手动调回来
                        UpdateUiState.Busy(download.info, (prev as? UpdateUiState.Busy)?.hidden == true)
                    }
                }
        }

        // 下载失败 → 一条提示。⚠️ **先把弹层关掉再发**：弹层是独立 window，会盖住提示条。
        viewModelScope.launch {
            container.updateDownloader.error.collect { error ->
                if (error == null || error.id == seenErrorId) return@collect
                seenErrorId = error.id
                _state.value = UpdateUiState.Idle
                emit(error.message)
            }
        }

        // 点通知栏那条进度 → 把弹层调回来
        viewModelScope.launch {
            container.updateSheetRequest.collect { id ->
                if (id > seenSheetRequest) {
                    seenSheetRequest = id
                    reopenSheet()
                }
            }
        }
    }

    /**
     * 查一次。
     *
     * [manual] = true（点版本药丸）**绕过两道抑制**：不查自动开关、不看
     * 「今日不再提醒」、也不看「跳过此版本」—— 用户是主动问的，把答案吞掉就是骗人。
     * [manual] = false（冷启动）受开关与两个抑制字段约束，失败时**完全静默**，
     * 而且**不改变界面**（见 [UpdateUiState.Checking]）。
     */
    fun check(manual: Boolean) {
        // 正在下载：`runCheck` 会无条件写 `Checking` / `Prompt`，把弹层内容顶掉。
        // 用户这时点药丸想要的是「看进度」，不是「再查一次」。
        if (downloading()) {
            if (manual) reopenSheet()
            return
        }
        if (manual) {
            viewModelScope.launch { runCheck(manual = true) }
            return
        }
        // 先占坑再异步读设置：护栏要挡住的是「进程内只查一次」，与设置读得快慢无关
        if (!checkedThisProcess.compareAndSet(false, true)) return
        viewModelScope.launch {
            if (!container.settings.autoCheckUpdate.first()) return@launch
            // 「今日不再提醒」期间连查都不查 —— 那是「别烦我」最直白的读法，
            // 而且省下一次请求。⚠️ 手动查不受影响（走上面那条路，压根不过这里）。
            if (container.settings.updateSnoozeUntil.first() > System.currentTimeMillis()) return@launch
            runCheck(manual = false)
        }
    }

    /** 把已经收起来的弹层重新露出来（弹层状态由下载链推出来，这里只翻 `hidden`）。 */
    fun reopenSheet() {
        val current = container.updateDownloader.state.value ?: return
        _state.value = UpdateUiState.Busy(current.info, hidden = false)
    }

    private suspend fun runCheck(manual: Boolean) {
        _state.value = UpdateUiState.Checking(manual)
        val info = try {
            container.updateRepo.latest()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.value = UpdateUiState.Idle
            // 自动检查失败一律静默：网络抖动不该在冷启动时弹一条红字
            if (manual) emit(e.message ?: "检查更新失败")
            return
        }

        if (!isNewerVersion(localVersion, info.version)) {
            _state.value = UpdateUiState.Idle
            if (manual) emit("已是最新版本")
            return
        }

        val now = System.currentTimeMillis()
        val skipped = container.settings.updateSkippedVersion.first() == info.version
        val snoozed = container.settings.updateSnoozeUntil.first() > now
        _state.value = if (manual || (!skipped && !snoozed)) {
            UpdateUiState.Prompt(info, skipped)
        } else {
            UpdateUiState.Idle
        }
    }

    /** 「跳过此版本」：这个版本不再**自动**弹。手动查照样显示。 */
    fun skipVersion() {
        val info = (_state.value as? UpdateUiState.Prompt)?.info
        _state.value = UpdateUiState.Idle
        if (info == null) return
        viewModelScope.launch { container.settings.setUpdateSkippedVersion(info.version) }
    }

    /** 「今日不再提醒」：压到本地当天结束。检查照跑，只是不弹。 */
    fun snoozeToday() {
        _state.value = UpdateUiState.Idle
        viewModelScope.launch {
            val zone = ZoneId.systemDefault()
            container.settings.setUpdateSnoozeUntil(endOfLocalDay(System.currentTimeMillis(), zone))
        }
    }

    /**
     * 点掉了遮罩 / 返回键关掉弹层。
     *
     * ⚠️ **下载中关掉 = 收进后台，不是取消**：标成 `hidden` 而不是 `Idle`，下载照跑，
     * 进度交给通知栏。写成 `Idle` 的话它会被下一次进度回调重新弹回来
     * （`Prompt` / `Checking` 那两个态才真的该归零）。
     */
    fun dismiss() {
        val current = _state.value
        _state.value =
            if (current is UpdateUiState.Busy) current.copy(hidden = true) else UpdateUiState.Idle
    }

    /** 「更新」：已经下好就直接装，否则交给 [AppContainer.updateDownloader] 去下。 */
    fun downloadAndInstall() {
        val ready = container.updateDownloader.state.value as? UpdateDownload.Ready
        if (ready != null) {
            installReady(auto = false)
            return
        }
        val info = _state.value.info ?: return
        // 状态本来由下载链推出来，这里只是补上「点下按钮 → 下载真的开始」之间那一小段空档，
        // 不补的话弹层会闪一下动作区。⚠️ 只有真的起下载了才摆 —— `start` 可能因为没有
        // APK 地址直接返回，那时摆成 Busy 就是一条永远停在「正在下载…」的假象。
        if (container.updateDownloader.start(info)) {
            _state.value = UpdateUiState.Busy(info)
        }
    }

    /**
     * 拉起系统安装器。
     *
     * ⚠️ **只有前台能调** —— 后台 `startActivity` 会被系统静默挡掉，所以下载完成时
     * 不在这里自动拉（见 `UpdateDownloader`），而是落 `Ready` + 发一条「点此安装」的通知。
     *
     * @param auto 由「下载完 + 弹层可见且在前台」自动触发的那条路。它会被重组重放
     *   （旋转屏幕、弹层收起再打开），所以用 `Ready.id` 挡重复；用户手点的不受这道挡。
     */
    fun installReady(auto: Boolean) {
        val ready = container.updateDownloader.state.value as? UpdateDownload.Ready ?: return
        if (auto) {
            if (autoInstalledId == ready.id) return
            autoInstalledId = ready.id
        }

        val context = container.appContext
        if (!ApkInstaller.canInstall(context)) {
            // 文件留着 —— 用户开完权限回来，弹层里那枚「安装」就是直接装，不用重下
            emit("请先允许本应用安装未知来源的应用")
            ApkInstaller.openInstallPermissionSettings(context)
            return
        }

        // 先收状态（弹层跟着收起来、通知撤掉），再拉安装器
        container.updateDownloader.clearReady()
        runCatching { ApkInstaller.install(context, ready.file) }
            .onFailure { emit("打不开系统安装器") }
    }

    /** 「取消下载」。**不产生任何提示** —— 取消是用户要的结果，不是失败。 */
    fun cancelDownload() {
        container.updateDownloader.cancel()
    }

    fun consumeMessage() {
        _message.value = null
    }

    private fun downloading(): Boolean = container.updateDownloader.state.value != null

    private fun emit(text: String) {
        _message.value = UpdateMessage(++messageId, text)
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { UpdateViewModel(container) }
        }
    }
}
