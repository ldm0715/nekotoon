package com.wnacgreader.app.ui.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import coil3.compose.LocalPlatformContext
import coil3.imageLoader
import coil3.size.Size
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wnacgreader.app.data.prefs.ImageAdjust
import com.wnacgreader.app.data.prefs.ReaderMode
import com.wnacgreader.app.data.repo.ReaderPage
import com.wnacgreader.app.ui.common.ErrorBox
import com.wnacgreader.app.ui.common.FavoriteGroupPickerSheet
import com.wnacgreader.app.ui.common.LoadingBox
import com.wnacgreader.app.ui.common.LocalWorkMode
import com.wnacgreader.app.ui.common.buildWorkSafeRequest
import com.wnacgreader.app.ui.common.imagesSuppressed
import com.wnacgreader.app.ui.theme.Motion
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * 左右翻页模式下，左右各提前组合几页。1 足够 —— 再多就是白占内存。
 */
private const val BEYOND_VIEWPORT_PAGES = 1

/**
 * 上下滚动模式往后预热的页数。2 页 × 按显示尺寸解码 ≈ 20MB，一次正常翻页的
 * 间隔（秒级）足够网络把它取完 —— 再多就是白占内存与带宽。
 */
private const val PREFETCH_PAGES_AHEAD = 2

/**
 * 阅读器。
 *
 * 三种模式（上下滚动 / 单页 / 双页）**共享同一个页索引**，切换时位置保持。
 *
 * ## 懒加载与预热
 *
 * `LazyColumn` / `HorizontalPager` 只组合可见项，**组合即发起请求**，且 Coil 拿到的
 * 尺寸与真正显示时完全一致（走的是同一条请求路径），缓存必定命中。
 * 之前手写的那版给 Coil 的请求**没指定尺寸**，Coil 会按**原图尺寸**解码
 * （实测样本 `1813×2560` ≈ 18MB/张 ARGB_8888），预加载 4 张就 ~74MB；
 * 而且尺寸与显示时不一致，缓存也用不上。**那才是「一次加载过多」的根源。**
 *
 * 2026-09-19 的实测（`docs/changes/reader-prefetch-and-jank-monitor.md`）在此基础上
 * 补了**有界预热**：快速翻页时页图请求实际是串行的（一张 120~300ms），供给追不上
 * 翻页速度，每一页落地都是「刚加载出来」。所以上下滚动模式现在预热**后面 2 页**，
 * 用 [com.wnacgreader.app.ui.common.buildWorkSafeRequest] 按显示尺寸构造与真实
 * 显示**等价**的请求 —— 结果直接命中内存缓存，滚到位时秒出图。
 *
 * 495 页的长列表仍然靠三件事保证不 OOM：
 * - 只组合可见项，`key` + `contentType` 保证复用
 * - 每页按 `w`/`h` 预分配占位，Coil 拿到精确目标尺寸后做下采样
 * - 预热是**定长有界**的（2 页 × 按显示尺寸 ≈ 20MB），不是当年那种按原图解码的
 *   「预加载 4 张 ~74MB」；再往上有 [com.wnacgreader.app.di.AppContainer] 的内存缓存上限兜底
 */
@Composable
fun ReaderScreen(
    viewModel: ReaderViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val pageIndex by viewModel.pageIndex.collectAsStateWithLifecycle()
    val seek by viewModel.seek.collectAsStateWithLifecycle()
    var groupPickerOpen by remember { mutableStateOf(false) }

    // 切后台 / 被系统杀掉之前再落一次盘。防抖窗口是 500ms，光靠 onCleared 不够稳。
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) viewModel.flushProgress()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // ⚠️ **黑底必须在门禁之外，这是「闪一下上一屏」的根治点。**
    //
    // 路由那边是 `ReaderEnter = EnterTransition.None`，它成立的**前提是这个路由
    // 第一帧就不透明** —— 否则 NavHost 下面那层（tab 层的 pager，恒常驻、不参与
    // 任何转场）会原样露出来，看起来就是「点进阅读器却回到了上一个 tab + 一个转圈」。
    //
    // 黑底原来住在 `ReaderContent` 里，而 `ReaderContent` 在 `ready` 之后才组合 ——
    // 于是从点击到页列表拉回来这一两秒里，整层是个**透明的洞**。
    // 两处 KDoc（`AppNav` 的 `ReaderEnter`、下面 `ReaderContent` 的进场动画）当时
    // 都把"第一帧就已经是纯黑"写成了既成事实，其实并没有。
    //
    // 现在黑底无条件铺在最外面：第一帧就到位，`LoadingBox` 的转圈和错误态都坐在它
    // 上面，内容出来之后再在它上面做缩放 + 淡入。
    Box(modifier.fillMaxSize().background(Color.Black)) {
        when {
            // ⚠️ 门禁是 ready 而不是「pages 非空」：页列表与进度**双双**就绪才允许组合
            // ReaderContent，否则 initialIndex 会先落在 0 上，恢复位置失效。
            !state.ready && state.error == null -> LoadingBox()
            state.error != null -> ErrorBox(state.error!!, onRetry = { viewModel.load() })
            state.pages.isEmpty() -> ErrorBox("没有取到任何页", onRetry = { viewModel.load() })
            else -> ReaderContent(
                state = state,
                pageIndex = pageIndex,
                seek = seek,
                onPageChanged = viewModel::onPageChanged,
                onSeek = viewModel::seekTo,
                onModeChange = viewModel::setMode,
                onToggleHighSpeed = { viewModel.setHighSpeed(!state.highSpeed) },
                onToggleZoom = viewModel::setZoomEnabled,
                onPreviewAdjust = viewModel::previewImageAdjust,
                onCommitAdjust = viewModel::commitImageAdjust,
                onToggleFavorite = viewModel::toggleFavorite,
                onLongClickFavorite = { groupPickerOpen = true },
                onAddDownload = viewModel::addToQueue,
                onRemoveDownload = viewModel::removeFromQueue,
                // 重载是为了换一份新鲜签名，位置要保住
                onReload = { viewModel.load(keepCurrentIndex = true) },
                onBack = onBack,
            )
        }
    }

    if (groupPickerOpen) {
        FavoriteGroupPickerSheet(
            groups = state.groups,
            checked = state.memberGroupIds,
            favorited = state.favorite,
            onDismiss = { groupPickerOpen = false },
            onConfirm = { ids, newNames ->
                viewModel.setGroups(ids, newNames)
                groupPickerOpen = false
            },
        )
    }
}

@Composable
private fun ReaderContent(
    state: ReaderUiState,
    pageIndex: Int,
    seek: SeekRequest?,
    onPageChanged: (Int) -> Unit,
    onSeek: (Int) -> Unit,
    onModeChange: (ReaderMode) -> Unit,
    onToggleHighSpeed: () -> Unit,
    onToggleZoom: (Boolean) -> Unit,
    onPreviewAdjust: (ImageAdjust) -> Unit,
    onCommitAdjust: () -> Unit,
    onToggleFavorite: () -> Unit,
    onLongClickFavorite: () -> Unit,
    onAddDownload: () -> Unit,
    onRemoveDownload: () -> Unit,
    onReload: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var chromeVisible by remember { mutableStateOf(true) }
    var showAdjust by remember { mutableStateOf(false) }

    // 某一页被放大时锁住外层滚动，否则缩放手势和翻页手势会打架
    var zoomed by remember { mutableStateOf(false) }
    LaunchedEffect(pageIndex) { zoomed = false }

    // ⚠️ 关掉缩放的瞬间必须把外层锁也解开。`zoomed` 只由 `onZoomChanged` 写，
    // 而关掉开关之后那一层压根不挂手势，就再也没有人来把它改回 false 了 ——
    // 留在 true 就是「滚动被永久锁死」。
    LaunchedEffect(state.zoomEnabled) { if (!state.zoomEnabled) zoomed = false }

    // ⚠️ 切模式也必须解锁。真正的缩放状态在各 item 自己的 `remember { ZoomState() }`
    // 里，模式一换整棵 item 子树重建、缩放清零，但 `pageIndex` 不变 ——
    // 上面那个 effect 不会重跑，`zoomed = true` 会原样带进新模式：
    // 页面明明是未缩放的，滚动 / 翻页却永久关着。
    LaunchedEffect(state.mode) { zoomed = false }

    // 画面调节的滤镜。**必须按 adjust 缓存** —— 每帧新建一个
    // ColorMatrixColorFilter 会让 Coil 认为绘制参数变了而反复失效重绘。
    val colorFilter = remember(state.imageAdjust) { state.imageAdjust.toColorFilter() }

    val pages = state.pages

    /**
     * 进场动画：**黑底瞬时铺满，内容自己缩放 + 淡入**。
     *
     * ## 为什么不整页淡入 ★
     *
     * 阅读器下面压着的是 **tab 层**，而 tab 层不在 NavHost 里、**不参与任何转场** ——
     * 它是原地不动的。所以「整页从 0 淡入」就等于：头 100ms 里上一屏 **100% 原样**
     * 露在底下。从「浏览记录」「已缓存」直接点进来时最明显，因为下面就是那个列表。
     *
     * 一度用「把淡入起点抬到 `initialAlpha = 0.85`」来盖住它 —— 那等于没有动画，
     * 点进去就是「啪」一下全黑。
     *
     * 正解是分工：**黑底不淡入**（路由那边 `enterTransition = None`，而且
     * `ReaderScreen` 最外层**无条件**铺了一层纯黑，所以第一帧就已经是黑的，
     * 不可能闪过上一屏），**动效交给内容**（0.94 → 1.0 缩放 + 淡入）。
     * 读起来是「画面沉入黑底」。
     *
     * ⚠️ 这层 `ReaderContent` 里的黑底是**第二道**，不是第一道 —— 真正保证
     * 「第一帧就黑」的是 `ReaderScreen` 门禁**外面**那层。这里留着是为了
     * `ReaderContent` 单独拿出来时也是自洽的。
     * **别把外面那层挪走**，见 `ReaderScreen` 里那段注释。
     *
     * 用两个 `animateFloatAsState` 而不是一个：缩放要弹簧（`Motion.Floor`），
     * 透明度不能用弹簧 —— 过冲会让 alpha 越过 1。
     */
    var arrived by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { arrived = true }

    val enterScale by animateFloatAsState(
        targetValue = if (arrived) 1f else 0.94f,
        animationSpec = Motion.Floor,
        label = "reader-enter-scale",
    )
    val enterAlpha by animateFloatAsState(
        targetValue = if (arrived) 1f else 0f,
        animationSpec = Motion.fade(Motion.Duration.Medium),
        label = "reader-enter-alpha",
    )

    Box(modifier.fillMaxSize().background(Color.Black)) {
        // ⚠️ 缩放只包**内容**，不包下面的控制层 —— 顶栏和底部面板跟着一起缩会显得
        // 整页在晃，而它们是「贴在屏幕边上」的东西。
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                scaleX = enterScale
                scaleY = enterScale
                alpha = enterAlpha
                // ⚠️ 默认的 `Auto` 策略在 alpha < 1 时会给**整屏**开一个离屏缓冲，
                // 而这一层底下压着的正是阅读器的整个列表 —— 那笔开销恰好撞在列表
                // 首次 measure/layout + 首批解码的那几帧上，也就是「进阅读器那一下」。
                // `ModulateAlpha` 改成逐绘制指令乘 alpha，省掉那块缓冲。
                //
                // 能这么换的前提是**内容互不重叠**：阅读器一屏就是一张（双页模式下是
                // 并排两张）页图，不存在重叠处叠色的问题。观感与之前完全一致。
                compositingStrategy = CompositingStrategy.ModulateAlpha
            },
        ) {
            when (state.mode) {
                ReaderMode.VERTICAL -> VerticalReader(
                    pages = pages,
                    highSpeed = state.highSpeed,
                    initialIndex = pageIndex,
                    seek = seek,
                    colorFilter = colorFilter,
                    scrollEnabled = !zoomed,
                    zoomEnabled = state.zoomEnabled,
                    onPageChanged = onPageChanged,
                    onToggleChrome = { chromeVisible = !chromeVisible },
                    onZoomChanged = { zoomed = it },
                    onReload = onReload,
                )

                ReaderMode.SINGLE -> PagedReader(
                    pages = pages,
                    highSpeed = state.highSpeed,
                    initialIndex = pageIndex,
                    seek = seek,
                    colorFilter = colorFilter,
                    scrollEnabled = !zoomed,
                    zoomEnabled = state.zoomEnabled,
                    onPageChanged = onPageChanged,
                    onToggleChrome = { chromeVisible = !chromeVisible },
                    onZoomChanged = { zoomed = it },
                    onReload = onReload,
                )

                ReaderMode.DOUBLE -> DoubleReader(
                    pages = pages,
                    highSpeed = state.highSpeed,
                    initialIndex = pageIndex,
                    seek = seek,
                    colorFilter = colorFilter,
                    scrollEnabled = !zoomed,
                    zoomEnabled = state.zoomEnabled,
                    onPageChanged = onPageChanged,
                    onToggleChrome = { chromeVisible = !chromeVisible },
                    onZoomChanged = { zoomed = it },
                    onReload = onReload,
                )
            }
        }

        // 顶栏 / 底栏的进出。
        //
        // 以前是 `if (chromeVisible) { ... }` 硬切 —— 点一下中间，"啪"地整条消失，
        // 很硬。现在**从哪来回哪去**：顶栏从上边滑出去、底栏往下边滑出去，
        // 进场走反方向。
        //
        // 位移用 `Motion.pageOffset`、透明度用 `Motion.fade()` —— 和页面转场同一对
        // 规格。`Motion` 的类注释要求这两者节奏一致，一个弹簧一个曲线会让动画
        // "上半身和下半身不同步"。
        AnimatedVisibility(
            visible = chromeVisible,
            enter = slideInVertically(Motion.pageOffset) { -it } + fadeIn(Motion.fade()),
            exit = slideOutVertically(Motion.pageOffset) { -it } + fadeOut(Motion.fade()),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            ReaderTopBar(
                title = state.album?.title.orEmpty(),
                albumId = state.album?.aid ?: 0L,
                favorite = state.favorite,
                download = state.download,
                pageCount = pages.size,
                onBack = onBack,
                onToggleFavorite = onToggleFavorite,
                onLongClickFavorite = onLongClickFavorite,
                onAddDownload = onAddDownload,
                onRemoveDownload = onRemoveDownload,
            )
        }

        AnimatedVisibility(
            visible = chromeVisible,
            enter = slideInVertically(Motion.pageOffset) { it } + fadeIn(Motion.fade()),
            exit = slideOutVertically(Motion.pageOffset) { it } + fadeOut(Motion.fade()),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            ReaderBottomPanel(
                pageIndex = pageIndex,
                total = pages.size,
                offline = state.source == PageSource.LOCAL,
                mode = state.mode,
                highSpeed = state.highSpeed,
                onSeek = onSeek,
                onModeChange = onModeChange,
                onToggleHighSpeed = onToggleHighSpeed,
                onToggleZoom = { onToggleZoom(!state.zoomEnabled) },
                zoomEnabled = state.zoomEnabled,
                onOpenAdjust = { showAdjust = true },
            )
        }
    }

    if (showAdjust) {
        ImageAdjustSheet(
            adjust = state.imageAdjust,
            onPreview = onPreviewAdjust,
            onCommit = onCommitAdjust,
            onDismiss = { showAdjust = false },
        )
    }
}

/**
 * 上下连续滚动。
 *
 * ⚠️ `initialIndex` 自己夹紧：`LazyListState` 不像 `PagerState` 那样会纠正越界初值，
 * 传一个 > lastIndex 的索引会得到一片空白。
 *
 * ## 后两页预热
 *
 * 实测（见 `reader-prefetch-and-jank-monitor.md`）：这个模式下页图请求是**串行**的
 * —— 下一页要等上一页回来才开始拉，快速翻页时供给永远追不上，每一页落地都是
 * 「刚加载出来」，这正是「翻页因为加载而卡顿」的体感来源。左右翻页 / 双页模式没这个
 * 问题（`beyondViewportPageCount = 1` 已经在组合层面提前了一页）。
 *
 * 预热的请求必须与 [ZoomablePage] 真正显示时的请求**等价**
 * （同一条 [buildWorkSafeRequest]、同样的磁盘 key、extras，以及**同样的解码尺寸**），
 * 否则内存缓存按 `(data, size, extras)` 找不到条目，白预热。解码尺寸按
 * 「屏宽 × 页面宽高比」算 —— `ZoomablePage` 的占位正是 `fillMaxWidth + aspectRatio`，
 * Coil 在组件里解析出的约束尺寸就是这两个数。
 *
 * ⚠️ **定长有界**：只往后看 2 页、按显示尺寸解码。当年「不要手写预加载」否掉的是
 * 没指定尺寸的那版（按原图解码，一张 ~18MB），不是「预加载」这个动作本身。
 */
@Composable
private fun VerticalReader(
    pages: List<ReaderPage>,
    highSpeed: Boolean,
    initialIndex: Int,
    seek: SeekRequest?,
    colorFilter: ColorFilter?,
    scrollEnabled: Boolean,
    /** 是否允许手势缩放。`false` 时 `ZoomablePage` 那层不挂手势，只剩滚动 / 翻页。 */
    zoomEnabled: Boolean,
    onPageChanged: (Int) -> Unit,
    onToggleChrome: () -> Unit,
    onZoomChanged: (Boolean) -> Unit,
    onReload: () -> Unit,
) {
    // initialIndex 只在首次组合时生效 —— 正好是切模式重建列表时需要的语义。
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = initialIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0)),
    )

    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect(onPageChanged)
    }
    LaunchedEffect(listState, seek?.id) {
        val target = seek?.pageIndex ?: return@LaunchedEffect
        // 纵向列表用**瞬移**：跨几百项做一个滚动动画既慢又没意义
        listState.scrollToItem(target.coerceIn(0, (pages.size - 1).coerceAtLeast(0)))
    }

    // 后两页预热，见本函数 KDoc。
    //
    // ⚠️ `screenWidthPx` 必须在这里取（组合期），不能放进 `snapshotFlow` 的循环里
    // 现算 —— 那样每次滚动都要过一遍 density。它只在转屏 / 分屏时变，用
    // `LaunchedEffect` 的 key 兜住：key 变了整个 effect 重启，值重新取。
    val workMode = LocalWorkMode.current
    val context = LocalPlatformContext.current
    val imageLoader = context.imageLoader
    val screenWidthPx = with(LocalDensity.current) {
        LocalConfiguration.current.screenWidthDp.dp.toPx()
    }.toInt()
    // 已预热集合：snapshotFlow 在滚动中连续发值，没有它同一页会被反复 enqueue。
    // key 与上面的 effect 一致 —— 换书 / 换画质 / 换工作模式时整个作废重来。
    val prefetched = remember(pages, highSpeed, workMode) { mutableSetOf<Int>() }
    LaunchedEffect(pages, highSpeed, workMode) {
        snapshotFlow { listState.firstVisibleItemIndex }
            .collect { first ->
                if (imagesSuppressed(workMode)) return@collect
                val last = minOf(first + PREFETCH_PAGES_AHEAD, pages.lastIndex)
                for (index in (first + 1)..last) {
                    if (index in prefetched) continue
                    val page = pages[index]
                    prefetched += index
                    // 本地页解码是瞬时磁盘读，预热只会白占一份内存缓存
                    if (page.localFile != null) continue
                    val request = buildWorkSafeRequest(
                        context = context,
                        data = page.dataFor(highSpeed),
                        mode = workMode,
                        size = Size(screenWidthPx, prefetchHeightPx(page, screenWidthPx)),
                    ) ?: continue
                    imageLoader.enqueue(request)
                }
            }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        userScrollEnabled = scrollEnabled,
    ) {
        items(
            items = pages,
            key = { it.index },
            contentType = { "page" },
        ) { page ->
            val zoom = remember { ZoomState() }
            ZoomablePage(
                page = page,
                highSpeed = highSpeed,
                zoom = zoom,
                colorFilter = colorFilter,
                // 上下滚动模式下翻页靠滚动，左右两侧点击不翻页
                onClickLeft = {},
                onClickRight = {},
                onClickCenter = onToggleChrome,
                onZoomChanged = onZoomChanged,
            zoomEnabled = zoomEnabled,
                onReload = onReload,
            )
        }
    }
}

/**
 * 预热解码的目标高。与 `ZoomablePage` 的 `aspectRatio` 占位同一套宽高比
 * （页面缺 `w`/`h` 时同样回落 `0.72f`）—— 两边对不上，内存缓存就不认。
 */
private fun prefetchHeightPx(page: ReaderPage, widthPx: Int): Int {
    val aspect = if (page.width > 0 && page.height > 0) {
        page.width.toFloat() / page.height.toFloat()
    } else {
        0.72f
    }
    return (widthPx / aspect).toInt()
}

/** 左右翻页，一屏一页。 */
@Composable
private fun PagedReader(
    pages: List<ReaderPage>,
    highSpeed: Boolean,
    initialIndex: Int,
    seek: SeekRequest?,
    colorFilter: ColorFilter?,
    scrollEnabled: Boolean,
    /** 是否允许手势缩放。`false` 时 `ZoomablePage` 那层不挂手势，只剩滚动 / 翻页。 */
    zoomEnabled: Boolean,
    onPageChanged: (Int) -> Unit,
    onToggleChrome: () -> Unit,
    onZoomChanged: (Boolean) -> Unit,
    onReload: () -> Unit,
) {
    val pagerState = rememberPagerState(
        initialPage = initialIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0)),
        pageCount = { pages.size },
    )
    val scope = rememberCoroutineScope()

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .collect(onPageChanged)
    }
    LaunchedEffect(pagerState, seek?.id) {
        val target = seek?.pageIndex ?: return@LaunchedEffect
        pagerState.animateScrollToPage(target.coerceIn(0, (pages.size - 1).coerceAtLeast(0)))
    }

    HorizontalPager(
        state = pagerState,
        modifier = Modifier.fillMaxSize(),
        userScrollEnabled = scrollEnabled,
        // 提前组合相邻页 —— 那一页的 AsyncImage 会提前发起请求，
        // 且尺寸与真正显示时一致（走的是同一条请求路径），等于预加载且不浪费
        beyondViewportPageCount = BEYOND_VIEWPORT_PAGES,
    ) { index ->
        val page = pages[index]
        val zoom = remember { ZoomState() }
        ZoomablePage(
            page = page,
            highSpeed = highSpeed,
            zoom = zoom,
            fillHeight = true,
            colorFilter = colorFilter,
            onClickLeft = { pagerState.step(scope, -1, pages.lastIndex) },
            onClickRight = { pagerState.step(scope, +1, pages.lastIndex) },
            onClickCenter = onToggleChrome,
            onZoomChanged = onZoomChanged,
            zoomEnabled = zoomEnabled,
            onReload = onReload,
        )
    }
}

/**
 * 双页：一屏并排两页，**首屏独占**（第 1 页单独一屏，之后 2-3、4-5…）。
 *
 * ⚠️ `pageIndex` 依然是**页下标**，跨页号只在这一层换算。翻页时回报
 * [firstPageOfSpread]，所以从双页切到单页会落在刚才那屏的**左半页**上，
 * 而不是跳到别的页。换算本身在 `PageSpread.kt`（纯函数，有单测）。
 */
@Composable
private fun DoubleReader(
    pages: List<ReaderPage>,
    highSpeed: Boolean,
    initialIndex: Int,
    seek: SeekRequest?,
    colorFilter: ColorFilter?,
    scrollEnabled: Boolean,
    /** 是否允许手势缩放。`false` 时 `ZoomablePage` 那层不挂手势，只剩滚动 / 翻页。 */
    zoomEnabled: Boolean,
    onPageChanged: (Int) -> Unit,
    onToggleChrome: () -> Unit,
    onZoomChanged: (Boolean) -> Unit,
    onReload: () -> Unit,
) {
    val spreads = spreadCount(pages.size)
    val pagerState = rememberPagerState(
        initialPage = spreadOf(initialIndex).coerceIn(0, (spreads - 1).coerceAtLeast(0)),
        pageCount = { spreads },
    )
    val scope = rememberCoroutineScope()

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .collect { spread -> onPageChanged(firstPageOfSpread(spread)) }
    }
    LaunchedEffect(pagerState, seek?.id) {
        val target = seek?.pageIndex ?: return@LaunchedEffect
        pagerState.animateScrollToPage(spreadOf(target).coerceIn(0, (spreads - 1).coerceAtLeast(0)))
    }

    HorizontalPager(
        state = pagerState,
        modifier = Modifier.fillMaxSize(),
        userScrollEnabled = scrollEnabled,
        beyondViewportPageCount = BEYOND_VIEWPORT_PAGES,
    ) { spread ->
        val left = pages[firstPageOfSpread(spread)]
        val right = secondPageOfSpread(spread, pages.size)?.let { pages[it] }
        // 整个跨页共用一个 ZoomState —— 两页各自缩放的话，放大后夹取范围按半屏算，会错位
        val zoom = remember { ZoomState() }
        ZoomableSpread(
            left = left,
            right = right,
            highSpeed = highSpeed,
            zoom = zoom,
            colorFilter = colorFilter,
            onClickLeft = { pagerState.step(scope, -1, spreads - 1) },
            onClickRight = { pagerState.step(scope, +1, spreads - 1) },
            onClickCenter = onToggleChrome,
            onZoomChanged = onZoomChanged,
            zoomEnabled = zoomEnabled,
            onReload = onReload,
        )
    }
}

/** 左右点击区域翻页；越界就不动。 */
private fun PagerState.step(
    scope: kotlinx.coroutines.CoroutineScope,
    delta: Int,
    lastIndex: Int,
) {
    val target = currentPage + delta
    if (target in 0..lastIndex) scope.launch { animateScrollToPage(target) }
}
