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

    /** DoH 端点。系统 DNS 优先，全部失败才用它们。 */
    val dohEndpoints: StateFlow<List<String>> = container.settings.dohEndpoints
        .stateIn(viewModelScope, SharingStarted.Eagerly, DohDns.DEFAULT_ENDPOINTS)

    init {
        // 先用持久化的线路立刻可用，再在后台重新探测
        viewModelScope.launch {
            container.lineManager.bootstrapIfNeeded()
            container.lineManager.refresh()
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
