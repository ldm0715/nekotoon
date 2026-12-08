package com.nekotoon.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.nekotoon.app.data.api.dto.HomeSection
import com.nekotoon.app.data.repo.BrowseRepo
import com.nekotoon.app.ui.common.UiError
import com.nekotoon.app.ui.common.toUiError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeUiState(
    val sections: List<HomeSection> = emptyList(),
    val loading: Boolean = false,
    /**
     * 用户**下拉**触发的刷新。和 [loading] 分开 —— 下拉指示器只该在用户自己下拉时转圈，
     * 首屏加载转的是页面中央的 LoadingBox。
     */
    val refreshing: Boolean = false,
    val error: UiError? = null,
    val loadedOnce: Boolean = false,
)

class HomeViewModel(private val repo: BrowseRepo) : ViewModel() {

    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        if (_state.value.loading) return
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            runCatching { repo.homeSections() }
                .onSuccess { data ->
                    _state.value = HomeUiState(sections = data.sections, loadedOnce = true)
                }
                .onFailure { e ->
                    _state.update { it.copy(
                        loading = false,
                        loadedOnce = true,
                        error = e.toUiError(),
                    ) }
                }
        }
    }

    /** 用户下拉刷新。**不清空现有内容** —— 清空会让人看到整页闪一下变空白。 */
    fun refresh() {
        if (_state.value.refreshing) return
        _state.update { it.copy(refreshing = true, error = null) }
        viewModelScope.launch {
            runCatching { repo.homeSections() }
                .onSuccess { data ->
                    _state.value = HomeUiState(sections = data.sections, loadedOnce = true)
                }
                .onFailure { e ->
                    _state.update { it.copy(refreshing = false, error = e.toUiError()) }
                }
        }
    }

    companion object {
        fun factory(repo: BrowseRepo): ViewModelProvider.Factory = viewModelFactory {
            initializer { HomeViewModel(repo) }
        }
    }
}
