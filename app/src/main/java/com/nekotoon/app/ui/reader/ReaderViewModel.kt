package com.nekotoon.app.ui.reader

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.nekotoon.app.data.api.dto.AlbumDetail
import com.nekotoon.app.data.api.dto.ChapterBrief
import com.nekotoon.app.data.db.AlbumEntity
import com.nekotoon.app.data.db.DownloadEntity
import com.nekotoon.app.data.db.DownloadStatus
import com.nekotoon.app.data.db.DownloadVersion
import com.nekotoon.app.data.download.DownloadScheduler
import com.nekotoon.app.data.prefs.AutoSpeed
import com.nekotoon.app.data.prefs.ImageAdjust
import com.nekotoon.app.data.prefs.MtrBg
import com.nekotoon.app.data.prefs.MtrFont
import com.nekotoon.app.data.prefs.MtrLang
import com.nekotoon.app.data.prefs.ReaderDirection
import com.nekotoon.app.data.prefs.ReaderMode
import com.nekotoon.app.data.prefs.SettingsStore
import com.nekotoon.app.data.prefs.ShelfMode
import com.nekotoon.app.data.prefs.WorkMode
import com.nekotoon.app.data.repo.AccountRepo
import com.nekotoon.app.data.repo.AccountState
import com.nekotoon.app.data.repo.RepairTarget
import com.nekotoon.app.data.repo.AiRepo
import com.nekotoon.app.data.repo.DetailRepo
import com.nekotoon.app.data.repo.DownloadRepo
import com.nekotoon.app.data.repo.FavoriteGroupItem
import com.nekotoon.app.data.repo.GalleryRepo
import com.nekotoon.app.data.repo.GroupFilter
import com.nekotoon.app.data.repo.LibraryRepo
import com.nekotoon.app.data.repo.McolorImage
import com.nekotoon.app.data.repo.PageExport
import com.nekotoon.app.data.repo.ReaderPage
import com.nekotoon.app.data.repo.ReaderRepo
import com.nekotoon.app.data.repo.ShelfCoordinator
import com.nekotoon.app.data.repo.aiPageKey
import com.nekotoon.app.data.repo.toAlbumEntity
import com.nekotoon.app.data.repo.toEntity
import com.nekotoon.app.di.AppContainer
import com.nekotoon.app.ui.common.UiError
import com.nekotoon.app.ui.common.DownloadSource
import com.nekotoon.app.ui.common.downloadSource
import com.nekotoon.app.ui.common.launchFavoriteAction
import com.nekotoon.app.ui.common.toUiError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 合集一本共用的阅读会话态（方式 / 画质 / 方向 / 自动滚动）。
 *
 * 切话会换一个阅读器实例，这几项又是「只活在本次阅读里」的（不落盘），
 * 不接力的话每切一话都回到设置页的默认值。
 *
 * 只有**切话**进来的新实例才接（[markHandoff] → [takeHandoff]）：从详情页 / 书架重新进来
 * 仍按默认值开始，与普通作品一致 —— 只是不让切话打断这一次阅读。只在内存里记。
 */
internal data class SeriesSession(
    val mode: ReaderMode,
    val highSpeed: Boolean,
    val direction: ReaderDirection,
    val autoSpeed: AutoSpeed,
    val autoScroll: Boolean,
) {
    companion object {
        private val bySeries = HashMap<Long, SeriesSession>()
        private val handoff = HashSet<Long>()

        @Synchronized
        fun put(sid: Long, session: SeriesSession) {
            bySeries[sid] = session
        }

        /** 切话前调：下一个打开这个合集的阅读器接过会话态。 */
        @Synchronized
        fun markHandoff(sid: Long) {
            handoff += sid
        }

        /** 新阅读器初始化时调。不是切话进来的返回 `null`，并丢掉旧记录。 */
        @Synchronized
        fun takeHandoff(sid: Long): SeriesSession? =
            if (handoff.remove(sid)) bySeries[sid] else null.also { bySeries.remove(sid) }
    }
}

/**
 * 本次**进程**里的屏幕亮度记忆。`null` = 跟随系统。
 *
 * 亮度是对**当前环境**的选择（白天 / 夜里），所以只在本次会话里记住：冷启动从系统亮度
 * 开始，调过一次之后本次打开的任何一本都用它 —— 既不会每本重调，也不会把昨晚的值
 * 一路带到第二天。⚠️ 只在内存里，与 [SeriesSession] 同一档，不进 DataStore。
 */
internal object BrightnessSession {
    @Volatile
    var value: Float? = null
}

/** 翻页后多久落盘。太短会疯狂写库，太长则退出时容易丢。配合 `flushProgress()` 兜底。 */
private const val PROGRESS_SAVE_DEBOUNCE_MS = 500L

/** 加载阶段耗时日志的 tag。`adb logcat -s ReaderLoad` 就能只看这一条。 */
private const val TAG = "ReaderLoad"

/** 这一本的页图从哪来。 */
enum class PageSource {
    /** 联网读。图片 URL 带 `verify`，每次进来都要重拉。 */
    NETWORK,

    /** 本地已下载完整，**一个网络请求都不发**。 */
    LOCAL,
}

/** 章节目录数据来源。 */
enum class ChapterSource {
    /** 尚未加载 */
    NONE,

    /** 仅来自本机已缓存记录 */
    LOCAL,

    /** 联网拉取的完整目录 */
    REMOTE,
}

/**
 * 一次「跳到某一页」的请求。
 *
 * [id] 单调递增，消费端用它做 `LaunchedEffect` 的 key。光靠 [pageIndex] 当 key 不行 ——
 * 「先拖到第 100 页、又拖回第 100 页」应该再跳一次，值相同但意图不同。
 */
data class SeekRequest(val id: Long, val pageIndex: Int)

/**
 * 一次「翻一屏」的请求。[delta] 是 ±1。
 *
 * ⚠️ **不能拿 [SeekRequest] 顶替**：那个按**页下标**跳，双页模式下 `+1` 会落在同一个跨页上
 * （等于按了没反应），纵向模式下也只是「瞬移到下一张图的顶部」。
 * 「一屏」在这三种模式里是三件不同的事，只有各自的 reader 知道 ——
 * 所以这条请求由它们各自消费：纵向 `scrollBy(视口高 × 0.9)`，单页 / 双页 `step(±1)`。
 */
data class TurnRequest(val id: Long, val delta: Int)

/**
 * 长按音量键的节流间隔。
 *
 * 系统的按键重复率约 50ms（取决于设置），不节流的话按住一秒能翻二十屏，看不住。
 * 120ms ≈ 每秒 8 次，快速浏览够用。**首次按下不受影响** —— 距上次必然超过这个窗口。
 */
private const val TURN_THROTTLE_MS = 120L

data class ReaderUiState(
    val pages: List<ReaderPage> = emptyList(),
    /**
     * **页列表与进度双双就绪**后才为 true。
     *
     * `ReaderContent` 只允许在这之后首次组合 —— `rememberLazyListState(initialFirstVisibleItemIndex=)`
     * 与 `rememberPagerState(initialPage=)` 都**只在首次组合时生效**，
     * 早一帧组合出来就会停在第 0 页，之后再改 `pageIndex` 也回不到恢复位置。
     */
    val ready: Boolean = false,
    val loading: Boolean = true,
    val error: UiError? = null,
    val source: PageSource = PageSource.NETWORK,
    val mode: ReaderMode = ReaderMode.VERTICAL,
    /** 高速模式：用 `lq` 低画质图代替原图 */
    val highSpeed: Boolean = false,
    /** 左右翻页的方向。只对单页 / 双页有意义，滚动模式下不生效。 */
    val direction: ReaderDirection = ReaderDirection.LTR,
    /**
     * 允许手势缩放（双指捏合 / 双击）。
     *
     * 关掉之后 `ZoomablePage` 那一层**根本不挂**手势修饰符，只剩滚动 / 翻页。
     * 见 `ReaderBottomPanel` 上那个开关。
     */
    val zoomEnabled: Boolean = true,
    /**
     * 音量键翻页。**落盘**（同 [zoomEnabled]）—— 它是「设一次就不动」的偏好，不是这次读什么。
     * 幅度不给用户调：由阅读方式决定，见 [TurnRequest]。
     */
    val volumeKeyPaging: Boolean = false,
    /** 画面调节：灰度 / 饱和度 / 亮度 / 对比度。全局共用一套。 */
    val imageAdjust: ImageAdjust = ImageAdjust(),
    /**
     * 本次**会话**记住的系统屏幕亮度（0..1，`window.attributes.screenBrightness` 那一档）。
     *
     * `null` = 跟随系统。冷启动是 `null`；调过一次之后本次打开的任何一本都用它，
     * 进程结束即忘（见 [BrightnessSession]）。⚠️ 与 [imageAdjust] 里的 `brightness`
     * **不是一回事**：那个是图片滤镜的加性偏移，这个是真的把背光调暗。两者并存，互不影响。
     */
    val brightness: Float? = null,
    /** 自动滚动开着没有。**会话态**，不落盘 —— 它是「这次要自动看」的动作，同 [mode]。 */
    val autoScroll: Boolean = false,
    /** 自动滚动速度。初值来自设置页的默认值，弹层里改的只活本次会话。 */
    val autoSpeed: AutoSpeed = AutoSpeed.NORMAL,
    /**
     * 本作的元数据，**只从本地库读**（见 [albumMeta]）。
     *
     * 顶栏标题、收藏、下载都要用它。`null` = 库里没有（还没进过详情页）。
     */
    val album: AlbumEntity? = null,
    /** 本地收藏状态。**不能用服务端字段** —— 匿名访问恒为 0。 */
    val favorite: Boolean = false,
    val download: DownloadEntity? = null,
    val downloadSource: DownloadSource? = null,
    /** 长按 ♥ 那个弹层要的分组名单。不带数量 —— 那边只画胶囊，不显示计数。 */
    val groups: List<FavoriteGroupItem> = emptyList(),
    /** 这本已经在的分组。弹层打开时的预选。 */
    val memberGroupIds: Set<Long> = emptySet(),
    /** 当前书架模式（官方模式下分组单选）。 */
    val shelfMode: ShelfMode = ShelfMode.LOCAL,
    /** 当前模式下的默认收藏分组 ID（0 = 未分组）。 */
    val defaultGroupId: Long = 0L,
    /** 当前模式下上次选中的分组 ID（0 = 无记录）。 */
    val lastPickedGroupId: Long = 0L,
    /** 所属合集 id；普通作品为 `null` */
    val seriesId: Long? = null,
    /** 缓存阅读模式（从已缓存 / 离线详情进入）：默认只在已缓存章节间串联 */
    val cachedOnly: Boolean = false,
    /** 合集标题（来自本地库），供章节目录剥离公共前缀 */
    val seriesTitle: String = "",
    /** 合集已知总话数（来自本地库或远端 detail） */
    val seriesTotal: Int = 0,
    /** 合集里的位置；普通作品为 `null` */
    val series: SeriesNav? = null,
    /** 目录弹层用的章节列表。`null` = 尚未加载 */
    val chapters: List<ChapterBrief>? = null,
    /** 当前 [chapters] 的数据来源 */
    val chaptersSource: ChapterSource = ChapterSource.NONE,
    /** 是否正在后台拉取全集目录 */
    val chaptersLoading: Boolean = false,
    /** 这个合集已有的下载行，目录里标状态 */
    val seriesDownloads: List<DownloadEntity> = emptyList(),
) {
    val isSeries: Boolean get() = seriesId != null
}

class ReaderViewModel(
    private val repo: ReaderRepo,
    private val detailRepo: DetailRepo,
    private val aiRepo: AiRepo,
    private val accountRepo: AccountRepo,
    private val library: LibraryRepo,
    private val shelf: ShelfCoordinator,
    private val downloads: DownloadRepo,
    /** 「长按页图 → 保存这一张到相册」，见 [savePageToGallery]。 */
    private val gallery: GalleryRepo,
    private val settings: SettingsStore,
    /** 只是转发给 `DownloadScheduler`（它要 Context 去拿 WorkManager）。**是 application context**。 */
    private val appContext: Context,
    /** 不随 VM 销毁的作用域，见 [flushProgress] */
    private val appScope: CoroutineScope,
    private val aid: Long,
    /** 所属合集（打开的是合集的某一话时才有）。收藏 / 浏览记录记在它上面。 */
    private val sid: Long? = null,
    startPage: Int? = null,
    private val cachedOnly: Boolean = false,
) : ViewModel() {

    /** 当前阅读的作品 ID（`state.album` 尚未入库或加载失败时用于兜底标题）。 */
    val albumId: Long get() = aid

    private val aiController = ReaderAiController(
        aid = aid,
        aiRepo = aiRepo,
        readOriginalKeys = { repo.pages(aid).map { aiPageKey(it.url) } },
        settings = settings,
        accountRepo = accountRepo,
        scope = viewModelScope,
    )
    val aiState: StateFlow<ReaderAiState> = aiController.state
    val aiNotice: SharedFlow<String> = aiController.notice
    internal val repairs = RepairController(
        scope = viewModelScope,
        api = aiRepo.repairs,
        accountId = { (accountRepo.state.value as? AccountState.LoggedIn)?.user?.uid },
        onApplied = aiController::repairApplied,
        onCreated = aiController::refreshColor,
    )

    internal fun openRepair(target: RepairTarget): Boolean {
        if (!PAGE_REPAIR_AVAILABLE) return false
        val ai = aiState.value
        if (!ai.colorActive || ai.mcolor.state != "done" || ai.mcolor.offlineBusy) return false
        if (target.aid != aid || target.style != ai.mcolor.style || target.page !in 1..state.value.pages.size) return false
        repairs.open(target, ai.mcolor.styleLabel())
        return true
    }

    /** 收藏开关作用的对象：合集的一话收藏的是整个合集。 */
    private val favoriteAid: Long = sid ?: aid

    /** [startPage] 的一次性副本。初值用完之后置空。 */
    private var pendingStartPage: Int? = startPage

    private val _state = MutableStateFlow(
        ReaderUiState(
            seriesId = sid,
            cachedOnly = cachedOnly,
        ),
    )
    val state: StateFlow<ReaderUiState> = _state.asStateFlow()

    /**
     * 当前页索引。**两种阅读模式共用同一个值** —— 切换模式时位置才能保持。
     * 这个值不放在 [ReaderUiState] 里，因为翻页时不该触发整个列表重组。
     */
    private val _pageIndex = MutableStateFlow(0)
    val pageIndex: StateFlow<Int> = _pageIndex.asStateFlow()

    /**
     * 最新一次「跳到某一页」的请求。**只在用户拖进度滑块松手时产生。**
     *
     * 为什么是 `StateFlow` 而不是 `SharedFlow`：`StateFlow` 可重放，
     * 所以「发出请求时 reader 刚好在切模式 / 重组、没人在收集」不会把请求丢掉 ——
     * 新组合出来的 reader 一订阅就能收到。重放会不会导致重复滚动？
     * 会，但目标是同一个页下标，而新 reader 的 `initialIndex` 恰好就是它，等于空操作。
     */
    private val _seek = MutableStateFlow<SeekRequest?>(null)
    val seek: StateFlow<SeekRequest?> = _seek.asStateFlow()

    /** [_seek] 的单调递增号。见 [SeekRequest.id]。 */
    private var seekId = 0L

    /** 最新一次「翻一屏」请求。语义同 [_seek]，见 [TurnRequest]。 */
    private val _turn = MutableStateFlow<TurnRequest?>(null)
    val turn: StateFlow<TurnRequest?> = _turn.asStateFlow()

    /** [_turn] 的单调递增号。 */
    private var turnId = 0L

    /** 上一次真的翻了屏的时刻，用于长按节流。 */
    private var lastTurnAt = 0L

    /** [albumMeta] 的一次性缓存。**只缓存成功读到的值**，失败不缓存，下次还会再试。 */
    private var albumCache: AlbumEntity? = null

    /**
     * 进度写入的汇点。
     *
     * 不直接对 [_pageIndex] 做 `debounce().drop(1)`：初始值 0 与恢复值（比如 42）
     * 谁先到不确定，`drop(1)` 会随机吃掉真正的第一次翻页。
     */
    private val progressSink = MutableSharedFlow<Int>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    init {
        // 方式 / 画质 / 方向取自**设置页的默认值**，之后只活在 `_state` 里 ——
        // 见 [setMode] 的说明。
        viewModelScope.launch {
            // 合集切话是换一个阅读器实例，这一本里刚调过的会话态要接着用，不回默认
            val carried = sid?.let { SeriesSession.takeHandoff(it) }
            _state.update { it.copy(
                mode = carried?.mode ?: settings.readerMode.first(),
                highSpeed = carried?.highSpeed ?: settings.highSpeed.first(),
                direction = carried?.direction ?: settings.readerDirection.first(),
                zoomEnabled = settings.readerZoom.first(),
                imageAdjust = settings.imageAdjust.first(),
                brightness = BrightnessSession.value,
                autoSpeed = carried?.autoSpeed ?: settings.readerAutoSpeed.first(),
                autoScroll = carried?.autoScroll ?: false,
                volumeKeyPaging = settings.readerVolumeKey.first(),
            ) }
        }

        // 音量键。注册点在这儿、注销在 `onCleared` —— 「阅读器在不在前台」就是
        // 「`VolumeKeys.handler` 在不在」，不必再维护一个会忘记清的布尔标志。
        //
        // ⚠️ 开关**关着时必须返回 `false`**（放行）：返回 `true` 的话音量键被吃掉却什么都不做，
        // 用户会觉得「关了这个开关反而调不了音量」。
        VolumeKeys.handler = { delta ->
            if (!_state.value.volumeKeyPaging || repairs.state.value != null) {
                false
            } else {
                val now = SystemClock.elapsedRealtime()
                if (now - lastTurnAt >= TURN_THROTTLE_MS) {
                    lastTurnAt = now
                    _turn.value = TurnRequest(++turnId, delta)
                }
                // 节流掉的那次**也吃掉** —— 长按连翻时不该同时把音量调下去
                true
            }
        }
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
        // 收藏与下载订阅，和页列表无关 —— 页列表拉失败时它们也该是准的
        viewModelScope.launch {
            shelf.observeFavorite(favoriteAid).collect { faved ->
                _state.update { it.copy(favorite = faved) }
            }
        }
        viewModelScope.launch {
            downloads.observe(aid).collect { item ->
                val wasComplete = _state.value.download?.status == DownloadStatus.DONE
                _state.update { it.copy(download = item) }
                val complete = item?.status == DownloadStatus.DONE
                if (wasComplete != complete) aiController.originalDownloadChanged(complete)
            }
        }
        viewModelScope.launch {
            shelf.observeGroups().collect { groups ->
                _state.update { it.copy(groups = groups.map { g -> FavoriteGroupItem(GroupFilter.In(g.id), g.name) }) }
            }
        }
        aiController.start()
        viewModelScope.launch { accountRepo.state.collect { repairs.accountChanged() } }
        if (sid != null) {
            // 先读本地合集元数据与已缓存章节，0ms 建立本地导航，不阻塞在网络请求上
            viewModelScope.launch {
                val seriesAlbum = runCatching { library.albumOf(sid) }.getOrNull()
                if (seriesAlbum != null) {
                    _state.update { s ->
                        val total = maxOf(s.seriesTotal, seriesAlbum.pages)
                        s.copy(
                            seriesTitle = seriesAlbum.title.ifBlank { s.seriesTitle },
                            seriesTotal = total,
                            series = s.series?.let { nav ->
                                nav.copy(total = maxOf(nav.total, total))
                            },
                        )
                    }
                }
            }
            viewModelScope.launch {
                downloads.observeSeries(sid).collect { rows ->
                    val offline = offlineChaptersOf(rows)
                    _state.update { s ->
                        val shouldUpdateNav = s.series == null || s.cachedOnly || s.series.localOnly
                        val nextNav = if (shouldUpdateNav) {
                            seriesNavOf(
                                sid = sid,
                                chapters = offline,
                                aid = aid,
                                total = s.seriesTotal,
                                localOnly = true,
                            ) ?: s.series
                        } else {
                            s.series
                        }
                        val nextChapters = if (s.chaptersSource == ChapterSource.LOCAL) offline else s.chapters
                        s.copy(
                            seriesDownloads = rows,
                            series = nextNav,
                            chapters = nextChapters,
                        )
                    }
                }
            }
        }
        viewModelScope.launch { loadRemoteDetail() }
        viewModelScope.launch {
            shelf.observeGroupIdsOf(favoriteAid).collect { ids ->
                _state.update { it.copy(memberGroupIds = ids.toSet()) }
            }
        }
        @OptIn(FlowPreview::class)
        viewModelScope.launch {
            progressSink
                .debounce(PROGRESS_SAVE_DEBOUNCE_MS)
                .distinctUntilChanged()
                .collect { index ->
                    val count = _state.value.pages.size
                    if (count > 0) {
                        runCatching { library.saveProgress(aid, index, count) }
                        maybeReportReadMark(index)
                    }
                }
        }
        load()
    }

    /**
     * 拉页列表，然后恢复阅读位置。
     *
     * 取数分三级：
     * 1. **本地下载完整** → 直接用本地文件，一个网络请求都不发（[PageSource.LOCAL]）
     * 2. 否则联网拉，并给已有的本地文件**逐页打上标记**（下载了一部分时也能用上）
     * 3. 网络也失败 → 报错。**不退化成一笨不完整的书**，那样更让人困惑
     *
     * ⚠️ 联网这条**每次进阅读器都要重拉**：`verify` 是短时效签名，实测按 6 小时 UTC
     * 网格轮换，单个 URL 的有效期只有 0～6 小时。URL 不可缓存，图片文件本身可以缓存。
     *
     * @param keepCurrentIndex 重新加载时保住当前位置，而不是回退到库里 500ms 前的落盘值
     */
    fun load(keepCurrentIndex: Boolean = false) {
        val carriedIndex = _pageIndex.value
        val carriedCount = _state.value.pages.size
        _state.update { it.copy(loading = true, error = null, ready = false) }

        viewModelScope.launch {
            val startedAt = SystemClock.elapsedRealtime()

            // 进度和页列表**并行**取 —— 两者谁也不依赖谁，串行会让 Room 那次查询
            // 整个叠在网络往返后面。
            val progress = async {
                runCatching { library.progressOf(aid) }.getOrNull()?.pageIndex
            }

            // ⚠️ 下面三件事都是**阻塞**的，一件都不能留在主线程上：
            // `viewModelScope.launch` 没有指定 dispatcher，恢复点就在 Main。
            //
            // - `localPagesOrNull`：读 `meta.json` + JSON 解析 + 目录列举（纯磁盘）
            // - `repo.pages`：网络部分自己会在 IO 上跑，但返回之后的**每页两次
            //   `HttpUrl` 解析**是在恢复的上下文里做的 —— 495 页 ≈ 990 次
            // - `overlayLocal`：每页两次文件系统调用（`isFile` / `length`）
            //
            // 以前这三件全在主线程上做，既是掉帧，也把「终于画出那一帧」整体推后。
            //
            // ⚠️ 这里**不能**写成 `runCatching { … }.getOrNull()`：`localPagesOrNull` 现在是
            // `suspend`（内部要走 SAF 的 ContentProvider），用户中途退出阅读器时它抛的
            // `CancellationException` 会被 `runCatching` 一起吞掉，于是代码继续往下走到
            // 「本地没有 → 去联网」。取消必须原样抛出去。
            // （`overlayLocal` 那一处同理，见下。）
            val local = try {
                downloads.localPagesOrNull(aid)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            val localScanMs = SystemClock.elapsedRealtime() - startedAt

            val loaded: Pair<List<ReaderPage>, PageSource> = if (local != null) {
                local to PageSource.LOCAL
            } else {
                val remote = try {
                    val fetched = withContext(Dispatchers.Default) { repo.pages(aid) }
                    downloads.overlayLocal(aid, fetched)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _state.update { s -> s.copy(loading = false, error = e.toUiError()) }
                    return@launch
                }
                remote to PageSource.NETWORK
            }

            val (pages, source) = loaded
            // 少数作品 API 会返回 `pages: []` 而 code 仍是 0。不显式处理的话
            // ready 永远为 false，界面会卡在转圈上。
            if (pages.isEmpty()) {
                _state.update {
                    it.copy(loading = false, error = UiError("这个作品没有页图"))
                }
                return@launch
            }

            val savedVersion = if (local != null) downloads.get(aid)?.takeIf { it.status.isDownloaded }?.version else null
            aiController.onPagesLoaded(pages, local != null, savedVersion)
            val restored = when {
                // 重载：用重载前的下标，夹到新列表范围内
                keepCurrentIndex && carriedCount > 0 -> carriedIndex
                // 从预览缩略图指定了目标页：优先级高于进度，且**只生效一次**
                pendingStartPage != null -> pendingStartPage!!.also { pendingStartPage = null }
                else -> progress.await() ?: 0
            }
            // ⚠️ 必须在这里夹紧。VerticalReader 的 rememberLazyListState **不做越界纠正**，
            // 传一个 > lastIndex 的初值会得到一片空白（HorizontalPager 有 coerce，两者不一致）。
            // 作品被重新上传、页数变少时就会撞上这个。
            // `LAST_PAGE` 是「进上一话」时的哨兵，夹紧后正好是最后一页
            val clamped = restored.coerceIn(0, (pages.size - 1).coerceAtLeast(0))

            // 顺序要紧：pageIndex 先落，state 后落。两者在同一个 continuation 里同步写，
            // Compose 只会看到最终快照，ReaderContent 首次组合时 initialIndex 已经是恢复值。
            _pageIndex.value = clamped
            _state.update { it.copy(
                pages = pages,
                source = source,
                loading = false,
                ready = true,
            ) }

            // ⚠️ **这行日志别删。**
            //
            // `ready` 之前界面是 `LoadingBox`，**压根没有东西可滑** —— 用户感知上
            // 「进阅读器卡了两秒才能滑动」和「这段耗时太长」是同一件事，但**根因完全
            // 不同**：本地扫描慢、网络慢、还是真的掉帧，三者的修法互不相干。
            //
            // 2026-09-19 那两轮返工就是吃了没有这个数的亏：`dumpsys gfxinfo` 证明了
            // 「最慢一帧 250ms、零条 `Skipped frames`」（也就是**根本没有**主线程阻塞），
            // 可到底是哪一段在花时间，只能靠猜。理由同 `RequestCounter` 的存在理由 ——
            // 「改动有没有效果只能靠感觉」是这个项目反复踩的坑。
            //
            // 过滤方式：`adb logcat -s ReaderLoad`
            Log.d(
                TAG,
                "aid=$aid 就绪：本地扫描 ${localScanMs}ms、取页共 " +
                    "${SystemClock.elapsedRealtime() - startedAt}ms、" +
                    "${pages.size} 页、来源 $source、落在第 ${clamped + 1} 页",
            )

            // 顶栏标题要用元数据。这里**只读本地库**，绝不在加载路径上发请求。
            val meta = localAlbum() ?: downloadAlbum()

            // 记一笔浏览 + 补一条进度行（「继续阅读」要 JOIN 它），不覆盖刚恢复出来的值。
            // 书架点一下是**直接进阅读器**的（不过详情页），浏览记录全靠这里补上。
            if (sid != null) {
                // 合集：浏览记录与「读到哪一话」记在合集上，章节本身不进浏览记录
                val seriesMeta = runCatching { library.albumOf(sid) }.getOrNull()
                val idx = _state.value.series?.idx ?: downloads.get(aid)?.chapterIdx ?: 0
                runCatching {
                    library.recordSeriesRead(sid, seriesMeta, meta, aid, idx, pages.size)
                }
            } else {
                runCatching { library.recordRead(aid, meta = meta, pageCount = pages.size) }
            }

            meta?.let { m -> _state.update { it.copy(album = m) } }
            reportReadMarkNow(clamped)
        }
    }

    /**
     * 下面三个（方式 / 画质 / 方向）**只改本次阅读**，不落盘。
     *
     * 它们定义在设置页的「阅读设置」里，是**默认值**；这里改的是这一次的临时选择，
     * 退出阅读器即还原成默认。所以**不要**顺手加回 `settings.setXxx` ——
     * 那会让「阅读器里随手切一下」把用户的默认也改掉。
     *
     * （[setZoomEnabled] / [commitImageAdjust] 不同，那两个仍然落盘。）
     */
    fun setMode(mode: ReaderMode) {
        _state.update { it.copy(mode = mode) }
        rememberSession()
    }

    fun setHighSpeed(enabled: Boolean) {
        _state.update { it.copy(highSpeed = enabled) }
        rememberSession()
    }

    fun setDirection(direction: ReaderDirection) {
        _state.update { it.copy(direction = direction) }
        rememberSession()
    }

    /** 自动滚动的开关与速度：同上面三个，**只改本次阅读**。 */
    fun setAutoScroll(enabled: Boolean) {
        _state.update { it.copy(autoScroll = enabled) }
        rememberSession()
    }

    fun setAutoSpeed(speed: AutoSpeed) {
        _state.update { it.copy(autoSpeed = speed) }
        rememberSession()
    }

    /** 合集：把这一本的会话态记下来，切到下一话时由新实例接过去。普通作品不记。 */
    private fun rememberSession() {
        val sid = sid ?: return
        val s = _state.value
        SeriesSession.put(sid, SeriesSession(s.mode, s.highSpeed, s.direction, s.autoSpeed, s.autoScroll))
    }

    /**
     * 记住系统屏幕亮度。**只在本次进程里记**（见 [BrightnessSession]）：
     * 冷启动从系统亮度开始，本次调过一次之后开的每一本都用它。
     *
     * ⚠️ 只在滑轨松手时调一次，拖动途中由 `BrightnessController` 直接写窗口。
     */
    fun setBrightness(value: Float) {
        _state.update { it.copy(brightness = value) }
        BrightnessSession.value = value
    }

    fun setZoomEnabled(enabled: Boolean) {
        _state.update { it.copy(zoomEnabled = enabled) }
        viewModelScope.launch { settings.setReaderZoom(enabled) }
    }

    /**
     * 画面调节的**实时预览**：只改内存状态，**不落盘**。
     *
     * 拖滑杆时每一帧都写 DataStore 是没必要的磁盘写入，而且 DataStore 的写入是串行的，
     * 拖着拖着会积压。松手（或关面板）时才走 [commitImageAdjust]。
     */
    fun previewImageAdjust(adjust: ImageAdjust) {
        _state.update { it.copy(imageAdjust = adjust) }
    }

    /** 把当前画面调节落盘。滑杆松手、关面板、点重置时各调一次。 */
    fun commitImageAdjust() {
        val adjust = _state.value.imageAdjust
        viewModelScope.launch { settings.setImageAdjust(adjust) }
    }

    /**
     * 并行拉一次 `act=detail`：一份响应同时喂给 AI 入口（`mtr`/`mcolor`）与合集相邻话导航，
     * 避免重复请求；离线或失败时静默保持本地已缓存导航。
     */
    private suspend fun loadRemoteDetail() {
        val remote: AlbumDetail? = runCatching { detailRepo.detail(aid, sid) }.getOrNull()
        if (remote != null) {
            _state.update { it.copy(downloadSource = remote.downloadSource()) }
            aiController.onDetailLoaded(remote)
        }
        val seriesId = sid ?: return
        val ref = remote?.series
        if (ref != null && ref.total > 0) {
            _state.update { s ->
                val total = maxOf(s.seriesTotal, ref.total)
                s.copy(
                    seriesTotal = total,
                    series = s.series?.let { nav -> nav.copy(total = maxOf(nav.total, total)) },
                )
            }
        }
        // 缓存阅读模式下，只在已缓存章节间串联，不用远端未缓存章节覆盖相邻话
        if (cachedOnly) return
        val nav = if (ref != null && (ref.prev_aid > 0 || ref.next_aid > 0 || ref.idx > 0)) {
            SeriesNav(
                sid = seriesId,
                idx = ref.idx,
                total = maxOf(ref.total, _state.value.seriesTotal),
                title = remote.title,
                prevAid = ref.prev_aid.takeIf { it > 0 },
                nextAid = ref.next_aid.takeIf { it > 0 },
                prevIdx = if (ref.prev_aid > 0 && ref.idx > 1) ref.idx - 1 else null,
                nextIdx = if (ref.next_aid > 0 && ref.idx > 0) ref.idx + 1 else null,
                localOnly = false,
            )
        } else {
            val cached = offlineChaptersOf(
                runCatching { downloads.seriesOnce(seriesId) }.getOrDefault(emptyList()),
            )
            seriesNavOf(
                sid = seriesId,
                chapters = cached,
                aid = aid,
                total = _state.value.seriesTotal,
                localOnly = true,
            )
        }
        if (nav != null) _state.update { it.copy(series = nav) }
    }

    // ---------- AI 翻译 / AI 上色操作代理 ----------

    fun setMtrOn(on: Boolean) = aiController.setMtrOn(on)
    fun setMtrLang(lang: MtrLang) = aiController.setMtrLang(lang)
    fun setMtrFont(font: MtrFont) = aiController.setMtrFont(font)
    fun setMtrBg(bg: MtrBg) = aiController.setMtrBg(bg)
    fun stepMtrScaleDown() = aiController.stepMtrScaleDown()
    fun resetMtrScale() = aiController.resetMtrScale()
    fun stepMtrScaleUp() = aiController.stepMtrScaleUp()
    fun retryMtrFont() = aiController.retryFontDownload()
    fun requestMtr() = aiController.requestMtr()
    fun setMcolorOn(on: Boolean) = aiController.setMcolorOn(on)
    fun setMcolorStyle(style: String) = aiController.setMcolorStyle(style)
    fun requestMcolor(confirmed: McolorUiState) = aiController.requestMcolor(confirmed)
    fun retryMcolor() = aiController.retryMcolor()
    fun changeOfflineColor(key: String, remove: Boolean) = aiController.changeOfflineColor(key, remove)
    fun cancelOfflineColor() = aiController.cancelOfflineColor()
    fun exchangeMcolor(days: Int) = aiController.exchangeMcolor(days)

    /**
     * 目录弹层打开或点击刷新时调：本地已缓存章节 0ms 先上屏，再按需联网升级为全集。
     * 缓存阅读模式下默认不主动发网，只有用户手动点「加载全部」（[forceRemote] = true）才拉全集。
     */
    fun loadChapters(forceRemote: Boolean = false) {
        val sid = sid ?: return
        val cur = _state.value
        if (cur.chaptersSource == ChapterSource.REMOTE && !forceRemote) return
        if (cur.chaptersLoading) return

        viewModelScope.launch {
            val rows = _state.value.seriesDownloads.ifEmpty {
                runCatching { downloads.seriesOnce(sid) }.getOrDefault(emptyList())
            }
            val local = offlineChaptersOf(rows)
            if (_state.value.chapters == null && local.isNotEmpty()) {
                _state.update { it.copy(chapters = local, chaptersSource = ChapterSource.LOCAL) }
            }
            if (cachedOnly && !forceRemote) {
                if (_state.value.chapters == null) {
                    _state.update { it.copy(chapters = local, chaptersSource = ChapterSource.LOCAL) }
                }
                return@launch
            }

            _state.update { it.copy(chaptersLoading = true) }
            val remote = runCatching { detailRepo.allChapters(sid) }.getOrNull()
            if (!remote.isNullOrEmpty()) {
                _state.update {
                    it.copy(
                        chapters = remote,
                        chaptersSource = ChapterSource.REMOTE,
                        chaptersLoading = false,
                        seriesTotal = maxOf(it.seriesTotal, remote.size),
                    )
                }
            } else {
                val latestLocal = offlineChaptersOf(
                    runCatching { downloads.seriesOnce(sid) }.getOrDefault(rows),
                )
                _state.update {
                    it.copy(
                        chapters = latestLocal,
                        chaptersSource = ChapterSource.LOCAL,
                        chaptersLoading = false,
                    )
                }
            }
        }
    }

    fun onPageChanged(index: Int) {
        // 挡住 pager 复位期与越界值
        if (index !in _state.value.pages.indices) return
        _pageIndex.value = index
        progressSink.tryEmit(index)
    }

    /**
     * 跳到某一页 —— 进度滑块松手时调用。
     *
     * ⚠️ 这里**不是** [onPageChanged] 的别名。`onPageChanged` 是「画面已经滚到了第 N 页」的
     * 上报；本方法是反过来的「请把画面滚到第 N 页」，必须由 reader 侧消费 [seek] 才会真的动。
     * 两者以前被接成同一条（`Slider.onSeek = ::onPageChanged`），结果滑块成了死控件：
     * 页码变了、进度存了，画面纹丝不动，下一次真实滚动又把它覆盖回去。
     *
     * 立刻写 [_pageIndex] 是有意的：滑块松手到滚动真正落地之间，页码不该回跳；
     * 顺带触发 `ReaderContent` 里 `LaunchedEffect(pageIndex) { zoomed = false }`，
     * 放大状态下跳页会自动复位缩放，符合直觉。
     */
    fun seekTo(index: Int) {
        if (index !in _state.value.pages.indices) return
        _seek.value = SeekRequest(++seekId, index)
        _pageIndex.value = index
        progressSink.tryEmit(index)
    }

    private var favoriteJob: Job? = null

    fun toggleFavorite(notify: (String) -> Unit) {
        if (favoriteJob?.isActive == true) return
        val next = !_state.value.favorite
        favoriteJob = viewModelScope.launchFavoriteAction(notify) {
            val meta = if (next) albumMeta() else null
            if (meta != null && _state.value.album == null) {
                _state.update { it.copy(album = meta) }
            }
            // 本地书架通过作品表关联收藏，缺少元数据时无法展示。
            if (next && meta == null && shelf.currentMode() == ShelfMode.LOCAL) {
                notify("无法获取作品信息，请稍后再收藏")
                return@launchFavoriteAction
            }
            shelf.setFavorite(aid = favoriteAid, album = meta, favorite = next)
        }
    }

    /**
     * 保存分组归属（长按 ♥ 弹层的确认）。
     */
    fun setGroups(ids: Set<Long>, newNames: List<String>, notify: (String) -> Unit) {
        viewModelScope.launchFavoriteAction(notify) {
            val meta = albumMeta() ?: _state.value.album?.takeIf { it.aid == favoriteAid }
            if (meta == null && (ids.isNotEmpty() || newNames.isNotEmpty()) && shelf.currentMode() == ShelfMode.LOCAL) {
                notify("无法获取作品信息，请稍后再收藏")
                return@launchFavoriteAction
            }
            shelf.setGroups(aid = favoriteAid, album = meta, ids = ids, newNames = newNames)
        }
    }

    /**
     * 加入下载队列。**不会立刻开始下** —— 用户要到下载页点「开始」才真跑。
     *
     * 对已下载或已在跑的条目是 no-op（DAO 那边有条件 UPDATE 兜底）。
     */
    fun addToQueue(version: DownloadVersion) {
        val pages = _state.value.pages
        if (pages.isEmpty()) return
        viewModelScope.launch {
            val meta = localAlbum() ?: downloadAlbum() ?: albumMeta() ?: return@launch
            val nav = _state.value.series
            val title = if (sid != null) {
                val seriesTitle = runCatching { library.albumOf(sid) }.getOrNull()?.title.orEmpty()
                listOf(seriesTitle, listOf(com.nekotoon.app.ui.common.chapterLabel(nav?.idx ?: 0), meta.title)
                    .filter { it.isNotBlank() }.joinToString(" ")).filter { it.isNotBlank() }.joinToString(" · ")
            } else {
                meta.title
            }
            DownloadScheduler.addToQueue(
                repo = downloads,
                scope = appScope,
                aid = aid,
                title = title,
                cover = meta.cover,
                pageCount = pages.size,
                version = version,
                seriesId = sid,
                chapterIdx = _state.value.series?.idx ?: 0,
            )
        }
    }

    /**
     * 从队列移除，并把已下好的页一起删掉。
     *
     * ⚠️ 不可逆，调用方必须先弹二次确认（`DownloadToggle` 里已经处理）。
     */
    fun removeFromQueue() =
        DownloadScheduler.remove(appContext, downloads, appScope, aid)

    /**
     * 元数据的**本地那一份**。详情页 `recordViewed` 写进库的就是它。
     *
     * 常规路径（详情页 → 阅读器、书架「继续阅读」→ 阅读器）两份来源都已经写过库，
     * 所以这里几乎不会返回 null，也就意味着**一个网络请求都不会多发**。
     * 真为 null 时走 [downloadAlbum] 兜底。
     * 阅读器**刻意不在加载路径上联网** —— 见 `docs/rate-limit.md`。
     */
    private suspend fun localAlbum(): AlbumEntity? {
        albumCache?.let { return it }
        return runCatching { shelf.albumOf(aid) }.getOrNull()?.also { albumCache = it }
    }

    /**
     * 元数据的**次选来源**：下载表里的标题 / 封面 / 页数。
     *
     * 给从列表页的 ⬇ 直接入队下载、**从没进过详情页**的书兜底 —— `albums` 里没有那一行，
     * 而 `observeHistory()` 是内连接，缺元数据就进不了浏览记录。同样**不联网**。
     */
    private suspend fun downloadAlbum(): AlbumEntity? =
        runCatching { downloads.get(aid) }.getOrNull()?.toAlbumEntity()

    /**
     * 元数据：先本地，缺了才**按需**联网拉一次详情。
     *
     * 只在用户真的点了收藏 / 下载时才走到联网那一步。拉不到就返回 `null`，
     * 由调用方决定降级动作（收藏放弃写入、顶栏不显示标题）——
     * **绝不用空元数据硬写**。
     *
     * ⚠️ 收藏这条路尤其不能降级成写空元数据：`LibraryDao.observeFavorites()`
     * 是 `favorites JOIN albums` 的**内连接**，`album = null` 会造出一条
     * 在书架里根本看不见的收藏 —— 用户点了收藏、去书架找不到，还不报错。
     */
    private suspend fun albumMeta(): AlbumEntity? {
        // 合集的一话：收藏与分组写的是合集，元数据也取合集那一行
        val series = sid
        if (series != null) {
            runCatching { library.albumOf(series) }.getOrNull()?.let { return it }
            return runCatching { detailRepo.detail(series) }.getOrNull()?.toEntity(System.currentTimeMillis())
        }
        localAlbum()?.let { return it }
        val detail = runCatching { detailRepo.detail(aid) }.getOrNull() ?: return null
        return detail.toEntity(System.currentTimeMillis()).also { albumCache = it }
    }

    /**
     * 立刻落盘，跳过防抖。
     *
     * ⚠️ **必须走 [appScope] 而不是 `viewModelScope`** —— `onCleared()` 里
     * `viewModelScope` 已经被取消了，用它发起的写入会直接被丢掉，
     * 「翻页后几百毫秒内退出阅读器」的进度就没了。
     */
    fun flushProgress() {
        val index = _pageIndex.value
        val count = _state.value.pages.size
        if (count == 0) return
        appScope.launch {
            runCatching { library.saveProgress(aid, index, count) }
            if (index != lastReportedPage) {
                lastReportedPage = index
                lastReportedAtMs = SystemClock.elapsedRealtime()
                val historyAlbum = historyAlbumForOfficial()
                val chIdx = _state.value.series?.idx ?: 0
                shelf.reportReadMarkIfOfficial(aid, index, album = historyAlbum, readChIdx = chIdx)
            }
        }
    }

    private var lastReportedPage: Int = -1
    private var lastReportedAtMs: Long = 0L

    /** 官方浏览记录里要写的那一条：合集记合集本体，单本记当前作品。 */
    private suspend fun historyAlbumForOfficial(): AlbumEntity? =
        sid?.let { s -> runCatching { shelf.albumOf(s) }.getOrNull() }
            ?: _state.value.album
            ?: localAlbum()
            ?: downloadAlbum()

    private fun reportReadMarkNow(page: Int) {
        lastReportedPage = page
        lastReportedAtMs = SystemClock.elapsedRealtime()
        viewModelScope.launch {
            val historyAlbum = historyAlbumForOfficial()
            val chIdx = _state.value.series?.idx ?: 0
            shelf.reportReadMarkIfOfficial(aid, page, album = historyAlbum, readChIdx = chIdx)
        }
    }

    /** 对齐官方节奏：页码变化 >= 10 页或间隔 >= 30 秒时上报一次 read_mark。 */
    private fun maybeReportReadMark(page: Int) {
        val nowMs = SystemClock.elapsedRealtime()
        val deltaPages = kotlin.math.abs(page - lastReportedPage)
        if (lastReportedPage < 0 || deltaPages >= 10 || nowMs - lastReportedAtMs >= 30_000L) {
            reportReadMarkNow(page)
        }
    }

    override fun onCleared() {
        flushProgress()
        // 交还音量键。忘了这一步的后果是「退出阅读器后音量键仍然不调音量」。
        VolumeKeys.handler = null
        super.onCleared()
    }

    /**
     * 长按页图 → 保存这一张原图到相册的结果。
     *
     * 用一个**局部**的一次性事件流回到页面去发提示（页面调 `LocalNotifier`）——
     * ⚠️ 不新增第二个全局 notice 通道：`SettingsViewModel.notice` 的 KDoc 明写
     * 「全 App 只开一份」。
     */
    private val _export = MutableSharedFlow<PageExport>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val export: SharedFlow<PageExport> = _export

    /**
     * 保存第 [index] 页的原图到系统相册。
     *
     * ⚠️ **走 [appScope]**：用户完全可能点完「保存」立刻返回上一页，`viewModelScope`
     * 会在那一刻被取消。同 [flushProgress] 的理由，也同 `AppNotifier` KDoc 点过的
     * 「点完立刻 onBack()」那一类动作。
     *
     * ⚠️ 工作场合模式的门禁在 [GalleryRepo] 里判 —— 那里是**唯一**的导出入口。
     */
    fun savePageToGallery(index: Int) {
        val rawPage = _state.value.pages.getOrNull(index) ?: return
        val color = aiState.value.colorDataFor(rawPage)
        val page = when (color) {
            is java.io.File -> rawPage.copy(localModel = color)
            is McolorImage -> rawPage.copy(url = color.url, localModel = null)
            else -> rawPage
        }
        val title = _state.value.album?.title.orEmpty()
        appScope.launch {
            val mode = runCatching { settings.workMode.first() }.getOrDefault(WorkMode.OFF)
            _export.emit(gallery.save(page, title, aid, mode, (color as? McolorImage)?.cacheKey))
        }
    }

    companion object {
        fun factory(
            container: AppContainer,
            aid: Long,
            startPage: Int? = null,
            sid: Long? = null,
            cachedOnly: Boolean = false,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                ReaderViewModel(
                    repo = container.readerRepo,
                    detailRepo = container.detailRepo,
                    aiRepo = container.aiRepo,
                    accountRepo = container.accountRepo,
                    library = container.libraryRepo,
                    shelf = container.shelfCoordinator,
                    downloads = container.downloadRepo,
                    gallery = container.galleryRepo,
                    settings = container.settings,
                    appContext = container.appContext,
                    appScope = container.appScope,
                    aid = aid,
                    sid = sid,
                    startPage = startPage,
                    cachedOnly = cachedOnly,
                )
            }
        }
    }
}
