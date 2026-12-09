package com.nekotoon.app.ui.reader

import android.os.SystemClock
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import com.kyant.backdrop.Backdrop
import com.nekotoon.app.data.db.DownloadEntity
import com.nekotoon.app.ui.common.AiColorIcon
import com.nekotoon.app.ui.common.AiTranslateIcon
import com.nekotoon.app.ui.common.AppSlider
import com.nekotoon.app.ui.common.DownloadToggle
import com.nekotoon.app.ui.common.FavoriteToggle
import com.nekotoon.app.ui.common.SeriesIcon
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.LocalSpeedColors
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.appGlass
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * 阅读器固定暗色沉浸玻璃材质：阅读画布恒为纯黑，控制层始终使用深炭半透明玻璃 + 柔白前景，
 * 不随应用浅色主题翻成灰白棒子。
 */
internal val ReaderGlassBody = Color(0xFF1A1D24)
internal val ReaderGlassBorder = Color.White.copy(alpha = 0.14f)
internal val ReaderScrimColor = Color.Black.copy(alpha = 0.56f)

@Composable
internal fun Modifier.readerDarkGlass(
    shape: Shape,
    backdrop: Backdrop?,
    minDimension: Dp = Sizes.TouchTarget,
): Modifier = this
    .appGlass(
        shape = shape,
        bodyColor = ReaderGlassBody,
        backdrop = backdrop,
        minDimension = minDimension,
    )
    .border(BorderStroke(Spacing.divider, ReaderGlassBorder), shape)

/** 阅读器暗色控制层的前景色：柔和纯白与次级半透白。 */
@Composable
internal fun readerChromeTint(muted: Boolean = false): Color =
    if (muted) Color.White.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.95f)

private const val SEEK_THROTTLE_MS = 100L
private const val SEEK_SETTLE_MS = 120L

/**
 * 顶栏：柔和黑渐变托底 + 左侧圆形玻璃返回键 + 右侧紧凑动作胶囊，释放顶部视野。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReaderTopBar(
    onOpenToc: (() -> Unit)?,
    aiState: ReaderAiState,
    onOpenAi: () -> Unit,
    favorite: Boolean,
    download: DownloadEntity?,
    pageCount: Int,
    autoScroll: Boolean,
    onBack: () -> Unit,
    onToggleAutoScroll: () -> Unit,
    onToggleFavorite: () -> Unit,
    onLongClickFavorite: () -> Unit,
    onAddDownload: () -> Unit,
    onRemoveDownload: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0f to ReaderScrimColor,
                    1f to Color.Transparent,
                ),
            )
            .windowInsetsPadding(
                WindowInsets.statusBarsIgnoringVisibility.union(WindowInsets.displayCutout),
            )
            .padding(start = Spacing.lg, end = Spacing.lg, top = Spacing.sm, bottom = Spacing.lg),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            // 左侧独立圆形玻璃返回键（不用 Surface，避免吞掉底下阅读器拖拽手势）
            Box(
                modifier = Modifier
                    .size(Sizes.ToolbarHeight)
                    .readerDarkGlass(
                        shape = CircleShape,
                        backdrop = backdrop,
                        minDimension = Sizes.ToolbarHeight,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "返回",
                        tint = readerChromeTint(),
                        modifier = Modifier.size(Sizes.IconBar),
                    )
                }
            }

            // 右侧紧凑动作胶囊
            Row(
                modifier = Modifier
                    .height(Sizes.ToolbarHeight)
                    .readerDarkGlass(
                        shape = AppShapes.Button,
                        backdrop = backdrop,
                        minDimension = Sizes.ToolbarHeight,
                    )
                    .padding(horizontal = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onOpenToc != null) {
                    IconButton(onClick = onOpenToc) {
                        Icon(
                            SeriesIcon,
                            contentDescription = "章节目录",
                            tint = readerChromeTint(),
                            modifier = Modifier.size(Sizes.IconBar),
                        )
                    }
                }
                if (aiState.visible) {
                    AiTopBarButton(aiState = aiState, onClick = onOpenAi)
                }
                AutoScrollToggle(active = autoScroll, onToggle = onToggleAutoScroll)
                FavoriteToggle(
                    favorite = favorite,
                    onToggle = onToggleFavorite,
                    onLongClick = onLongClickFavorite,
                    idleTint = readerChromeTint(muted = true),
                )
                DownloadToggle(
                    download = download,
                    pageCount = pageCount,
                    onAdd = onAddDownload,
                    onRemove = onRemoveDownload,
                    idleTint = readerChromeTint(muted = true),
                )
            }
        }
    }
}

@Composable
private fun AiTopBarButton(aiState: ReaderAiState, onClick: () -> Unit) {
    val active = aiState.mtrActive || aiState.colorActive
    val icon = if (aiState.hasMtr && !(aiState.colorActive && !aiState.mtrActive)) {
        AiTranslateIcon
    } else {
        AiColorIcon
    }
    val label = when {
        aiState.hasMtr && aiState.hasMcolor -> "AI 翻译与上色"
        aiState.hasMcolor -> "AI 上色"
        else -> "AI 翻译"
    }
    val dotColor = when {
        aiState.anyWorking -> LocalSpeedColors.current.medium
        aiState.anyReadyInactive -> MaterialTheme.colorScheme.primary
        else -> null
    }
    IconButton(onClick = onClick) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) MaterialTheme.colorScheme.primary else readerChromeTint(muted = true),
                modifier = Modifier.size(Sizes.IconBar),
            )
            if (dotColor != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = Spacing.xs, y = -Spacing.xs)
                        .size(Sizes.AiStatusDot)
                        .clip(CircleShape)
                        .background(dotColor),
                )
            }
        }
    }
}

@Composable
private fun AutoScrollToggle(active: Boolean, onToggle: () -> Unit) {
    IconButton(onClick = onToggle) {
        Icon(
            imageVector = if (active) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
            contentDescription = if (active) "停止自动滚动" else "自动滚动",
            tint = if (active) MaterialTheme.colorScheme.primary else readerChromeTint(muted = true),
            modifier = Modifier.size(Sizes.IconBar),
        )
    }
}

/**
 * 底部综合控制面板：柔和黑渐变托底 + 暗色玻璃卡片，将标题/时间/电量信息行与进度条/页码/设置整合为一体。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReaderBottomPanel(
    title: String,
    albumId: Long,
    pageIndex: Int,
    total: Int,
    offline: Boolean,
    onSeek: (Int) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
    chapterTag: String? = null,
    onOpenDetail: (() -> Unit)? = null,
) {
    var scrub by remember { mutableStateOf<Float?>(null) }
    val lastSeekAt = remember { mutableLongStateOf(0L) }

    fun pageOf(fraction: Float): Int =
        (fraction * (total - 1)).roundToInt().coerceIn(0, (total - 1).coerceAtLeast(0))

    LaunchedEffect(scrub) {
        val value = scrub ?: return@LaunchedEffect
        delay(SEEK_SETTLE_MS)
        onSeek(pageOf(value))
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    1f to ReaderScrimColor,
                ),
            )
            .windowInsetsPadding(
                WindowInsets.navigationBarsIgnoringVisibility
                    .union(WindowInsets.mandatorySystemGestures)
                    .only(WindowInsetsSides.Bottom),
            )
            .padding(start = Spacing.lg, end = Spacing.lg, top = Spacing.lg, bottom = Spacing.md),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .readerDarkGlass(
                    shape = AppShapes.GroupCard,
                    backdrop = backdrop,
                    minDimension = Sizes.TouchTarget,
                )
                // 拦截底栏玻璃卡空白处点击，避免点击穿透到底下阅读画布误把控制栏收起。
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(start = Spacing.lg, end = Spacing.sm, top = Spacing.sm, bottom = Spacing.xs),
        ) {
            ReaderInfoBar(
                title = title,
                albumId = albumId,
                chapterTag = chapterTag,
                onOpenDetail = onOpenDetail,
                modifier = Modifier.padding(end = Spacing.sm),
            )

            Spacer(Modifier.height(Spacing.xs))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (total > 1) {
                    val sliderValue = scrub ?: (pageIndex.toFloat() / (total - 1))
                    val onSliderChange: (Float) -> Unit = { fraction ->
                        scrub = fraction
                        val target = pageOf(fraction)
                        if (target != pageIndex) {
                            val now = SystemClock.elapsedRealtime()
                            if (now - lastSeekAt.longValue >= SEEK_THROTTLE_MS) {
                                lastSeekAt.longValue = now
                                onSeek(target)
                            }
                        }
                    }
                    val onSliderFinish: () -> Unit = {
                        scrub?.let { onSeek(pageOf(it)) }
                        scrub = null
                    }
                    AppSlider(
                        value = sliderValue,
                        onValueChange = onSliderChange,
                        onValueChangeFinished = onSliderFinish,
                        activeTrackColor = Color.White.copy(alpha = 0.92f),
                        inactiveTrackColor = Color.White.copy(alpha = 0.22f),
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }

                Text(
                    text = pageLabel(scrub, pageIndex, total, offline),
                    style = MaterialTheme.typography.labelMedium,
                    color = readerChromeTint(muted = true),
                    maxLines = 1,
                    modifier = Modifier.padding(start = Spacing.md, end = Spacing.xs),
                )

                IconButton(onClick = onOpenSettings) {
                    Icon(
                        imageVector = Icons.Outlined.Tune,
                        contentDescription = "阅读设置",
                        tint = readerChromeTint(),
                        modifier = Modifier.size(Sizes.IconBar),
                    )
                }
            }
        }
    }
}

private fun pageLabel(scrub: Float?, pageIndex: Int, total: Int, offline: Boolean): String {
    val shown = (scrub?.roundToInt() ?: pageIndex).coerceIn(0, (total - 1).coerceAtLeast(0))
    val base = "${shown + 1} / $total"
    return if (offline) "$base · 离线" else base
}
