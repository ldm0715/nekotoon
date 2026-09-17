package com.wnacgreader.app.ui.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.wnacgreader.app.data.prefs.ReaderMode
import com.wnacgreader.app.data.prefs.SettingsStore
import com.wnacgreader.app.data.repo.DownloadRepo
import com.wnacgreader.app.data.repo.LibraryRepo
import com.wnacgreader.app.data.repo.ReaderPage
import com.wnacgreader.app.data.repo.ReaderRepo
import com.wnacgreader.app.di.AppContainer
import com.wnacgreader.app.ui.common.friendlyMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 翻页后多久落盘。太短会疯狂写库，太长则退出时容易丢。配合 `flushProgress()` 兜底。 */
private const val PROGRESS_SAVE_DEBOUNCE_MS = 500L

/** 这一本的页图从哪来。 */
enum class PageSource {
    /** 联网读。图片 URL 带 `verify`，每次进来都要重拉。 */
    NETWORK,

    /** 本地已下载完整，**一个网络请求都不发**。 */
    LOCAL,
}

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
    val error: String? = null,
    val source: PageSource = PageSource.NETWORK,
    val mode: ReaderMode = ReaderMode.VERTICAL,
    /** 高速模式：用 `lq` 低画质图代替原图 */
    val highSpeed: Boolean = false,
)

class ReaderViewModel(
    private val repo: ReaderRepo,
    private val library: LibraryRepo,
    private val downloads: DownloadRepo,
    private val settings: SettingsStore,
    /** 不随 VM 销毁的作用域，见 [flushProgress] */
    private val appScope: CoroutineScope,
    private val aid: Long,
    /**
     * 目标页下标（从 0 起）。从详情页预览缩略图点进来时带 ——
     * 那时用户要看的就是这一页，不该被阅读进度拽回上次的位置。
     *
     * **只用一次**：见 [load] 里消费它的地方。之后「重新加载整本」应当停在
     * 当前位置，而不是又跳回起始页。
     */
    startPage: Int? = null,
) : ViewModel() {

    /** [startPage] 的一次性副本。初值用完之后置空。 */
    private var pendingStartPage: Int? = startPage

    private val _state = MutableStateFlow(ReaderUiState())
    val state: StateFlow<ReaderUiState> = _state.asStateFlow()

    /**
     * 当前页索引。**两种阅读模式共用同一个值** —— 切换模式时位置才能保持。
     * 这个值不放在 [ReaderUiState] 里，因为翻页时不该触发整个列表重组。
     */
    private val _pageIndex = MutableStateFlow(0)
    val pageIndex: StateFlow<Int> = _pageIndex.asStateFlow()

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
        viewModelScope.launch {
            _state.update { it.copy(
                mode = settings.readerMode.first(),
                highSpeed = settings.highSpeed.first(),
            ) }
        }
        viewModelScope.launch {
            progressSink
                .debounce(PROGRESS_SAVE_DEBOUNCE_MS)
                .distinctUntilChanged()
                .collect { index ->
                    val count = _state.value.pages.size
                    if (count > 0) runCatching { library.saveProgress(aid, index, count) }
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
            val local = runCatching { downloads.localPagesOrNull(aid) }
                .getOrNull()
            val loaded: Pair<List<ReaderPage>, PageSource> = if (local != null) {
                local to PageSource.LOCAL
            } else {
                val remote = runCatching { downloads.overlayLocal(aid, repo.pages(aid)) }
                    .onFailure { e ->
                        _state.update { s -> s.copy(loading = false, error = e.friendlyMessage()) }
                    }
                    .getOrNull()
                    ?: return@launch
                remote to PageSource.NETWORK
            }

            val (pages, source) = loaded
            // 少数作品 API 会返回 `pages: []` 而 code 仍是 0。不显式处理的话
            // ready 永远为 false，界面会卡在转圈上。
            if (pages.isEmpty()) {
                _state.update { it.copy(loading = false, error = "这个作品没有页图") }
                return@launch
            }

            val restored = when {
                // 重载：用重载前的下标，夹到新列表范围内
                keepCurrentIndex && carriedCount > 0 -> carriedIndex
                // 从预览缩略图指定了目标页：优先级高于进度，且**只生效一次**
                pendingStartPage != null -> pendingStartPage!!.also { pendingStartPage = null }
                else -> runCatching { library.progressOf(aid) }.getOrNull()?.pageIndex ?: 0
            }
            // ⚠️ 必须在这里夹紧。VerticalReader 的 rememberLazyListState **不做越界纠正**，
            // 传一个 > lastIndex 的初值会得到一片空白（HorizontalPager 有 coerce，两者不一致）。
            // 作品被重新上传、页数变少时就会撞上这个。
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

            // 补一条进度行（「继续阅读」要 JOIN 它），不覆盖刚恢复出来的值
            runCatching { library.recordRead(aid, meta = null, pageCount = pages.size) }
        }
    }

    fun setMode(mode: ReaderMode) {
        _state.update { it.copy(mode = mode) }
        viewModelScope.launch { settings.setReaderMode(mode) }
    }

    fun toggleMode() {
        setMode(
            if (_state.value.mode == ReaderMode.VERTICAL) ReaderMode.HORIZONTAL else ReaderMode.VERTICAL,
        )
    }

    fun setHighSpeed(enabled: Boolean) {
        _state.update { it.copy(highSpeed = enabled) }
        viewModelScope.launch { settings.setHighSpeed(enabled) }
    }

    fun onPageChanged(index: Int) {
        // 挡住 pager 复位期与越界值
        if (index !in _state.value.pages.indices) return
        _pageIndex.value = index
        progressSink.tryEmit(index)
    }

    fun goTo(index: Int) = onPageChanged(index)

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
        appScope.launch { runCatching { library.saveProgress(aid, index, count) } }
    }

    override fun onCleared() {
        flushProgress()
        super.onCleared()
    }

    companion object {
        fun factory(
            container: AppContainer,
            aid: Long,
            startPage: Int? = null,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                ReaderViewModel(
                    repo = container.readerRepo,
                    library = container.libraryRepo,
                    downloads = container.downloadRepo,
                    settings = container.settings,
                    appScope = container.appScope,
                    aid = aid,
                    startPage = startPage,
                )
            }
        }
    }
}
