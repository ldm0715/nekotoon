package com.nekotoon.app.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.data.api.dto.AlbumDetail
import com.nekotoon.app.data.api.dto.ChapterBrief
import com.nekotoon.app.data.db.AlbumEntity
import com.nekotoon.app.data.db.DownloadEntity
import com.nekotoon.app.data.db.DownloadStatus
import com.nekotoon.app.data.db.DownloadVersion
import com.nekotoon.app.data.db.FavoriteTagGroupEntity
import com.nekotoon.app.data.db.ProgressEntity
import com.nekotoon.app.data.db.SeriesProgressEntity
import com.nekotoon.app.data.download.DownloadScheduler
import com.nekotoon.app.data.prefs.ShelfMode
import com.nekotoon.app.data.repo.AccountState
import com.nekotoon.app.data.repo.BrowseRepo
import com.nekotoon.app.data.repo.DetailRepo
import com.nekotoon.app.data.repo.DownloadRepo
import com.nekotoon.app.data.repo.FavoriteGroupItem
import com.nekotoon.app.data.repo.GroupFilter
import com.nekotoon.app.data.repo.LibraryRepo
import com.nekotoon.app.data.repo.ReaderPage
import com.nekotoon.app.data.repo.ReaderRepo
import com.nekotoon.app.data.repo.RECOMMEND_LIMIT
import com.nekotoon.app.data.repo.ShelfCoordinator
import com.nekotoon.app.data.repo.toEntity
import com.nekotoon.app.di.AppContainer
import com.nekotoon.app.ui.common.UiError
import com.nekotoon.app.ui.common.downloadSource
import com.nekotoon.app.ui.common.launchFavoriteAction
import com.nekotoon.app.ui.common.toUiError
import com.nekotoon.app.ui.reader.offlineChaptersOf
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 详情页预览九宫格要几张。8 张 + 1 个「查看全部」正好是 3×3。 */
private const val PREVIEW_COUNT = 8

/** 两个新推荐区块少于这个条数就整块不出现（官方客户端的行为）。 */
private const val RELATED_MIN = 3

data class DetailUiState(
    val detail: AlbumDetail? = null,
    val accountId: Long? = null,
    val loading: Boolean = false,
    val error: UiError? = null,
    /** 当前书架的收藏状态，由书架订阅更新。 */
    val favorite: Boolean = false,
    val progress: ProgressEntity? = null,
    val download: DownloadEntity? = null,
    /** 内容预览用的前几张页图。它是增值信息，拿不到不影响详情页可用。 */
    val previewPages: List<ReaderPage> = emptyList(),
    val previewLoading: Boolean = false,
    /**
     * 只当「这一块失败了」的标记 —— 失败文案是 `InlineRetryRow` 写死的
     * （「内容预览没加载出来」），详情页的增值区块不需要给用户看原始错误。
     */
    val previewFailed: Boolean = false,
    /**
     * 「热门推荐」那一行。和 [previewPages] 一样是增值信息 —— 拿不到不影响详情页可用。
     * 但**失败要留个标记**（[recommendFailed]），静默消失会被读成「这本没有推荐」。
     */
    val recommend: List<AlbumBrief> = emptyList(),
    val recommendFailed: Boolean = false,
    /** 「看过这本的人也看了」与「相似标签推荐」。待遇同 [recommend]。 */
    val alsoRead: List<AlbumBrief> = emptyList(),
    val alsoReadFailed: Boolean = false,
    val tagRec: List<AlbumBrief> = emptyList(),
    val tagRecFailed: Boolean = false,
    /** 长按 ♥ 那个弹层要的分组名单。不带数量 —— 那边只画勾选框，不显示计数。 */
    val groups: List<FavoriteGroupItem> = emptyList(),
    /** 这本已经在的分组。弹层打开时的预勾选。 */
    val memberGroupIds: Set<Long> = emptySet(),
    /** 当前书架模式（官方模式下分组为单选）。 */
    val shelfMode: ShelfMode = ShelfMode.LOCAL,
    /** 当前模式下的默认收藏分组 ID（0 = 未分组）。 */
    val defaultGroupId: Long = 0L,
    /** 当前模式下上次选中的分组 ID（0 = 无记录）。 */
    val lastPickedGroupId: Long = 0L,
    /** 全局已收藏的标签（名字 → 分组 id）。标签弹层预勾选 = 这本的 tags ∩ 这个键集。 */
    val favoriteTags: Map<String, Long?> = emptyMap(),
    /** 标签分组名单，弹层里给每颗标签选归属用。 */
    val tagGroups: List<FavoriteTagGroupEntity> = emptyList(),
    /** 当前详情是否由本机已缓存数据离线降级而来 */
    val offlineFallback: Boolean = false,
    /** 合集的章节列表（正序）。`null` = 还没拉到；普通作品恒为 `null`。 */
    val chapters: List<ChapterBrief>? = null,
    /** 当前 [chapters] 是否仅来自本机已缓存章节 */
    val chaptersLocalOnly: Boolean = false,
    val chaptersFailed: Boolean = false,
    /** 预览当前展示的那一话 */
    val selectedChapter: ChapterBrief? = null,
    /** 合集读到哪一话 */
    val seriesProgress: SeriesProgressEntity? = null,
    /** 选中那一话的阅读进度（页索引） */
    val chapterProgress: ProgressEntity? = null,
    /** 这个合集已有的下载行 */
    val seriesDownloads: List<DownloadEntity> = emptyList(),
) {
    val isSeries: Boolean get() = detail?.is_series == true

    /** 读过至少一页才算「继续阅读」。读到第 0 页和根本没读过是两回事。 */
    val resumePage: Int? get() = progress?.pageIndex?.takeIf { it > 0 }
}

class DetailViewModel(
    private val container: AppContainer,
    private val aid: Long,
) : ViewModel() {

    private val repo: DetailRepo = container.detailRepo
    private val browse: BrowseRepo = container.browseRepo
    private val library: LibraryRepo = container.libraryRepo
    private val shelf: ShelfCoordinator = container.shelfCoordinator
    private val readerRepo: ReaderRepo = container.readerRepo
    private val downloads: DownloadRepo = container.downloadRepo

    private val _state = MutableStateFlow(DetailUiState(loading = true))
    val state: StateFlow<DetailUiState> = _state.asStateFlow()
    private var detailJob: Job? = null
    internal val corrections = CorrectionController(viewModelScope, container.accountRepo.corrections) { tags ->
        _state.update { it.copy(detail = it.detail?.copy(tags = tags)) }
    }

    init {
        viewModelScope.launch {
            shelf.mode.collect { mode ->
                _state.update { it.copy(shelfMode = mode) }
            }
        }
        viewModelScope.launch {
            shelf.observeDefaultGroupId().collect { gid ->
                _state.update { it.copy(defaultGroupId = gid) }
            }
        }
        viewModelScope.launch {
            shelf.observeLastGroupId().collect { gid ->
                _state.update { it.copy(lastPickedGroupId = gid) }
            }
        }
        viewModelScope.launch {
            shelf.observeFavorite(aid).collect { faved ->
                _state.update { it.copy(favorite = faved) }
            }
        }
        viewModelScope.launch {
            container.downloadRepo.observe(aid).collect { item ->
                _state.update { it.copy(download = item) }
            }
        }
        viewModelScope.launch {
            val saved = runCatching { library.progressOf(aid) }.getOrNull()
            _state.update { it.copy(progress = saved) }
        }
        viewModelScope.launch {
            shelf.observeGroups().collect { groups ->
                _state.update { it.copy(groups = groups.map { g -> FavoriteGroupItem(GroupFilter.In(g.id), g.name) }) }
            }
        }
        viewModelScope.launch {
            shelf.observeGroupIdsOf(aid).collect { ids ->
                _state.update { it.copy(memberGroupIds = ids.toSet()) }
            }
        }
        viewModelScope.launch {
            library.observeTagRows().collect { rows ->
                _state.update { it.copy(favoriteTags = rows.associate { row -> row.name to row.groupId }) }
            }
        }
        viewModelScope.launch {
            library.observeTagGroups().collect { groups ->
                _state.update { it.copy(tagGroups = groups) }
            }
        }
        viewModelScope.launch {
            library.observeSeriesProgress(aid).collect { sp ->
                _state.update { it.copy(seriesProgress = sp) }
            }
        }
        viewModelScope.launch {
            downloads.observeSeries(aid).collect { rows ->
                _state.update { it.copy(seriesDownloads = rows) }
            }
        }
        viewModelScope.launch {
            container.accountRepo.state.map { (it as? AccountState.LoggedIn)?.user?.uid }
                .distinctUntilChanged()
                .collectLatest { uid ->
                    corrections.reset()
                    _state.update { state ->
                        state.copy(
                            accountId = uid,
                            detail = state.detail?.copy(
                                can_tag_edit = false, is_tag_priv = false,
                                author_blocked = false, blocked_tags = emptyList(),
                            ),
                        )
                    }
                    if (_state.value.detail == null) {
                        load()
                    } else if (uid != null && !_state.value.offlineFallback) {
                        // 切换账号只刷新详情，避免重复写入浏览记录或重置已选章节。
                        val fresh = runCatching { repo.detail(aid) }.getOrNull() ?: return@collectLatest
                        ensureActive()
                        _state.update { it.copy(detail = fresh) }
                        restoreMissingFavorite(fresh)
                    }
                }
        }
    }

    private fun restoreMissingFavorite(detail: AlbumDetail) {
        if (!detail.faved) return
        val uid = _state.value.accountId ?: return
        viewModelScope.launch {
            runCatching { shelf.restoreMissingFavoriteIfOfficial(detail.toEntity(System.currentTimeMillis()), uid) }
        }
    }

    fun load() {
        if (_state.value.loading && _state.value.detail != null) return
        detailJob?.cancel()
        _state.update { it.copy(loading = true, error = null) }
        detailJob = viewModelScope.launch {
            runCatching { repo.detail(aid) }
                .onSuccess { detail ->
                    ensureActive()
                    _state.update {
                        it.copy(
                            detail = detail,
                            loading = false,
                            offlineFallback = false,
                            chaptersLocalOnly = false,
                        )
                    }
                    // 记一笔浏览：写本地元数据 + 官方模式下同步更新官方浏览记录镜像
                    val entity = detail.toEntity(System.currentTimeMillis())
                    restoreMissingFavorite(detail)
                    runCatching { library.recordViewed(detail) }
                    runCatching { shelf.recordViewedIfOfficial(entity) }
                    // ⚠️ 必须在**这里**调，不能和 loadPreview() 并排写在 load() 里 ——
                    // 推荐要按当前作品的分类去抽，而 cate_id 只有详情回来之后才知道。
                    // 两个新推荐只要 aid，但同样等详情成功：作品不存在时没必要再发三次请求。
                    loadRecommend(detail.cate_id)
                    loadAlsoRead()
                    loadTagRec()
                    // 合集的 `pages` 是话数，对它调 `act=pages` 没有意义（官方也不调）：
                    // 先拉章节，预览改看选中的那一话
                    if (detail.is_series) loadChapters() else loadPreview(aid)
                }
                .onFailure { e ->
                    ensureActive()
                    val album = runCatching { library.albumOf(aid) }.getOrNull()
                    val single = runCatching { downloads.get(aid) }.getOrNull()
                    val seriesRows = runCatching { downloads.seriesOnce(aid) }.getOrDefault(emptyList())
                    ensureActive()
                    val fallback = buildOfflineDetail(aid, album, single, seriesRows)
                    if (fallback != null) {
                        _state.update {
                            it.copy(
                                detail = fallback.detail,
                                loading = false,
                                error = null,
                                offlineFallback = true,
                                chapters = fallback.chapters,
                                chaptersLocalOnly = fallback.chapters != null,
                                chaptersFailed = false,
                            )
                        }
                        val chapters = fallback.chapters
                        if (chapters != null) {
                            val saved = runCatching { library.seriesProgressOf(aid) }.getOrNull()
                            val first = chapters.firstOrNull { it.id == saved?.chapterAid }
                                ?: chapters.firstOrNull()
                            if (first != null) selectChapter(first)
                        } else {
                            loadPreview(aid)
                        }
                    } else {
                        _state.update { s -> s.copy(loading = false, error = e.toUiError()) }
                    }
                }
        }
    }

    private fun loadChapters() {
        _state.update { it.copy(chaptersFailed = false) }
        viewModelScope.launch {
            runCatching { repo.allChapters(aid) }
                .onSuccess { list ->
                    _state.update { it.copy(chapters = list, chaptersLocalOnly = false) }
                    val saved = runCatching { library.seriesProgressOf(aid) }.getOrNull()
                    val first = list.firstOrNull { it.id == saved?.chapterAid } ?: list.firstOrNull()
                    if (first != null) selectChapter(first)
                }
                .onFailure {
                    val local = offlineChaptersOf(
                        runCatching { downloads.seriesOnce(aid) }.getOrDefault(emptyList()),
                    )
                    if (local.isNotEmpty()) {
                        _state.update {
                            it.copy(
                                chapters = local,
                                chaptersLocalOnly = true,
                                chaptersFailed = false,
                            )
                        }
                        if (_state.value.selectedChapter == null) {
                            val saved = runCatching { library.seriesProgressOf(aid) }.getOrNull()
                            val first = local.firstOrNull { it.id == saved?.chapterAid } ?: local.first()
                            selectChapter(first)
                        }
                    } else {
                        _state.update { it.copy(chaptersFailed = true) }
                    }
                }
        }
    }

    fun retryChapters() = loadChapters()

    /** 切换预览的那一话。 */
    fun selectChapter(chapter: ChapterBrief) {
        _state.update { it.copy(selectedChapter = chapter, previewPages = emptyList(), chapterProgress = null) }
        viewModelScope.launch {
            val p = runCatching { library.progressOf(chapter.id) }.getOrNull()
            _state.update { if (it.selectedChapter?.id == chapter.id) it.copy(chapterProgress = p) else it }
        }
        loadPreview(chapter.id)
    }

    /**
     * 拉内容预览用的前几张页图。
     *
     * ⚠️ **和接口线路、图片线路都不同，这里没法复用阅读器已经拉过的列表** ——
     * 阅读器是另一个页面、另一个 ViewModel，而且 `verify` 是短时效签名
     * （实测按 6 小时 UTC 网格轮换），本来也不能缓存 URL。
     *
     * 顺序和阅读器一致：**本地下载完整就直接用本地文件**（离线也能看预览），
     * 否则联网拉，并给已下载的那部分逐页打上本地标记。
     *
     * 失败**不影响详情页本身** —— 预览是增值信息，只在它那一块显示一句错误。
     */
    private var previewJob: Job? = null

    private fun loadPreview(target: Long) {
        _state.update { it.copy(previewLoading = true, previewFailed = false) }
        // 切话时上一话的预览可能还在路上，晚到会盖掉新的
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            runCatching {
                downloads.localFirstPages(target) { readerRepo.pages(target) }
            }
                .onSuccess { pages ->
                    _state.update {
                        it.copy(
                            previewPages = pages.take(PREVIEW_COUNT),
                            previewLoading = false,
                        )
                    }
                }
                .onFailure {
                    _state.update { it.copy(previewLoading = false, previewFailed = true) }
                }
        }
    }

    /** 预览那一块的重试。不重拉详情本身 —— 详情已经拿到了。 */
    fun retryPreview() = loadPreview(_state.value.selectedChapter?.id ?: aid)

    /**
     * 拉「热门推荐」（[RECOMMEND_LIMIT] 本，现为 12）。
     *
     * 和 [loadPreview] 同一套待遇：**失败不影响详情页本身**，只在它那一块显示一句错误。
     *
     * 拿到之后先**滤掉自己再截断** —— 服务端未必会把当前这本排除掉（推荐池是随机抽的），
     * 而「推荐你自己」在详情页里看着就是坏的。截断兼作兜底：服务端若不认 `limit`，
     * 会返回它自己的默认条数，直接渲染会让这一行长得不像话。
     */
    private fun loadRecommend(cateId: Int) {
        _state.update { it.copy(recommendFailed = false) }
        viewModelScope.launch {
            runCatching { browse.recommend(cateId) }
                .onSuccess { albums ->
                    _state.update {
                        it.copy(recommend = albums.filterNot { a -> a.id == aid }.take(RECOMMEND_LIMIT))
                    }
                }
                .onFailure {
                    _state.update { it.copy(recommendFailed = true) }
                }
        }
    }

    /** 推荐那一块的重试。 */
    fun retryRecommend() {
        val cateId = _state.value.detail?.cate_id ?: return
        loadRecommend(cateId)
    }

    /** 「看过这本的人也看了」。不足 [RELATED_MIN] 条时由 [relatedAlbums] 置空，整块不出现。 */
    private fun loadAlsoRead() {
        _state.update { it.copy(alsoReadFailed = false) }
        viewModelScope.launch {
            runCatching { browse.alsoRead(aid) }
                .onSuccess { albums ->
                    _state.update { it.copy(alsoRead = relatedAlbums(albums, aid)) }
                }
                .onFailure { _state.update { it.copy(alsoReadFailed = true) } }
        }
    }

    /** 「相似标签推荐」。 */
    private fun loadTagRec() {
        _state.update { it.copy(tagRecFailed = false) }
        viewModelScope.launch {
            runCatching { browse.tagRec(aid) }
                .onSuccess { albums ->
                    _state.update { it.copy(tagRec = relatedAlbums(albums, aid)) }
                }
                .onFailure { _state.update { it.copy(tagRecFailed = true) } }
        }
    }

    fun retryAlsoRead() = loadAlsoRead()

    fun retryTagRec() = loadTagRec()

    private var favoriteJob: Job? = null

    fun toggleFavorite(notify: (String) -> Unit) {
        if (favoriteJob?.isActive == true) return
        val detail = _state.value.detail ?: return
        val next = !_state.value.favorite
        favoriteJob = viewModelScope.launchFavoriteAction(notify) {
            shelf.setFavorite(aid = aid, album = detail.toEntity(System.currentTimeMillis()), favorite = next)
        }
    }

    /**
     * 保存分组归属。**长按弹层的确认是唯一入口。**
     */
    fun setGroups(ids: Set<Long>, newNames: List<String>, notify: (String) -> Unit) {
        val detail = _state.value.detail ?: return
        viewModelScope.launchFavoriteAction(notify) {
            shelf.setGroups(
                aid = aid,
                album = detail.toEntity(System.currentTimeMillis()),
                ids = ids,
                newNames = newNames,
            )
        }
    }

    /**
     * 保存「这本作品的标签里哪些被收藏、各自归哪个分组」。**标签弹层的确认是唯一入口。**
     *
     * [groupByTag] 是选中标签 → 分组名（`null` = 未分组），弹层里当场新建的分组也按名字传进来。
     * 增删先按 [favorited] 的差值算（见 `tagSelectionChange`），再把归组落库。
     */
    fun setFavoriteTags(selected: Set<String>, groupByTag: Map<String, String?>) {
        val detail = _state.value.detail ?: return
        val favorited = _state.value.favoriteTags.keys
        viewModelScope.launch {
            runCatching {
                library.setFavoriteTags(
                    candidates = detail.tags,
                    favorited = favorited,
                    selected = selected,
                )
                library.applyTagGroups(groupByTag)
            }
        }
    }

    /**
     * 加入下载队列。**不会立刻开始下** —— 用户要到下载页点「开始」才真跑。
     *
     * 对已下载或已在跑的条目是 no-op（DAO 那边有条件 UPDATE 兜底），
     * 所以顶栏那个开关反复点也不会把下好的书打回队列。
     */
    fun addToQueue(version: DownloadVersion) {
        val detail = _state.value.detail ?: return
        DownloadScheduler.addToQueue(
            repo = downloads,
            scope = container.appScope,
            aid = aid,
            title = detail.title,
            cover = detail.cover,
            pageCount = detail.pages,
            version = version,
        )
    }

    /**
     * 从队列移除，并把已下好的页一起删掉。
     *
     * ⚠️ 不可逆。调用方必须先弹 `AlertDialog` 二次确认 —— 唯一的例外是
     * 「刚加入队列、一个字节都没下」那种，那时没有东西可删，直接移除更顺手。
     */
    fun removeFromQueue() =
        DownloadScheduler.remove(container.appContext, downloads, container.appScope, aid)

    /**
     * 合集：把挑中的几话加入队列。每一话按普通作品入队，带上所属合集与话序，
     * 标题写成「合集名 · 第 N 话」（通知栏直接可读）。
     */
    fun addChaptersToQueue(chosen: List<ChapterBrief>, version: DownloadVersion) {
        val detail = _state.value.detail ?: return
        chosen.forEach { chapter ->
            DownloadScheduler.addToQueue(
                repo = downloads,
                scope = container.appScope,
                aid = chapter.id,
                title = chapterDownloadTitle(detail.title, chapter),
                cover = chapter.cover.ifBlank { detail.cover },
                pageCount = chapter.pages,
                version = chapter.downloadSource().resolve(version),
                seriesId = aid,
                chapterIdx = chapter.idx,
            )
        }
    }

    companion object {
        fun factory(container: AppContainer, aid: Long): ViewModelProvider.Factory = viewModelFactory {
            initializer { DetailViewModel(container, aid) }
        }
    }
}

/**
 * 新推荐区块的裁剪：滤掉自己、截到 [RECOMMEND_LIMIT]，少于 [RELATED_MIN] 条视作没有。
 *
 * 服务端未必排除当前这本，也未必认 `limit`；「推荐你自己」和「只推得出一两本」
 * 在详情页上都是坏掉的形态，不如整块不出现。
 */
/** 章节下载记录的标题：「合集名 · 第 N 话 标题」。 */
internal fun chapterDownloadTitle(seriesTitle: String, chapter: ChapterBrief): String =
    listOf(seriesTitle, listOf(com.nekotoon.app.ui.common.chapterLabel(chapter.idx), chapter.title)
        .filter { it.isNotBlank() }.joinToString(" "))
        .filter { it.isNotBlank() }
        .joinToString(" · ")

internal data class OfflineDetailFallback(
    val detail: AlbumDetail,
    val chapters: List<ChapterBrief>?,
)

/**
 * 断网或拉详情失败时，尝试用本机已缓存记录拼出可阅读的离线详情态。
 * 本机既没有已完成的单本下载也没有已完成的合集章节时返回 `null`。
 */
internal fun buildOfflineDetail(
    aid: Long,
    album: AlbumEntity?,
    singleDownload: DownloadEntity?,
    seriesDownloads: List<DownloadEntity>,
): OfflineDetailFallback? {
    val doneChapters = offlineChaptersOf(seriesDownloads)
    val singleDone = singleDownload?.takeIf { it.status == DownloadStatus.DONE }
    if (doneChapters.isEmpty() && singleDone == null) return null

    val isSeries = doneChapters.isNotEmpty() || album?.isSeries == true
    val firstChapter = doneChapters.firstOrNull()
    val seriesTotal = maxOf(album?.pages ?: 0, doneChapters.size)
    val detail = AlbumDetail(
        id = aid,
        title = album?.title?.takeIf { it.isNotBlank() }
            ?: singleDone?.title?.takeIf { it.isNotBlank() }
            ?: firstChapter?.title.orEmpty(),
        cover = album?.cover?.takeIf { it.isNotBlank() }
            ?: singleDone?.cover?.takeIf { it.isNotBlank() }
            ?: firstChapter?.cover.orEmpty(),
        category = album?.category.orEmpty(),
        pages = if (isSeries) seriesTotal else singleDone?.pageCount?.takeIf { it > 0 } ?: album?.pages ?: 0,
        author = album?.author.orEmpty(),
        is_series = isSeries,
        series_status = album?.seriesStatus ?: 0,
        chapters_total = if (isSeries) seriesTotal else 0,
        has_mtr = album?.hasMtr ?: false,
        has_mcolor = album?.hasMcolor ?: false,
    )
    return OfflineDetailFallback(
        detail = detail,
        chapters = if (isSeries) doneChapters else null,
    )
}

internal fun relatedAlbums(albums: List<AlbumBrief>, aid: Long): List<AlbumBrief> =
    albums.filterNot { it.id == aid }
        .take(RECOMMEND_LIMIT)
        .takeIf { it.size >= RELATED_MIN }
        .orEmpty()
