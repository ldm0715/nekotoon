package com.wnacgreader.app.ui.common

import com.wnacgreader.app.data.api.dto.AlbumBrief
import com.wnacgreader.app.data.api.dto.AlbumListData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AlbumsPageState(
    val albums: List<AlbumBrief> = emptyList(),
    /** 已加载到的页码，0 表示还没加载 */
    val page: Int = 0,
    val hasMore: Boolean = true,
    val loading: Boolean = false,
    /**
     * 用户**下拉**触发的刷新。
     *
     * 和 [loading] 分开是必须的：下拉指示器只该在用户自己下拉时转圈。
     * 首次进页面 / 换条件也会走加载，那时候转圈的是页面中央的 LoadingBox，
     * 下拉指示器不该跟着转 —— 否则一进页面就顶着一个转圈的下拉头，很怪。
     */
    val refreshing: Boolean = false,
    val error: String? = null,
    /** 首次加载是否已经完成（成功或失败），用于区分「加载中」和「空」 */
    val loadedOnce: Boolean = false,
)

/**
 * 相册列表分页。首页 / 分类 / 搜索 / 排行榜共用，区别只在 [loader]。
 *
 * 故意**不是 ViewModel** —— 它被各个页面的 ViewModel 持有并复用其 `viewModelScope`。
 * [loader] 内部直接读当前条件（分类 id / 关键词），所以换条件后下一次加载自然是新条件。
 */
class AlbumsPager(
    private val scope: CoroutineScope,
    private val loader: suspend (page: Int) -> AlbumListData,
) {

    private val _state = MutableStateFlow(AlbumsPageState())
    val state: StateFlow<AlbumsPageState> = _state.asStateFlow()

    private fun load(page: Int) {
        if (_state.value.loading) return
        _state.update { it.copy(loading = true, error = null) }
        scope.launch {
            runCatching { loader(page) }
                .onSuccess { data ->
                    _state.update { prev ->
                        prev.copy(
                            albums = if (page == 1) data.list else prev.albums + data.list,
                            page = page,
                            hasMore = computeHasMore(data, page),
                            loading = false,
                            loadedOnce = true,
                        )
                    }
                }
                .onFailure { e ->
                    _state.update {
                        it.copy(loading = false, loadedOnce = true, error = e.friendlyMessage())
                    }
                }
        }
    }

    /**
     * 不同 action 给的「还有没有下一页」线索不一样：
     * - `albums` 给 `pages`（总页数）
     * - `search` 给 `count`（总条数），没有 `pages`
     * - `ranking` 两者都不给，只能看这页是不是非空
     */
    private fun computeHasMore(data: AlbumListData, page: Int): Boolean = when {
        data.pages != null -> page < data.pages
        data.count != null -> data.list.isNotEmpty() && data.list.size * page < data.count
        else -> data.list.isNotEmpty()
    }

    /** 换条件 / 首屏加载。会清空现有列表重来。 */
    fun refresh() {
        if (_state.value.loading) return
        _state.update { AlbumsPageState() }
        load(1)
    }

    /**
     * 用户下拉刷新。
     *
     * 和 [refresh] 的差别是**不清空现有列表** —— 下拉的语义是「就地更新」，
     * 清空会让人看到内容闪一下变空白。刷新成功后整页替换成第 1 页的结果
     * （下拉本来就意味着「从头看」）。
     */
    fun pullRefresh() {
        val s = _state.value
        if (s.loading || s.refreshing) return
        _state.update { it.copy(refreshing = true, error = null) }
        scope.launch {
            runCatching { loader(1) }
                .onSuccess { data ->
                    // 整个换掉：refreshing 顺便归位，页码回到 1
                    _state.value = AlbumsPageState(
                        albums = data.list,
                        page = 1,
                        hasMore = computeHasMore(data, 1),
                        loadedOnce = true,
                    )
                }
                .onFailure { e ->
                    _state.update { it.copy(refreshing = false, error = e.friendlyMessage()) }
                }
        }
    }

    fun loadMore() {
        val s = _state.value
        if (s.loading || !s.hasMore || !s.loadedOnce) return
        load(s.page + 1)
    }

    fun retry() {
        val s = _state.value
        if (s.albums.isEmpty()) refresh() else load(s.page + 1)
    }
}
