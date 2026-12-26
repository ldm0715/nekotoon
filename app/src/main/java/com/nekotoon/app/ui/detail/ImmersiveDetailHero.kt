package com.nekotoon.app.ui.detail

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.nekotoon.app.data.api.dto.AlbumDetail
import com.nekotoon.app.data.db.DownloadEntity
import com.nekotoon.app.ui.common.AiInlineBadges
import com.nekotoon.app.ui.common.AlbumCover
import com.nekotoon.app.ui.common.CoverPalette
import com.nekotoon.app.ui.common.DownloadToggle
import com.nekotoon.app.ui.common.FavoriteToggle
import com.nekotoon.app.ui.common.HeroMetaPills
import com.nekotoon.app.ui.common.LocalWorkMode
import com.nekotoon.app.ui.common.PrimaryButton
import com.nekotoon.app.ui.common.RowChevron
import com.nekotoon.app.ui.common.ambientColorOf
import com.nekotoon.app.ui.common.freeTextSuppressed
import com.nekotoon.app.ui.common.maskedTitle
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.LocalDarkTheme
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.tabletLayout
import kotlinx.coroutines.launch

/** 详情页头图底部羽化遮罩：通过 DstIn 让封面下缘自然淡出至透明，与外层氛围底无缝衔接。 */
private val DetailHeroImageFadeMask = Brush.verticalGradient(
    0.00f to Color.Black,
    0.38f to Color.Black,
    0.55f to Color.Black.copy(alpha = 0.78f),
    0.70f to Color.Black.copy(alpha = 0.38f),
    0.84f to Color.Black.copy(alpha = 0.10f),
    0.94f to Color.Black.copy(alpha = 0.02f),
    1.00f to Color.Transparent,
)

/**
 * 详情页沉浸式头部：全宽出血封面 + 动态氛围渐变融合 + 居中标题/作者/元信息 +
 * 通栏主阅读按钮 + 居中四枚紧凑动作图标（收藏 / 下载 / 分享 / 回首页）。
 */
@Composable
internal fun ImmersiveDetailHero(
    detail: AlbumDetail,
    heroHeight: Dp,
    coverModel: Any?,
    readLabel: String,
    readEnabled: Boolean,
    onReadClick: () -> Unit,
    favorite: Boolean,
    download: DownloadEntity?,
    onToggleFavorite: () -> Unit,
    onOpenGroupPicker: () -> Unit,
    onAddDownload: () -> Unit,
    onRemoveDownload: () -> Unit,
    onOpenDownloadChapters: () -> Unit,
    onShare: () -> Unit,
    onBackToHome: () -> Unit,
    onUploaderClick: (uid: Long, name: String) -> Unit,
    onTitleLongPress: (() -> Unit)?,
    modifier: Modifier = Modifier,
    showSeriesDownload: Boolean = true,
) {
    val workMode = LocalWorkMode.current
    val darkTheme = LocalDarkTheme.current
    val pageBackground = MaterialTheme.colorScheme.background
    val scope = rememberCoroutineScope()

    val paletteKey = remember(coverModel) { coverModel?.toString() }
    var dominantArgb by remember(paletteKey) { mutableStateOf(CoverPalette.cached(paletteKey)) }
    val ambientColor by animateColorAsState(
        targetValue = ambientColorOf(dominantArgb, pageBackground, darkTheme),
        animationSpec = Motion.fade(Motion.Duration.Slow),
        label = "detailHeroAmbient",
    )

    val secondaryMeta = remember(detail) { immersiveSecondaryMeta(detail) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0.00f to ambientColor,
                    0.60f to ambientColor,
                    0.76f to lerp(ambientColor, pageBackground, 0.28f),
                    0.88f to lerp(ambientColor, pageBackground, 0.66f),
                    0.96f to lerp(ambientColor, pageBackground, 0.92f),
                    1.00f to pageBackground,
                ),
            ),
    ) {
        // 顶部全宽出血头图 + 底部氛围融合区 + 居中标题与元信息
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(heroHeight),
        ) {
            AlbumCover(
                coverUrl = null,
                coverModel = coverModel,
                albumId = detail.id,
                contentAlignment = Alignment.TopCenter,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(brush = DetailHeroImageFadeMask, blendMode = BlendMode.DstIn)
                    },
                onImageLoaded = { image ->
                    if (dominantArgb == null) {
                        scope.launch {
                            CoverPalette.extract(paletteKey, image)?.let { dominantArgb = it }
                        }
                    }
                },
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.00f to pageBackground.copy(alpha = 0.20f),
                            0.18f to Color.Transparent,
                            1.00f to Color.Transparent,
                        ),
                    ),
            )

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.xl)
                    .padding(bottom = Spacing.md),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                Text(
                    text = maskedTitle(detail.title, detail.id, workMode),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (onTitleLongPress == null) {
                        Modifier
                    } else {
                        Modifier
                            .clip(AppShapes.Chip)
                            .combinedClickable(
                                onClick = {},
                                onLongClickLabel = "查看完整标题",
                                onLongClick = onTitleLongPress,
                            )
                    },
                )

                if (detail.author.isNotBlank()) {
                    CenteredUploaderLink(
                        name = detail.author,
                        onClick = if (detail.uid > 0L) {
                            { onUploaderClick(detail.uid, detail.author) }
                        } else {
                            null
                        },
                    )
                }

                HeroMetaPills(
                    category = detail.category.ifBlank { "未分类" },
                    pages = if (detail.is_series) detail.chapterCount else detail.pages,
                    isSeries = detail.is_series,
                    seriesStatus = detail.series_status,
                    modifier = Modifier.padding(top = Spacing.hairline),
                )

                if (secondaryMeta.isNotEmpty()) {
                    Text(
                        text = secondaryMeta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (detail.has_mtr || detail.has_mcolor) {
                    AiInlineBadges(
                        hasMtr = detail.has_mtr,
                        hasMcolor = detail.has_mcolor,
                        mcolorStyle = detail.mcolor_style,
                        showStyle = true,
                    )
                }
            }
        }

        val showInlineDesc = detail.desc.isNotBlank() && !freeTextSuppressed(workMode)
        // 平板沿用固定顶栏和底部操作区，头图只展示作品信息。
        if (!tabletLayout) {
            // 通栏宽胶囊主阅读按钮
            PrimaryButton(
                onClick = onReadClick,
                enabled = readEnabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lg)
                    .heightIn(min = Sizes.TouchTarget),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.MenuBook,
                    contentDescription = null,
                    modifier = Modifier.size(Sizes.IconRow),
                )
                Text(
                    text = readLabel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = Spacing.sm),
                )
            }

            // 四枚居中紧凑动作图标（无外框，贴近氛围底）
            val iconTint = MaterialTheme.colorScheme.onSurface
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.xl)
                    .padding(top = Spacing.sm, bottom = if (showInlineDesc) Spacing.sm else Spacing.md),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FavoriteToggle(
                    favorite = favorite,
                    onToggle = onToggleFavorite,
                    onLongClick = onOpenGroupPicker,
                    container = false,
                    idleTint = iconTint,
                )

                if (detail.is_series) {
                    if (showSeriesDownload) {
                        IconButton(onClick = onOpenDownloadChapters) {
                            Icon(
                                imageVector = Icons.Outlined.Download,
                                contentDescription = "下载章节",
                                tint = iconTint,
                            )
                        }
                    }
                } else {
                    DownloadToggle(
                        download = download,
                        pageCount = detail.pages,
                        onAdd = onAddDownload,
                        onRemove = onRemoveDownload,
                        container = false,
                        idleTint = iconTint,
                    )
                }

                IconButton(onClick = onShare) {
                    Icon(
                        imageVector = Icons.Outlined.Share,
                        contentDescription = "分享",
                        tint = iconTint,
                    )
                }

                Box(
                    modifier = Modifier
                        .size(Sizes.TouchTarget)
                        .clip(CircleShape)
                        .clickable(onClick = onBackToHome),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Home,
                        contentDescription = "回到首页",
                        tint = iconTint,
                    )
                }
            }
        }

        // 简介直接紧贴四枚图标下方，不另起「简介」区块标题；仅在 WorkMode.OFF 下渲染
        if (showInlineDesc) {
            ImmersiveInlineDescription(
                desc = detail.desc,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lg)
                    .padding(bottom = Spacing.md),
            )
        }
    }
}

private const val IMMERSIVE_DESC_COLLAPSED_LINES = 3

@Composable
private fun ImmersiveInlineDescription(
    desc: String,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable(desc) { mutableStateOf(false) }
    var overflowed by remember(desc) { mutableStateOf(false) }

    Column(
        modifier = modifier.animateContentSize(Motion.settleSize),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        SelectionContainer {
            Text(
                text = desc,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (expanded) Int.MAX_VALUE else IMMERSIVE_DESC_COLLAPSED_LINES,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { result ->
                    if (!expanded) {
                        overflowed = result.hasVisualOverflow
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (!expanded && overflowed) {
                            Modifier
                                .clip(AppShapes.Chip)
                                .clickable { expanded = true }
                        } else {
                            Modifier
                        },
                    ),
            )
        }
        if (overflowed || expanded) {
            Text(
                text = if (expanded) "收起" else "展开全文",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .align(Alignment.End)
                    .clip(AppShapes.Button)
                    .clickable { expanded = !expanded }
                    .padding(horizontal = Spacing.xs, vertical = Spacing.hairline),
            )
        }
    }
}

@Composable
private fun CenteredUploaderLink(
    name: String,
    onClick: (() -> Unit)?,
) {
    Row(
        modifier = if (onClick == null) {
            Modifier
        } else {
            Modifier
                .clip(AppShapes.Button)
                .clickable(onClick = onClick)
                .padding(horizontal = Spacing.sm, vertical = Spacing.hairline)
        },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = if (onClick != null) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (onClick != null) {
            RowChevron(modifier = Modifier.size(Sizes.IconInline))
        }
    }
}

private fun immersiveSecondaryMeta(detail: AlbumDetail): String = buildList {
    if (detail.time.isNotBlank()) add(detail.time)
    if (detail.id > 0L) add("#${detail.id}")
}.joinToString(" · ")
