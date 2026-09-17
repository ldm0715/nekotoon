package com.wnacgreader.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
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

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { container.settings.setThemeMode(mode) }
    }

    fun setWorkMode(mode: WorkMode) {
        viewModelScope.launch { container.settings.setWorkMode(mode) }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { SettingsViewModel(container) }
        }
    }
}
