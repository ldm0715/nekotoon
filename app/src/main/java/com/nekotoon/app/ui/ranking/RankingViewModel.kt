package com.nekotoon.app.ui.ranking

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.data.db.DownloadVersion
import com.nekotoon.app.data.api.dto.RankingType
import com.nekotoon.app.data.prefs.AlbumViewMode
import com.nekotoon.app.di.AppContainer
import com.nekotoon.app.ui.common.AlbumsPager
import com.nekotoon.app.ui.common.ContentRefresh
import com.nekotoon.app.ui.common.FeedAlbumsSource
import com.nekotoon.app.ui.common.addAlbumToQueue
import com.nekotoon.app.ui.common.addAlbumFavorite
import com.nekotoon.app.ui.common.removeAlbumFavorite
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

    val pager = AlbumsPager(viewModelScope, FeedAlbumsSource { page, cursor ->
        repo.ranking(_type.value, page, cursor)
    })

    internal val contentRefresh = ContentRefresh(viewModelScope, container.accountRepo.contentChanges) {
        pager.refresh()
    }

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

    // ---- 列表行的那两个动作 ----------------------------------------------------
    //
    // 实现抽在 `ui/common/AlbumUserActions.kt` —— 四个 ViewModel 共用同一份。

    /** 加入下载队列。对已下载 / 正在跑的条目是 no-op（DAO 的条件 UPDATE 保证）。 */
    fun addToQueue(album: AlbumBrief, version: DownloadVersion) = addAlbumToQueue(container, album, version)

    /** 加入收藏。 */
    fun addFavorite(album: AlbumBrief, notify: (String) -> Unit) =
        addAlbumFavorite(container, viewModelScope, album, notify)

    /** 取消收藏。同事务清掉分组归属，见 `removeAlbumFavorite` 的说明。 */
    fun removeFavorite(album: AlbumBrief, notify: (String) -> Unit) =
        removeAlbumFavorite(container, viewModelScope, album, notify)

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { RankingViewModel(container) }
        }
    }
}
