package com.nekotoon.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.nekotoon.app.data.api.dto.HomeSection
import com.nekotoon.app.data.repo.HOME_EXTRA_SECTION_LIMIT
import com.nekotoon.app.data.repo.HomeCategoryPages
import com.nekotoon.app.di.AppContainer
import com.nekotoon.app.ui.common.ContentRefresh
import com.nekotoon.app.ui.common.UiError
import com.nekotoon.app.ui.common.toUiError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeUiState(
    val sections: List<HomeSection> = emptyList(),
    val tabletSections: List<HomeSection> = emptyList(),
    val filledCapacity: Int = 0,
    val loading: Boolean = false,
    /**
     * 用户**下拉**触发的刷新。和 [loading] 分开 —— 下拉指示器只该在用户自己下拉时转圈，
     * 首屏加载转的是页面中央的 LoadingBox。
     */
    val refreshing: Boolean = false,
    val error: UiError? = null,
    val loadedOnce: Boolean = false,
)

class HomeViewModel(container: AppContainer) : ViewModel() {
    private val repo = container.browseRepo

    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    private val tabletCapacity = MutableStateFlow(0)
    private var supplementJob: Job? = null
    private var loadJob: Job? = null

    internal val contentRefresh = ContentRefresh(viewModelScope, container.accountRepo.contentChanges) {
        if (loadJob != null) {
            loadJob?.cancel()
            supplementJob?.cancel()
            _state.value = HomeUiState()
            load()
        }
    }

    /** 首次测量后发起请求，手机容量为零，沿用原始推荐。 */
    fun setTabletCapacity(capacity: Int) {
        tabletCapacity.value = capacity
        if (!_state.value.loadedOnce) load()
    }

    fun load() = request(refreshing = false)

    fun refresh() = request(refreshing = true)

    private fun request(refreshing: Boolean) {
        if (_state.value.loading || _state.value.refreshing) return
        _state.update { it.copy(loading = !refreshing, refreshing = refreshing, error = null) }
        loadJob = viewModelScope.launch {
            val categories = repo.homeCategoryPages(maxOf(tabletCapacity.value, HOME_EXTRA_SECTION_LIMIT))
            val sections = try {
                repo.homeSections(categories).sections
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(loading = false, refreshing = false, loadedOnce = true, error = e.toUiError())
                }
                return@launch
            }

            // 先展示首页数据，单个分类的补充请求不阻塞首屏。
            supplementJob?.cancel()
            _state.value = HomeUiState(
                sections = sections,
                tabletSections = sections.map { section ->
                    section.copy(items = section.items.distinctBy { it.id })
                },
                loadedOnce = true,
            )
            supplementJob = viewModelScope.launch { supplement(categories) }
        }
    }

    private suspend fun supplement(categories: HomeCategoryPages) {
        tabletCapacity.collect { target ->
            if (target <= _state.value.filledCapacity) return@collect
            coroutineScope {
                _state.value.tabletSections.forEachIndexed { index, section ->
                    if (section.items.size >= target) return@forEachIndexed
                    launch {
                        val filled = categories.fill(section, target)
                        ensureActive()
                        if (filled == section) return@launch
                        _state.update { state ->
                            val updated = state.tabletSections.toMutableList()
                            updated[index] = filled
                            state.copy(tabletSections = updated)
                        }
                    }
                }
            }
            _state.update { it.copy(filledCapacity = target) }
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { HomeViewModel(container) }
        }
    }
}
