package com.nekotoon.app.ui.nav

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import com.nekotoon.app.di.AppContainer
import com.nekotoon.app.ui.common.LocalBottomBarOverlap
import com.nekotoon.app.ui.common.LocalSelectedAlbum
import com.nekotoon.app.ui.common.LocalWorkMode
import com.nekotoon.app.ui.detail.DetailScreen
import com.nekotoon.app.ui.detail.DetailViewModel
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.supportsTwoPanes
import com.nekotoon.app.ui.theme.tabletLayout
import kotlin.math.roundToInt

/** 每次从推荐进入都是独立的一页，即使再次访问同一本书。 */
internal class AlbumPaneEntry(val aid: Long, val key: Long) : ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()
}

/** 左栏选择决定根页面，右栏推荐逐级进入。仅保存编号，详情由各自的 ViewModel 持有。 */
internal class AlbumPaneState(private val saved: SavedStateHandle) : ViewModel() {
    private val restoredKeys = saved.get<LongArray>("keys")
    private var path by mutableStateOf(
        saved.get<LongArray>("path")?.mapIndexed { index, aid ->
            AlbumPaneEntry(aid, restoredKeys?.getOrNull(index) ?: index.toLong())
        }.orEmpty(),
    )
    private var sequence = path.lastOrNull()?.key ?: 0L
    private var exiting by mutableStateOf<AlbumPaneEntry?>(null)
    private var expandedDepth by mutableStateOf(saved.get<Int>("expandedDepth") ?: 0)

    val aid get() = path.lastOrNull()?.aid
    val anchorAid get() = path.firstOrNull()?.aid
    val displayedEntry get() = path.lastOrNull() ?: exiting
    val displayedAid get() = displayedEntry?.aid
    val expanded get() = expandedDepth > 0
    val retainedKeys get() = path.map { it.key } + listOfNotNull(exiting?.key)

    private fun updatePath(entries: List<AlbumPaneEntry>) {
        path = entries
        saved["path"] = entries.map { it.aid }.toLongArray()
        saved["keys"] = entries.map { it.key }.toLongArray()
    }

    fun select(value: Long?) {
        if (value == null) {
            if (path.isEmpty()) return
            exiting = path.last()
            path.dropLast(1).forEach { it.viewModelStore.clear() }
            updatePath(emptyList())
            expand(false)
            return
        }
        if (value == anchorAid) {
            path.drop(1).forEach { it.viewModelStore.clear() }
            updatePath(path.take(1))
        } else {
            path.forEach { it.viewModelStore.clear() }
            val previous = exiting
            val root = if (previous?.aid == value) previous else {
                previous?.viewModelStore?.clear()
                AlbumPaneEntry(value, ++sequence)
            }
            exiting = null
            updatePath(listOf(root))
        }
        expand(false)
    }

    fun openRecommendation(value: Long) {
        if (aid == null || value == aid) return
        updatePath(path + AlbumPaneEntry(value, ++sequence))
    }

    fun finishExit() {
        exiting?.viewModelStore?.clear()
        exiting = null
    }

    /** 切换主 tab 时立即清空，避免旧详情退场动画覆盖新 tab。 */
    fun clearImmediately() {
        select(null)
        finishExit()
    }

    fun expand(value: Boolean) {
        expandedDepth = if (value) path.size else 0
        saved["expandedDepth"] = expandedDepth
    }

    fun back(canSplit: Boolean) {
        if (expanded && expandedDepth == path.size) {
            expand(false)
            if (canSplit) return
        }
        if (path.size > 1) {
            path.last().viewModelStore.clear()
            updatePath(path.dropLast(1))
        } else {
            select(null)
        }
    }

    override fun onCleared() {
        path.forEach { it.viewModelStore.clear() }
        exiting?.viewModelStore?.clear()
    }
}

internal fun fitsAlbumPanes(available: Dp, fontScale: Float): Boolean =
    available >= Sizes.AlbumPaneMin * 2 * fontScale.coerceAtLeast(1f)

internal class AlbumNavigation(
    val container: AppContainer,
    val nav: NavHostController,
    val onHome: () -> Unit,
)

/** 让来源页始终留在原来的组合位置，收起或展开详情只改变测量宽度。 */
@Composable
internal fun AlbumPanes(
    navigation: AlbumNavigation,
    imgDomains: List<String>,
    modifier: Modifier,
    state: AlbumPaneState = viewModel(),
    active: Boolean = true,
    detailTopInset: Dp = 0.dp,
    content: @Composable (open: (Long) -> Unit) -> Unit,
) {
    val tablet = tabletLayout
    val aid = state.aid
    val nav = navigation.nav
    BoxWithConstraints(modifier) {
        val canSplit = supportsTwoPanes && fitsAlbumPanes(maxWidth, LocalDensity.current.fontScale)
        val paneSize = IntSize(constraints.maxWidth, constraints.maxHeight)
        val selected = aid != null
        val revealed = animateFloatAsState(
            targetValue = if (selected) 1f else 0f,
            animationSpec = Motion.paneSlide,
            label = "albumPaneReveal",
        )
        val expansion = animateFloatAsState(
            targetValue = if (canSplit && !state.expanded) 0f else 1f,
            animationSpec = Motion.paneSlide,
            label = "albumPaneExpansion",
        )
        val onScreen by remember(revealed) { derivedStateOf { revealed.value > 0f } }
        val split = canSplit && selected
        val covered = selected && (!canSplit || state.expanded)
        val displayed = state.displayedEntry
        val pageStates = rememberSaveableStateHolder()
        val retainedKeys = state.retainedKeys
        // 丢弃出栈页的滚动位置，导航到阅读器时保留整条路径。
        DisposableEffect(pageStates, retainedKeys) {
            onDispose {
                val retained = state.retainedKeys
                retainedKeys.filterNot { it in retained }.forEach(pageStates::removeState)
            }
        }
        val back = { state.back(canSplit) }

        LaunchedEffect(selected, onScreen, displayed) {
            if (!selected && !onScreen) state.finishExit()
        }
        DisposableEffect(state) {
            onDispose { state.finishExit() }
        }
        Box(Modifier.fillMaxSize().then(if (tablet || displayed != null) Modifier.clipToBounds() else Modifier)) {
            Box(
                Modifier.fillMaxHeight().fillMaxWidth(if (split) 0.5f else 1f)
                    .then(if (canSplit) Modifier.listPaneTransition(split, displayed != null, revealed, paneSize) else Modifier)
                    .then(if (covered) Modifier.clearAndSetSemantics {} else Modifier),
            ) {
                CompositionLocalProvider(LocalSelectedAlbum provides state.anchorAid) {
                    content { target ->
                        if (tablet || selected) state.select(target)
                        else nav.navigate(Routes.detail(target))
                    }
                }
            }
            BackHandler(enabled = active && (selected || onScreen)) {
                if (selected) back()
            }
            if (displayed != null && (selected || onScreen)) {
                val model = viewModel<DetailViewModel>(
                    viewModelStoreOwner = displayed,
                    factory = DetailViewModel.factory(navigation.container, displayed.aid),
                )
                Box(
                    Modifier.fillMaxHeight()
                        .slideDetail(revealed, expansion)
                        .clipToBounds()
                        .background(MaterialTheme.colorScheme.background)
                        .blockTouches()
                        .then(if (!selected) Modifier.ignorePaneInput() else Modifier),
                ) {
                    CompositionLocalProvider(LocalBottomBarOverlap provides 0.dp) {
                        AnimatedContent(
                            targetState = displayed.key to model,
                            transitionSpec = {
                                if (targetState.first > initialState.first) {
                                    (slideInHorizontally(Motion.pageOffset) { it / 4 } + fadeIn(Motion.fade())) togetherWith
                                        (slideOutHorizontally(Motion.pageOffset) { -it / 8 } + fadeOut(Motion.fade()))
                                } else {
                                    (slideInHorizontally(Motion.pageOffset) { -it / 4 } + fadeIn(Motion.fade())) togetherWith
                                        (slideOutHorizontally(Motion.pageOffset) { it / 8 } + fadeOut(Motion.fade()))
                                }
                            },
                            label = "albumPaneContent",
                        ) { (entryKey, detail) ->
                            val current = detail === model && selected
                            pageStates.SaveableStateProvider(entryKey) {
                                DetailScreen(
                                    viewModel = detail,
                                    imgDomains = imgDomains,
                                    modifier = if (current) Modifier else Modifier.ignorePaneInput(),
                                    onBack = back,
                                    onBackToHome = navigation.onHome,
                                    onRead = { target, page, sid, cached ->
                                        nav.navigate(Routes.reader(target, page, sid, cached))
                                    },
                                    onTagClick = { nav.navigate(Routes.search(it)) },
                                    onAlbumClick = { if (current) state.openRecommendation(it.id) },
                                    onUploaderClick = { uid, name -> nav.navigate(Routes.uploader(uid, name)) },
                                    onSearchTitle = { nav.navigate(Routes.search(it, fillOnly = true)) },
                                    onExpand = if (canSplit && !state.expanded) ({ state.expand(true) }) else null,
                                    backEnabled = active && current,
                                    paneTopInset = detailTopInset,
                                )
                            }
                        }
                    }
                    if (canSplit) {
                        VerticalDivider(
                            Modifier.align(Alignment.CenterStart).graphicsLayer { alpha = 1f - expansion.value },
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                }
            }
        }
    }
}

/** 进出时只改变位置，展开详情时才重新测量右栏。 */
private fun Modifier.slideDetail(reveal: State<Float>, expansion: State<Float>) =
    layout { measurable, constraints ->
        val width = detailPaneWidth(constraints.maxWidth, expansion.value)
        val child = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
        layout(constraints.maxWidth, child.height) {
            child.placeRelativeWithLayer(detailPaneStart(constraints.maxWidth, width, reveal.value), 0)
        }
    }

internal fun detailPaneWidth(total: Int, expansion: Float): Int =
    (total * (0.5f + 0.5f * expansion.coerceIn(0f, 1f))).roundToInt()

internal fun detailPaneStart(total: Int, width: Int, reveal: Float): Int =
    total - (width * reveal.coerceIn(0f, 1f)).roundToInt()

private fun Modifier.ignorePaneInput() = clearAndSetSemantics {}.pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
        }
    }
}

/**
 * 网格只测量全宽和半宽两种布局。用上一种排版的绘制层过渡，避免逐帧改变列数。
 * 两层只在交接期间同时存在，窗口或显示级别改变时不复用旧画面。
 */
@Composable
private fun Modifier.listPaneTransition(
    split: Boolean,
    hasDetail: Boolean,
    reveal: State<Float>,
    viewport: IntSize,
): Modifier {
    val needsFull by remember(reveal) { derivedStateOf { reveal.value < 1f } }
    val needsHalf by remember(reveal) { derivedStateOf { reveal.value > 0f } }
    val background = MaterialTheme.colorScheme.background
    return key(viewport, LocalDensity.current, LocalWorkMode.current, background) {
        val full = if (!split || needsFull) rememberGraphicsLayer() else null
        val half = if (hasDetail && (split || needsHalf)) rememberGraphicsLayer() else null
        val active = checkNotNull(if (split) half else full)
        drawWithContent {
            active.record {
                drawRect(background)
                this@drawWithContent.drawContent()
            }
            if (full != null && half != null && full.size.height > 0 && full.size.height == half.size.height) {
                val rtl = layoutDirection == LayoutDirection.Rtl
                translate(left = if (rtl) size.width - full.size.width else 0f) { drawLayer(full) }
                half.alpha = reveal.value.coerceIn(0f, 1f)
                translate(left = if (rtl) size.width - half.size.width else 0f) { drawLayer(half) }
            } else {
                active.alpha = 1f
                drawLayer(active)
            }
        }
    }
}
