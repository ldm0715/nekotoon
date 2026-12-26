package com.nekotoon.app.ui.uploader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.data.db.DownloadVersion
import com.nekotoon.app.data.api.dto.UserBrief
import com.nekotoon.app.data.prefs.AlbumViewMode
import com.nekotoon.app.di.AppContainer
import com.nekotoon.app.ui.common.AlbumsPageState
import com.nekotoon.app.ui.common.AlbumsPager
import com.nekotoon.app.ui.common.CursorAlbumsSource
import com.nekotoon.app.ui.common.addAlbumFavorite
import com.nekotoon.app.ui.common.addAlbumToQueue
import com.nekotoon.app.ui.common.removeAlbumFavorite
import com.nekotoon.app.ui.search.SearchFilter
import com.nekotoon.app.ui.search.SearchFacets
import com.nekotoon.app.ui.search.matchesFilter
import com.nekotoon.app.ui.search.searchFacets
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 投稿者页。数据源是 `act=user_albums` —— **cursor 分页**，不是页码，
 * 所以用 [CursorAlbumsSource] 而不是普通的 loader。
 *
 * `uid` 是投稿者（常是汉化组 / 搬运号），不是原作者；本站没有原作者维度。
 */
class UploaderViewModel(
    private val container: AppContainer,
    uid: Long,
) : ViewModel() {

    private val repo = container.browseRepo

    /**
     * 投稿者信息只随**第一页**回来（后续页不带 `user`），所以单独存一份，
     * 而不是塞进 `AlbumsPageState` —— 那个类型是页码分页与 cursor 分页共用的。
     */
    private val _user = MutableStateFlow<UserBrief?>(null)
    val user: StateFlow<UserBrief?> = _user.asStateFlow()

    val pager = AlbumsPager(
        viewModelScope,
        CursorAlbumsSource { cursor ->
            repo.userAlbums(uid, cursor).also { data ->
                data.user?.let { _user.value = it }
            }
        },
    )

    /**
     * 类型 / 语言两维筛选。**服务端没有筛选参数**，这里筛的是已加载的那批作品，
     * 与搜索页共用同一套 `SearchFacet` 逻辑（都从 `category` 里拆）。
     */
    private val _filter = MutableStateFlow(SearchFilter())
    val filter: StateFlow<SearchFilter> = _filter.asStateFlow()

    /** **过滤后**的分页态，直接喂列表。`pager` 手里始终是服务端原样返回的那一整摞。 */
    val page: StateFlow<AlbumsPageState> = combine(pager.state, _filter) { state, filter ->
        state.copy(albums = state.albums.filter { matchesFilter(it, filter) })
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AlbumsPageState())

    /** 两维各自的选项与条数，统计口径是另一维的当前取值。 */
    val facets: StateFlow<SearchFacets> = combine(pager.state, _filter) { state, filter ->
        searchFacets(state.albums, filter)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, SearchFacets())

    /** 与分类 / 排行 / 搜索同一套取舍：`Eagerly` 避免切页回来时先闪一下 `GRID`。 */
    val viewMode: StateFlow<AlbumViewMode> = container.settings.uploaderViewMode
        .stateIn(viewModelScope, SharingStarted.Eagerly, AlbumViewMode.GRID)

    /** 首页返回的条数 = 「一页的量」。续拉的目标拿它当尺子，不写死数字。 */
    private var pageSize = 0

    init {
        pager.refresh()

        // 筛选生效时补上「滚到底自动加载更多」漏掉的那一段，理由与 `SearchViewModel`
        // 里那段相同：边沿触发的加载信号在「筛出的条数填不满一屏」时不会再发。
        viewModelScope.launch {
            combine(pager.state, _filter) { state, filter -> state to filter }
                .collect { (state, filter) ->
                    if (state.page == 1) pageSize = state.albums.size
                    val enough = state.albums.count { matchesFilter(it, filter) } >= pageSize
                    if (filter.active && state.loadedOnce && !enough && state.hasMore &&
                        !state.loading && !state.refreshing && !state.manualContinue && state.error == null
                    ) {
                        pager.loadMore()
                    }
                }
        }
    }

    /** 选一个类型（`null` = 全部）。纯本地重新投影，不重新请求。 */
    fun selectType(value: String?) {
        if (_filter.value.type == value) return
        _filter.update { it.copy(type = value) }
    }

    /** 选一个语言（`null` = 全部）。同上。 */
    fun selectVariant(value: String?) {
        if (_filter.value.variant == value) return
        _filter.update { it.copy(variant = value) }
    }

    fun setViewMode(mode: AlbumViewMode) {
        viewModelScope.launch { container.settings.setUploaderViewMode(mode) }
    }

    fun addToQueue(album: AlbumBrief, version: DownloadVersion) = addAlbumToQueue(container, album, version)

    fun addFavorite(album: AlbumBrief, notify: (String) -> Unit) =
        addAlbumFavorite(container, viewModelScope, album, notify)

    fun removeFavorite(album: AlbumBrief, notify: (String) -> Unit) =
        removeAlbumFavorite(container, viewModelScope, album, notify)

    companion object {
        fun factory(container: AppContainer, uid: Long): ViewModelProvider.Factory = viewModelFactory {
            initializer { UploaderViewModel(container, uid) }
        }
    }
}
