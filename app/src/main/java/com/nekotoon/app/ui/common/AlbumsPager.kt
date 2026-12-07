package com.nekotoon.app.ui.common

import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.data.api.dto.AlbumListData
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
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
    val error: UiError? = null,
    /** 首次加载是否已经完成（成功或失败），用于区分「加载中」和「空」 */
    val loadedOnce: Boolean = false,
    /**
     * 入场批次。**整批换新**（[AlbumsPager.refresh] / [AlbumsPager.pullRefresh]）时自增，
     * 列表据此播一次错峰浮入；[AlbumsPager.loadMore] 不动它。
     *
     * ⚠️ 判据取「换条件」而不是「列表里的 id 变了」：后者区分不出「用户换了条件」
     * 和「页面被重新组合」（从详情页返回）—— 两者在列表看来都是一批全新的 id，
     * 但后者重播一次铺开是明显的打扰。
     */
    val entryBatch: Int = 0,
)

/**
 * 一页数据从哪来。页码分页（`albums` / `search` / `ranking`）与 cursor 分页
 * （`user_albums`）只在「下一页怎么取」和「还有没有」两处不同 ——
 * 状态机、去重、换条件作废旧请求这些仍然是同一份，由 [AlbumsPager] 管。
 */
interface AlbumsSource {
    /** 取下一页。[page] 只对页码分页有意义。 */
    suspend fun load(page: Int): AlbumListData

    /** 这一页之后还有没有下一页。 */
    fun hasMore(data: AlbumListData, page: Int): Boolean

    /** 从头再来（换条件 / 下拉刷新）时重置内部游标。 */
    fun reset() = Unit
}

/** 页码分页。 */
private class PageAlbumsSource(
    private val loader: suspend (page: Int) -> AlbumListData,
) : AlbumsSource {

    override suspend fun load(page: Int): AlbumListData = loader(page)

    /**
     * 不同 action 给的「还有没有下一页」线索不一样：
     * - `albums` 给 `pages`（总页数）
     * - `search` 给 `count`（总条数），没有 `pages`
     * - `ranking` 两者都不给，只能看这页是不是非空
     */
    override fun hasMore(data: AlbumListData, page: Int): Boolean = when {
        data.pages != null -> page < data.pages
        data.count != null -> data.list.isNotEmpty() && data.list.size * page < data.count
        else -> data.list.isNotEmpty()
    }
}

/**
 * cursor 分页（`act=user_albums`）。游标在内部滚动，不接受页码。
 *
 * 到底的判据是 `ended` 或游标归零 —— 只认其中一个的话，服务端少给一个字段就会
 * 一直用同一个游标重复拉同一页。
 *
 * ⚠️ 重置要带版本号：换条件时那次还在飞的旧请求回来后，**不能再把游标写回去**，
 * 否则新条件下的第一页会从旧游标之后开始。
 */
class CursorAlbumsSource(
    private val loader: suspend (cursor: Long?) -> AlbumListData,
) : AlbumsSource {

    private var cursor: Long? = null
    private var generation = 0

    override suspend fun load(page: Int): AlbumListData {
        val gen = generation
        val data = loader(cursor)
        if (gen == generation) {
            cursor = data.nextCursor.takeIf { !data.ended && it > 0 }
        }
        return data
    }

    override fun hasMore(data: AlbumListData, page: Int): Boolean =
        !data.ended && data.nextCursor > 0 && data.list.isNotEmpty()

    override fun reset() {
        generation++
        cursor = null
    }
}

/** `act=search` 官方默认每页条数，服务端未给 `ended` / `count` / `next` 时据此兜底判断末页。 */
private const val SEARCH_PAGE_SIZE = 24

/**
 * 搜索分页（`act=search`）：同时传 `page` 与上一页返回的 `next` 游标（参数 `c`），
 * 对齐官方 1.2.5 OTA 的 `rSearchPaged`。
 */
class SearchAlbumsSource(
    private val loader: suspend (page: Int, cursor: String?) -> AlbumListData,
) : AlbumsSource {

    private var nextCursor: String? = null
    private var loadedCount = 0
    private var generation = 0

    override suspend fun load(page: Int): AlbumListData {
        val gen = generation
        val cursor = if (page == 1) null else nextCursor
        val data = loader(page, cursor)
        if (gen == generation) {
            nextCursor = data.next?.takeIf { it.isNotBlank() }
            loadedCount = if (page == 1) data.list.size else loadedCount + data.list.size
        }
        return data
    }

    override fun hasMore(data: AlbumListData, page: Int): Boolean {
        if (data.ended || data.list.isEmpty()) return false
        if (!data.next.isNullOrBlank()) return true
        if (data.count != null) return loadedCount < data.count
        return data.list.size >= SEARCH_PAGE_SIZE
    }

    override fun reset() {
        generation++
        nextCursor = null
        loadedCount = 0
    }
}

/**
 * 相册列表分页。首页 / 分类 / 搜索 / 排行榜共用，区别只在 [AlbumsSource]。
 *
 * 故意**不是 ViewModel** —— 它被各个页面的 ViewModel 持有并复用其 `viewModelScope`。
 * [AlbumsSource] 内部直接读当前条件（分类 id / 关键词），所以换条件后下一次加载自然是新条件。
 *
 * ## ⚠️ 换条件用「版本号作废旧请求」，不能用「有请求在飞就 return」
 *
 * 曾经 [refresh] 和内部的 `load` 都是 `if (loading) return`。那会把用户**换条件**的动作
 * **静默丢掉**：点分类 → 恰好上一次请求还在飞 → 直接 return，id 变了但列表不重拉，
 * 界面停在旧条件的结果上。
 *
 * 症状是「点了分类但列表永远不变」。请求被限速、首屏迟迟不返回时尤其明显 ——
 * `loading` 长时间为 true，于是怎么点都无效。
 *
 * 现在改成：[refresh] 让 [generation] 自增并**取消**首页面请求，
 * 旧请求即使返回也会因为版本号对不上而被丢弃。
 */
class AlbumsPager(
    private val scope: CoroutineScope,
    private val source: AlbumsSource,
) {

    /** 页码分页的写法。四个老调用点都用这个，不必知道 [AlbumsSource] 的存在。 */
    constructor(scope: CoroutineScope, loader: suspend (page: Int) -> AlbumListData) :
        this(scope, PageAlbumsSource(loader))

    private val _state = MutableStateFlow(AlbumsPageState())
    val state: StateFlow<AlbumsPageState> = _state.asStateFlow()

    /** 条件版本号。换条件就 +1，旧请求的结果一律作废。 */
    private var generation = 0

    /** 首页面的请求任务，换条件时取消掉，省掉一次没意义的请求。 */
    private var firstPageJob: Job? = null

    /**
     * 合并两段结果，**按 id 去重**。
     *
     * ⚠️ 分页接口会给出重复条目：翻页期间有新作品插入时页边界整体后移，
     * 同一本会在相邻两页各出现一次。而列表拿 `id` 当 LazyGrid 的 key，
     * 重复一次就是整个页面崩掉（0.4.0 上真实发生过）。
     *
     * 顺序保持首次出现，同一本的元数据取**后出现的那份**（较新）——
     * `LinkedHashMap` 重复 put 只换值、不动位置，正好是这两条。
     */
    private fun mergeDistinct(first: List<AlbumBrief>, second: List<AlbumBrief>): List<AlbumBrief> {
        val byId = LinkedHashMap<Long, AlbumBrief>(first.size + second.size)
        first.forEach { byId[it.id] = it }
        second.forEach { byId[it.id] = it }
        return byId.values.toList()
    }

    /** 加载一页。[gen] 是发起时的条件版本，返回时对不上就整段丢弃。 */
    private fun load(page: Int, gen: Int) {
        val job = scope.launch {
            try {
                val data = source.load(page)
                if (gen != generation) return@launch
                _state.update { prev ->
                    prev.copy(
                        // 第一页也过一遍：服务端在同一页里重发一次同样会崩
                        albums = mergeDistinct(
                            if (page == 1) emptyList() else prev.albums,
                            data.list,
                        ),
                        page = page,
                        hasMore = source.hasMore(data, page),
                        loading = false,
                        loadedOnce = true,
                    )
                }
            } catch (e: CancellationException) {
                // 被换条件取消了 —— 不是失败，不要写状态（写进去会把新条件的结果顶掉）
                throw e
            } catch (e: Exception) {
                if (gen != generation) return@launch
                _state.update {
                    it.copy(loading = false, loadedOnce = true, error = e.toUiError())
                }
            }
        }
        if (page == 1) firstPageJob = job
    }

    /** 换条件 / 首屏加载。会清空现有列表重来，并作废上一次请求。 */
    fun refresh() {
        firstPageJob?.cancel()
        generation++
        source.reset()
        _state.value = AlbumsPageState(loading = true, entryBatch = _state.value.entryBatch + 1)
        load(1, generation)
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
        firstPageJob?.cancel()
        generation++
        source.reset()
        val gen = generation
        _state.update { it.copy(refreshing = true, error = null) }
        firstPageJob = scope.launch {
            try {
                val data = source.load(1)
                if (gen != generation) return@launch
                // 整个换掉：refreshing 顺便归位，页码回到 1
                _state.value = AlbumsPageState(
                    albums = mergeDistinct(emptyList(), data.list),
                    page = 1,
                    hasMore = source.hasMore(data, 1),
                    loadedOnce = true,
                    entryBatch = s.entryBatch + 1,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen != generation) return@launch
                _state.update { it.copy(refreshing = false, error = e.toUiError()) }
            }
        }
    }

    fun loadMore() {
        val s = _state.value
        if (s.loading || !s.hasMore || !s.loadedOnce) return
        // 只在 [loading] 上挡：翻页请求不该互相作废，也不该取消首屏
        _state.update { it.copy(loading = true, error = null) }
        load(s.page + 1, generation)
    }

    fun retry() {
        val s = _state.value
        if (s.albums.isEmpty()) refresh() else loadMore()
    }
}
