package com.nekotoon.app.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.nekotoon.app.ui.theme.GlassBackdropBandMargin
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.glassActive
import com.nekotoon.app.ui.theme.tabletLayout

/**
 * 顶部悬浮栏采样源层。由 [FloatingTopBarScaffold] 下发，供顶栏里的 [IconButtonSurface]
 * 与 [AppTabRow] 在简洁档下自动做真实折射模糊；未提供时自动回落玻璃壳。
 */
val LocalTopBarBackdrop = compositionLocalOf<Backdrop?> { null }

/**
 * 顶部悬浮栏占用的高度让位量（供下层列表的 `contentPadding.top` 使用，避免首行被顶栏盖住）。
 */
val LocalTopBarOverlap = compositionLocalOf { 0.dp }

/** 头图及顶栏渐变阈值都按所在面板的可见高度计算。 */
internal val LocalTabletHeroHeight = compositionLocalOf<Dp?> { null }

internal fun tabletHeroHeight(availableHeight: Dp): Dp =
    (availableHeight * 0.64f).coerceIn(Sizes.TabletHeroMin, Sizes.TabletHeroMax)

/**
 * 顶部柔和渐变遮罩：内容滚到顶栏背后时平缓淡入页面底色，避免生硬截断。
 */
@Composable
fun TopScrim(
    height: Dp,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.background,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .background(
                Brush.verticalGradient(
                    0f to color.copy(alpha = 0.92f),
                    0.55f to color.copy(alpha = 0.55f),
                    1f to Color.Transparent,
                ),
            ),
    )
}

/**
 * 悬浮玻璃顶栏容器：内容铺满全高并从顶栏背后滚过，顶栏浮在最上层，
 * 中间夹一层 [TopScrim] 柔和过渡，同时只录制顶部一条带供顶栏玻璃控件真折射。
 */
@Composable
fun FloatingTopBarScaffold(
    topBarHeight: Dp,
    topBar: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    /** 状态栏出血让位量：沉浸式视图下内容从屏幕最顶出血，顶栏与 TopScrim 向下让开此高度。 */
    topInset: Dp = 0.dp,
    /** 顶部渐变遮罩透明度：沉浸式头图处于顶部时可降至 0，滚出头图后再平滑恢复。 */
    scrimAlpha: Float = 1f,
    pauseRecording: () -> Boolean = { false },
    immersive: Boolean = false,
    /** 平板沉浸模式下，顶栏渐变向头图延伸的距离。 */
    tabletScrimExtension: Dp = Spacing.section,
    content: @Composable BoxScope.(topOverlap: Dp) -> Unit,
) {
    if (tabletLayout && immersive) {
        val overlap = topBarHeight + topInset
        val background = MaterialTheme.colorScheme.background
        val opacity = scrimAlpha.coerceIn(0f, 1f)
        BoxWithConstraints(modifier.fillMaxSize()) {
            CompositionLocalProvider(
                LocalTabletHeroHeight provides tabletHeroHeight(maxHeight),
                LocalTopBarOverlap provides overlap,
            ) {
                content(overlap)
            }
            // 固定菜单的位置不变，头图在其后出血，滚出头图后恢复实色底。
            Box(
                Modifier.fillMaxWidth().height(overlap + tabletScrimExtension).background(
                    Brush.verticalGradient(
                        0f to lerp(background.copy(alpha = 0.82f), background, opacity),
                        0.68f to lerp(background.copy(alpha = 0.58f), background, opacity),
                        0.86f to background.copy(alpha = opacity),
                        1f to Color.Transparent,
                    ),
                ),
            )
            Box(Modifier.fillMaxWidth().padding(top = topInset)) { topBar() }
        }
        return
    }
    if (tabletLayout) {
        Column(modifier.fillMaxSize().padding(top = topInset)) {
            topBar()
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Box(Modifier.fillMaxWidth().weight(1f)) { content(0.dp) }
        }
        return
    }
    val glassOn = glassActive()
    val pageColor = MaterialTheme.colorScheme.background
    val onDrawBackdrop: ContentDrawScope.() -> Unit = remember(pageColor) {
        {
            drawRect(pageColor)
            drawContent()
        }
    }
    val topBackdrop = rememberLayerBackdrop(onDraw = onDrawBackdrop)
    val density = LocalDensity.current
    val totalTopOverlap = topInset + topBarHeight
    val bandHeight = totalTopOverlap + GlassBackdropBandMargin
    val bandBounds: (Size) -> Rect? = remember(density, bandHeight) {
        { size ->
            val h = with(density) { bandHeight.toPx() }.coerceAtMost(size.height)
            if (h > 0f) Rect(0f, 0f, size.width, h) else null
        }
    }

    Box(modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (glassOn) {
                        Modifier.layerBackdrop(
                            backdrop = topBackdrop,
                            recordBounds = bandBounds,
                            pauseRecording = pauseRecording,
                        )
                    } else {
                        Modifier
                    },
                ),
        ) {
            CompositionLocalProvider(LocalTopBarOverlap provides totalTopOverlap) {
                content(totalTopOverlap)
            }
        }

        if (scrimAlpha > 0f) {
            TopScrim(
                height = totalTopOverlap,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .alpha(scrimAlpha.coerceIn(0f, 1f)),
            )
        }

        CompositionLocalProvider(LocalTopBarBackdrop provides topBackdrop.takeIf { glassOn }) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(top = topInset),
            ) {
                topBar()
            }
        }
    }
}

/**
 * 带悬浮顶栏的设置二级页通用容器：内容滚动至顶栏与 [TopScrim] 背后，供返回键做真折射。
 */
@Composable
fun SettingsSubPageScaffold(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val topBarHeight = Sizes.TouchTarget + Spacing.md
    FloatingTopBarScaffold(
        topBarHeight = topBarHeight,
        topBar = { AppTopBar(onBack = onBack, title = title, actions = actions) },
        modifier = modifier,
    ) { topOverlap ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.lg)
                .padding(top = if (tabletLayout) Spacing.lg else topOverlap, bottom = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.xxl),
            content = content,
        )
    }
}
