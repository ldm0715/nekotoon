package com.wnacgreader.app.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wnacgreader.app.data.prefs.ReaderMode
import com.wnacgreader.app.data.repo.ReaderPage
import com.wnacgreader.app.ui.common.ErrorBox
import com.wnacgreader.app.ui.common.LoadingBox
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * 左右翻页模式下，左右各提前组合几页。1 足够 —— 再多就是白占内存。
 */
private const val BEYOND_VIEWPORT_PAGES = 1

/**
 * 阅读器。
 *
 * 两种模式（上下滚动 / 左右翻页）**共享同一个页索引**，切换时位置保持。
 *
 * ## 懒加载
 *
 * **不要手写预加载**。`LazyColumn` / `HorizontalPager` 本来就只组合可见项，
 * 而且 Compose 有内置的 LazyLayout 预取：滚动时会在空闲帧提前组合下一项，
 * 那一项的 `AsyncImage` 于是提前发起请求 —— 这就是预加载，且尺寸与真正
 * 显示时**完全一致**，缓存必定命中。
 *
 * 之前手写的那版给 Coil 的请求**没指定尺寸**，Coil 会按**原图尺寸**解码
 * （实测样本 `1813×2560` ≈ 18MB/张 ARGB_8888），预加载 4 张就 ~74MB；
 * 而且尺寸与显示时不一致，缓存也用不上。**那才是「一次加载过多」的根源。**
 *
 * 495 页的长列表靠三件事保证不 OOM：
 * - 只组合可见项，`key` + `contentType` 保证复用
 * - 每页按 `w`/`h` 预分配占位，Coil 拿到精确目标尺寸后做下采样
 * - **不持有任何 Bitmap 引用**，离屏项交给 Coil 回收
 */
@Composable
fun ReaderScreen(
    viewModel: ReaderViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val pageIndex by viewModel.pageIndex.collectAsStateWithLifecycle()

    // 切后台 / 被系统杀掉之前再落一次盘。防抖窗口是 500ms，光靠 onCleared 不够稳。
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) viewModel.flushProgress()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    when {
        // ⚠️ 门禁是 ready 而不是「pages 非空」：页列表与进度**双双**就绪才允许组合
        // ReaderContent，否则 initialIndex 会先落在 0 上，恢复位置失效。
        !state.ready && state.error == null -> LoadingBox(modifier)
        state.error != null -> ErrorBox(state.error!!, onRetry = { viewModel.load() }, modifier = modifier)
        state.pages.isEmpty() -> ErrorBox("没有取到任何页", onRetry = { viewModel.load() }, modifier = modifier)
        else -> ReaderContent(
            state = state,
            pageIndex = pageIndex,
            onPageChanged = viewModel::onPageChanged,
            onToggleMode = viewModel::toggleMode,
            onToggleHighSpeed = { viewModel.setHighSpeed(!state.highSpeed) },
            // 重载是为了换一份新鲜签名，位置要保住
            onReload = { viewModel.load(keepCurrentIndex = true) },
            onBack = onBack,
            modifier = modifier,
        )
    }
}

@Composable
private fun ReaderContent(
    state: ReaderUiState,
    pageIndex: Int,
    onPageChanged: (Int) -> Unit,
    onToggleMode: () -> Unit,
    onToggleHighSpeed: () -> Unit,
    onReload: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var chromeVisible by remember { mutableStateOf(true) }

    // 某一页被放大时锁住外层滚动，否则缩放手势和翻页手势会打架
    var zoomed by remember { mutableStateOf(false) }
    LaunchedEffect(pageIndex) { zoomed = false }

    val pages = state.pages

    Box(modifier.fillMaxSize().background(Color.Black)) {
        when (state.mode) {
            ReaderMode.VERTICAL -> VerticalReader(
                pages = pages,
                highSpeed = state.highSpeed,
                initialIndex = pageIndex,
                scrollEnabled = !zoomed,
                onPageChanged = onPageChanged,
                onToggleChrome = { chromeVisible = !chromeVisible },
                onZoomChanged = { zoomed = it },
                onReload = onReload,
            )

            ReaderMode.HORIZONTAL -> HorizontalReader(
                pages = pages,
                highSpeed = state.highSpeed,
                initialIndex = pageIndex,
                scrollEnabled = !zoomed,
                onPageChanged = onPageChanged,
                onToggleChrome = { chromeVisible = !chromeVisible },
                onZoomChanged = { zoomed = it },
                onReload = onReload,
            )
        }

        if (chromeVisible) {
            ReaderChrome(
                pageIndex = pageIndex,
                total = pages.size,
                highSpeed = state.highSpeed,
                offline = state.source == PageSource.LOCAL,
                onSeek = onPageChanged,
                onToggleHighSpeed = onToggleHighSpeed,
                onToggleMode = onToggleMode,
                onBack = onBack,
                modifier = Modifier.align(Alignment.TopCenter),
            )
        }
    }
}

@Composable
private fun VerticalReader(
    pages: List<ReaderPage>,
    highSpeed: Boolean,
    initialIndex: Int,
    scrollEnabled: Boolean,
    onPageChanged: (Int) -> Unit,
    onToggleChrome: () -> Unit,
    onZoomChanged: (Boolean) -> Unit,
    onReload: () -> Unit,
) {
    // initialIndex 只在首次组合时生效 —— 正好是切模式重建列表时需要的语义。
    // ⚠️ 这里**必须**自己夹紧：LazyListState 不像 PagerState 那样会纠正越界初值，
    // 传一个 > lastIndex 的索引会得到一片空白。
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = initialIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0)),
    )

    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect(onPageChanged)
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
                // 上下滚动模式下翻页靠滚动，左右两侧点击不翻页
                onClickLeft = {},
                onClickRight = {},
                onClickCenter = onToggleChrome,
                onZoomChanged = onZoomChanged,
                onReload = onReload,
            )
        }
    }
}

@Composable
private fun HorizontalReader(
    pages: List<ReaderPage>,
    highSpeed: Boolean,
    initialIndex: Int,
    scrollEnabled: Boolean,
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
            onClickLeft = { pagerState.step(scope, -1, pages.lastIndex) },
            onClickRight = { pagerState.step(scope, +1, pages.lastIndex) },
            onClickCenter = onToggleChrome,
            onZoomChanged = onZoomChanged,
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

@Composable
private fun ReaderChrome(
    pageIndex: Int,
    total: Int,
    highSpeed: Boolean,
    /** 本地已下载完整，完全离线在读 */
    offline: Boolean,
    onSeek: (Int) -> Unit,
    onToggleHighSpeed: () -> Unit,
    onToggleMode: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 阅读器本身的底是纯黑（看图为主），只有顶部控制条用主题卡片色
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f),
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                }
                Text(
                    text = if (offline) "${pageIndex + 1} / $total · 离线" else "${pageIndex + 1} / $total",
                    style = MaterialTheme.typography.labelLarge,
                )
                Row {
                    TextButton(onClick = onToggleHighSpeed) {
                        Text(
                            text = "高速",
                            color = if (highSpeed) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    TextButton(onClick = onToggleMode) { Text("模式") }
                }
            }
            if (total > 1) {
                Slider(
                    value = pageIndex.toFloat(),
                    onValueChange = { onSeek(it.toInt().coerceIn(0, total - 1)) },
                    valueRange = 0f..(total - 1).toFloat(),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                )
            }
        }
    }
}
