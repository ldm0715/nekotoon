package com.wnacgreader.app.ui.ranking

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.wnacgreader.app.data.api.dto.RankingType
import com.wnacgreader.app.data.prefs.AlbumViewMode
import com.wnacgreader.app.di.AppContainer
import com.wnacgreader.app.ui.common.AlbumsPager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class RankingViewModel(private val container: AppContainer) : ViewModel() {

    private val repo = container.browseRepo

    private val _type = MutableStateFlow(RankingType.WEEK)
    val type: StateFlow<RankingType> = _type.asStateFlow()

    val pager = AlbumsPager(viewModelScope) { page -> repo.ranking(_type.value, page) }

    /**
     * `Eagerly` 是有意的取舍 —— 代价与「为什么不改 `WhileSubscribed`」
     * 见 `BrowseViewModel.viewMode` 上那段说明。
     */
    val viewMode: StateFlow<AlbumViewMode> = container.settings.rankingViewMode
        .stateIn(viewModelScope, SharingStarted.Eagerly, AlbumViewMode.GRID)

    init {
        pager.refresh()
    }

    /**
     * ⚠️ `type` 传错值服务端会**静默回退**到默认榜而不是报错，
     * 所以这里只允许枚举里的值，杜绝传错。
     */
    fun selectType(value: RankingType) {
        if (_type.value == value) return
        _type.value = value
        pager.refresh()
    }

    /**
     * ⚠️ **不调 `pager.refresh()`** —— 和紧邻的 [selectType] 不一样。
     * 视图模式是纯展示态，数据一条都没变，刷一次就是白打一个请求。
     */
    fun setViewMode(mode: AlbumViewMode) {
        viewModelScope.launch { container.settings.setRankingViewMode(mode) }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { RankingViewModel(container) }
        }
    }
}
