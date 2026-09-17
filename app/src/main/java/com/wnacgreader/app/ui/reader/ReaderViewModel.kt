package com.wnacgreader.app.ui.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.wnacgreader.app.data.prefs.ReaderMode
import com.wnacgreader.app.data.prefs.SettingsStore
import com.wnacgreader.app.data.repo.ReaderPage
import com.wnacgreader.app.data.repo.ReaderRepo
import com.wnacgreader.app.ui.common.friendlyMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

data class ReaderUiState(
    val pages: List<ReaderPage> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
    val mode: ReaderMode = ReaderMode.VERTICAL,
    /** 高速模式：用 `lq` 低画质图代替原图 */
    val highSpeed: Boolean = false,
)

class ReaderViewModel(
    private val repo: ReaderRepo,
    private val settings: SettingsStore,
    private val aid: Long,
) : ViewModel() {

    private val _state = MutableStateFlow(ReaderUiState())
    val state: StateFlow<ReaderUiState> = _state.asStateFlow()

    /**
     * 当前页索引。**两种阅读模式共用同一个值** —— 切换模式时位置才能保持。
     * 这个值不放在 [ReaderUiState] 里，因为翻页时不该触发整个列表重组。
     */
    private val _pageIndex = MutableStateFlow(0)
    val pageIndex: StateFlow<Int> = _pageIndex.asStateFlow()

    init {
        viewModelScope.launch {
            _state.value = _state.value.copy(
                mode = settings.readerMode.first(),
                highSpeed = settings.highSpeed.first(),
            )
        }
        load()
    }

    /**
     * ⚠️ **每次进阅读器都要重拉**。
     *
     * `verify` 是纯时效签名（时间戳 = 当天 UTC 零点，按天轮换），URL 不可长期缓存；
     * 图片文件本身可以缓存。
     */
    fun load() {
        _state.value = _state.value.copy(loading = true, error = null)
        viewModelScope.launch {
            runCatching { repo.pages(aid) }
                .onSuccess { _state.value = _state.value.copy(pages = it, loading = false) }
                .onFailure { _state.value = _state.value.copy(loading = false, error = it.friendlyMessage()) }
        }
    }

    fun setMode(mode: ReaderMode) {
        _state.value = _state.value.copy(mode = mode)
        viewModelScope.launch { settings.setReaderMode(mode) }
    }

    fun toggleMode() {
        setMode(
            if (_state.value.mode == ReaderMode.VERTICAL) ReaderMode.HORIZONTAL else ReaderMode.VERTICAL,
        )
    }

    fun setHighSpeed(enabled: Boolean) {
        _state.value = _state.value.copy(highSpeed = enabled)
        viewModelScope.launch { settings.setHighSpeed(enabled) }
    }

    fun onPageChanged(index: Int) {
        if (index in _state.value.pages.indices) _pageIndex.value = index
    }

    fun goTo(index: Int) = onPageChanged(index)

    companion object {
        fun factory(repo: ReaderRepo, settings: SettingsStore, aid: Long): ViewModelProvider.Factory =
            viewModelFactory { initializer { ReaderViewModel(repo, settings, aid) } }
    }
}
