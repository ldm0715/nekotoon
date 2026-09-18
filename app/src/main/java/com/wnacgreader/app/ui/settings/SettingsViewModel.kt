package com.wnacgreader.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.wnacgreader.app.data.net.DohDns
import com.wnacgreader.app.data.net.LinesUiState
import com.wnacgreader.app.data.prefs.ThemeMode
import com.wnacgreader.app.data.prefs.WorkMode
import com.wnacgreader.app.di.AppContainer
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val container: AppContainer) : ViewModel() {

    val lines: StateFlow<LinesUiState> = container.lineManager.state

    /** 配色模式，默认跟随系统。 */
    val themeMode: StateFlow<ThemeMode> = container.settings.themeMode
        .stateIn(viewModelScope, SharingStarted.Eagerly, ThemeMode.SYSTEM)

    /** 工作场合模式。默认 MOSAIC（安全那一侧）。 */
    val workMode: StateFlow<WorkMode> = container.settings.workMode
        .stateIn(viewModelScope, SharingStarted.Eagerly, WorkMode.MOSAIC)

    /** 在「最近任务」里隐藏内容。默认 `true`（安全那一侧），仅 Android 13+ 生效。 */
    val hideRecents: StateFlow<Boolean> = container.settings.hideRecents
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    /** DoH 端点。系统 DNS 优先，全部失败才用它们。 */
    val dohEndpoints: StateFlow<List<String>> = container.settings.dohEndpoints
        .stateIn(viewModelScope, SharingStarted.Eagerly, DohDns.DEFAULT_ENDPOINTS)

    init {
        // 只恢复持久化状态，**不探测**。
        //
        // ⚠️ 这里以前是无条件 `refresh()`，那是**探测全部线路**的请求（一次 8~10 个），
        // 每次进设置页都打一遍。而且出口 IP 被限速时会变成
        // 「重试 → 更被限速 → 再重试」的自锁，等多久都出不来。
        //
        // 现在全 App **没有任何自动探测点**：冷启动用持久化的那条线路，
        // 想测速就点顶栏的 ↻（测完自动切到最快的那条）。
        viewModelScope.launch {
            container.lineManager.bootstrapIfNeeded()
        }
    }

    fun refreshLines() {
        viewModelScope.launch { container.lineManager.refresh() }
    }

    fun probeOne(base: String) {
        viewModelScope.launch { container.lineManager.probeOne(base) }
    }

    /** 手动固定。固定之后 `refresh()` 不会再抢走它，只有探测不可达才会解除。 */
    fun selectLine(base: String) {
        viewModelScope.launch { container.lineManager.select(base) }
    }

    fun resetLines() {
        viewModelScope.launch { container.lineManager.reset() }
    }

    fun probeImgDomains() {
        viewModelScope.launch { container.lineManager.probeImgDomains() }
    }

    fun selectImgDomain(domain: String) {
        viewModelScope.launch { container.lineManager.selectImgDomain(domain) }
    }

    fun resetImgDomain() {
        viewModelScope.launch { container.lineManager.resetImgDomain() }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { container.settings.setThemeMode(mode) }
    }

    fun setWorkMode(mode: WorkMode) {
        viewModelScope.launch { container.settings.setWorkMode(mode) }
    }

    /**
     * 改「最近任务隐藏内容」。
     *
     * ⚠️ 这里**不用**像 [setDohEndpoints] 那样显式回灌 —— 那个是因为 `AppContainer.init`
     * 只读一次 DataStore。这个设置在 `MainActivity` 里是**订阅**的
     * （`collectAsStateWithLifecycle`），写完下一帧自己就生效了。
     */
    fun setHideRecents(enabled: Boolean) {
        viewModelScope.launch { container.settings.setHideRecents(enabled) }
    }

    /**
     * 改 DoH 端点。
     *
     * ⚠️ `AppContainer.init` 只在启动时读一次 DataStore，所以写完必须**显式灌回**
     * `DohDns` 实例；否则要重启应用才生效。
     */
    fun setDohEndpoints(list: List<String>) {
        val cleaned = list.map(String::trim).filter(String::isNotBlank)
        if (cleaned.isEmpty()) return
        viewModelScope.launch {
            container.settings.setDohEndpoints(cleaned)
            container.dohDns.updateEndpoints(cleaned)
            // 换了端点就该立刻按新端点重新解析，而不是再等缓存过 TTL
            container.dohDns.clearCache()
        }
    }

    fun resetDohEndpoints() = setDohEndpoints(DohDns.DEFAULT_ENDPOINTS)

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { SettingsViewModel(container) }
        }
    }
}
