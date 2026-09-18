package com.wnacgreader.app.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.wnacgreader.app.data.prefs.AlbumViewMode
import com.wnacgreader.app.di.AppContainer
import com.wnacgreader.app.ui.common.AlbumsPager
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SearchViewModel(private val container: AppContainer) : ViewModel() {

    private val repo = container.browseRepo

    private val _keyword = MutableStateFlow("")
    val keyword: StateFlow<String> = _keyword.asStateFlow()

    private val _suggestions = MutableStateFlow<List<String>>(emptyList())
    val suggestions: StateFlow<List<String>> = _suggestions.asStateFlow()

    /** 已提交搜索的关键词 —— 列表是按它查的，不是输入框里的实时值。 */
    private val _submitted = MutableStateFlow("")
    val submitted: StateFlow<String> = _submitted.asStateFlow()

    val pager = AlbumsPager(viewModelScope) { page -> repo.search(_submitted.value, page) }

    /**
     * `Eagerly` 是有意的取舍 —— 代价与「为什么不改 `WhileSubscribed`」
     * 见 `BrowseViewModel.viewMode` 上那段说明。
     */
    val viewMode: StateFlow<AlbumViewMode> = container.settings.searchViewMode
        .stateIn(viewModelScope, SharingStarted.Eagerly, AlbumViewMode.GRID)

    /**
     * ⚠️ **不调 `pager.refresh()`** —— 和 [search] 不一样。
     * 视图模式是纯展示态，换一下就把刚搜出来的结果重新打一遍是白费请求。
     */
    fun setViewMode(mode: AlbumViewMode) {
        viewModelScope.launch { container.settings.setSearchViewMode(mode) }
    }

    private var suggestJob: Job? = null

    /**
     * ⚠️ 搜索参数名是 **`kw`**，不是 `q`。用错会拿到 openresty 的 HTTP 404，
     * 而响应体里那个 `"q":""` 是误导字段。
     */
    fun onKeywordChange(value: String) {
        _keyword.value = value
        suggestJob?.cancel()
        if (value.isBlank()) {
            _suggestions.value = emptyList()
            return
        }
        // 防抖：打字过程中不要每个字符都打一次接口
        suggestJob = viewModelScope.launch {
            delay(SUGGEST_DEBOUNCE_MILLIS)
            runCatching { repo.suggest(value) }
                .onSuccess { _suggestions.value = it.list }
                .onFailure { _suggestions.value = emptyList() }
        }
    }

    fun search(keyword: String = _keyword.value) {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) return
        _keyword.value = trimmed
        _submitted.value = trimmed
        _suggestions.value = emptyList()
        pager.refresh()
    }

    /** 点了联想词。 */
    fun applySuggestion(word: String) = search(word)

    companion object {
        private const val SUGGEST_DEBOUNCE_MILLIS = 300L

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { SearchViewModel(container) }
        }
    }
}
