package com.nekotoon.app.ui.update

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.nekotoon.app.data.repo.ReleaseInfo
import com.nekotoon.app.data.update.ApkCheck
import com.nekotoon.app.data.update.ApkInstaller
import com.nekotoon.app.data.update.endOfLocalDay
import com.nekotoon.app.data.update.isNewerVersion
import com.nekotoon.app.di.AppContainer
import java.io.File
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 更新弹层的形态。没有弹层时一律是 [Idle]。 */
sealed interface UpdateUiState {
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
    data class Prompt(val info: ReleaseInfo, val skipped: Boolean = false) : UpdateUiState

    /**
     * 下载中。[progress] 为负表示服务器没给长度（不确定态），否则是 `0f..1f`。
     *
     * ⚠️ 这里**必须带着 [info]** —— 弹层的标题和动作都从它来，不带的话一开始下载
     * 整个弹层就会塌掉。
     */
    data class Downloading(val info: ReleaseInfo, val progress: Float) : UpdateUiState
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

    /**
     * 下载完并验签通过、等着装的那份。
     *
     * ⚠️ **必须留着**，不能装完就扔：没授「安装未知应用」时用户会被支去系统设置，
     * 回来再点「更新」时不该让他重下一遍 20MB。
     */
    private var pendingApk: File? = null

    private val checkedThisProcess = AtomicBoolean(false)

    /**
     * 查一次。
     *
     * [manual] = true（点版本药丸）**绕过两道抑制**：不查自动开关、不看
     * 「今日不再提醒」、也不看「跳过此版本」—— 用户是主动问的，把答案吞掉就是骗人。
     * [manual] = false（冷启动）受开关与两个抑制字段约束，失败时**完全静默**，
     * 而且**不改变界面**（见 [UpdateUiState.Checking]）。
     */
    fun check(manual: Boolean) {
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

    /** 点掉了遮罩 / 返回键关掉弹层 —— 什么都不记，下次自动检查还会提示。 */
    fun dismiss() {
        _state.value = UpdateUiState.Idle
    }

    /**
     * 下载并装。
     *
     * 已经有一份验过签的 [pendingApk] 时**直接装**，不再下一遍 —— 那是
     * 「刚被支去开安装权限、现在回来了」这条路径。
     */
    fun downloadAndInstall() {
        val info = (_state.value as? UpdateUiState.Prompt)?.info ?: return
        val context = container.appContext

        val ready = pendingApk
        if (ready != null && ready.isFile) {
            launchInstall(ready)
            return
        }

        val url = info.apkUrl ?: return
        viewModelScope.launch {
            _state.value = UpdateUiState.Downloading(info, -1f)
            val target = ApkInstaller.stagingFile(context, info.apkName ?: "nekotoon.apk")
            try {
                container.updateRepo.download(url, target) { progress ->
                    _state.value = UpdateUiState.Downloading(info, progress)
                }
            } catch (e: CancellationException) {
                target.delete()
                throw e
            } catch (e: Exception) {
                target.delete()
                _state.value = UpdateUiState.Idle
                emit(e.message ?: "下载失败")
                return@launch
            }

            // ⚠️ 验签必须在 install 之前，且失败就删文件 —— 这是这条 OTA 路径唯一的安全边界。
            // 失败文案按**原因**分档（见 `ApkInstaller.failureMessage`），
            // 尤其「本机是调试包」那一档要直说，否则用户只会反复重试。
            val check = ApkInstaller.verify(context, target)
            if (check != ApkCheck.OK) {
                target.delete()
                _state.value = UpdateUiState.Idle
                emit(ApkInstaller.failureMessage(context, check) ?: "安装包校验不通过，已丢弃")
                return@launch
            }

            pendingApk = target
            launchInstall(target)
        }
    }

    private fun launchInstall(file: File) {
        val context = container.appContext
        _state.value = UpdateUiState.Idle
        if (ApkInstaller.canInstall(context)) {
            pendingApk = null
            runCatching { ApkInstaller.install(context, file) }
                .onFailure { emit("打不开系统安装器") }
        } else {
            // 文件留着，用户开完权限回来再点「更新」就是直接装
            emit("请先允许本应用安装未知来源的应用")
            ApkInstaller.openInstallPermissionSettings(context)
        }
    }

    fun consumeMessage() {
        _message.value = null
    }

    private fun emit(text: String) {
        _message.value = UpdateMessage(++messageId, text)
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { UpdateViewModel(container) }
        }
    }
}
