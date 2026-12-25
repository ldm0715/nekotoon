package com.nekotoon.app.ui.home

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.widthIn
import com.nekotoon.app.ui.theme.tabletLayout
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.nekotoon.app.data.api.coverUrl
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.data.api.dto.HomeSection
import com.nekotoon.app.ui.common.AiInlineBadges
import com.nekotoon.app.ui.common.AlbumCover
import com.nekotoon.app.ui.common.CoverPalette
import com.nekotoon.app.ui.common.HeroMetaPills
import com.nekotoon.app.ui.common.LocalWorkMode
import com.nekotoon.app.ui.common.ambientColorOf
import com.nekotoon.app.ui.common.isolateHorizontalScroll
import com.nekotoon.app.ui.common.maskedTitle
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.LocalDarkTheme
import com.nekotoon.app.ui.theme.LocalWindowWidth
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.WindowWidth
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 首页沉浸式轮播的默认条目上限。 */
internal const val HOME_HERO_LIMIT = 5

/** 轮播自动切换间隔（毫秒）。 */
private const val HERO_AUTO_SCROLL_MS = 5_000L

/**
 * 从首页各推荐分组派生精选轮播列表：轮流从每个分组各取 1 本，
 * 按作品 id 去重，不足 [limit] 时继续按轮次补位，不额外消耗接口请求。
 */
internal fun selectHomeHeroAlbums(
    sections: List<HomeSection>,
    limit: Int = HOME_HERO_LIMIT,
): List<AlbumBrief> {
    if (sections.isEmpty() || limit <= 0) return emptyList()
    val result = ArrayList<AlbumBrief>(limit)
    val seen = HashSet<Long>(limit)
    var round = 0
    while (result.size < limit) {
        var advanced = false
        for (section in sections) {
            val item = section.items.getOrNull(round) ?: continue
            advanced = true
            if (seen.add(item.id)) {
                result.add(item)
                if (result.size >= limit) return result
            }
        }
        if (!advanced) break
        round++
    }
    return result
}

/** 海报底部平滑羽化遮罩：通过 DstIn 让封面下缘自然淡出至透明，与外层氛围底无缝衔接。 */
private val HomeHeroImageFadeMask = Brush.verticalGradient(
    0.00f to Color.Black,
    0.42f to Color.Black,
    0.58f to Color.Black.copy(alpha = 0.78f),
    0.72f to Color.Black.copy(alpha = 0.40f),
    0.84f to Color.Black.copy(alpha = 0.12f),
    0.94f to Color.Black.copy(alpha = 0.02f),
    1.00f to Color.Transparent,
)

/**
 * 首页沉浸式顶部精选轮播：全宽出血头图 + 封面动态氛围渐变融合 + 居中标题/元信息 + 分页指示器。
 */
@Composable
internal fun ImmersiveHomeHero(
    albums: List<AlbumBrief>,
    imgDomains: List<String>,
    onAlbumClick: (AlbumBrief) -> Unit,
    modifier: Modifier = Modifier,
    autoScrollEnabled: Boolean = true,
) {
    if (albums.isEmpty()) return

    val wide = LocalWindowWidth.current != WindowWidth.COMPACT
    val tablet = tabletLayout
    val heroHeight = when {
        tablet -> Sizes.TabletHeroHeight
        wide -> Sizes.ImmersiveHomeHeroHeightWide
        else -> Sizes.ImmersiveHomeHeroHeight
    }
    val workMode = LocalWorkMode.current
    val darkTheme = LocalDarkTheme.current
    val pageBackground = MaterialTheme.colorScheme.background
    val scope = rememberCoroutineScope()

    val pagerState = rememberPagerState(pageCount = { albums.size })
    val dominantColors = remember { mutableStateMapOf<Long, Int>() }

    // 自动轮播：用户正在手滑或只有 1 条时不自动切页
    LaunchedEffect(pagerState, albums.size, autoScrollEnabled) {
        if (!autoScrollEnabled || albums.size <= 1) return@LaunchedEffect
        while (true) {
            delay(HERO_AUTO_SCROLL_MS)
            if (!pagerState.isScrollInProgress) {
                val next = (pagerState.currentPage + 1) % albums.size
                val distance = kotlin.math.abs(next - pagerState.currentPage).coerceAtLeast(1)
                pagerState.animateScrollToPage(next, animationSpec = Motion.tabSwitch(distance))
            }
        }
    }

    val currentAlbum = albums.getOrNull(pagerState.currentPage) ?: albums.first()
    val currentUrl = remember(currentAlbum.cover, imgDomains) {
        coverUrl(currentAlbum.cover, imgDomains)
    }
    val currentSeed = dominantColors[currentAlbum.id] ?: CoverPalette.cached(currentUrl)
    val ambientColor by animateColorAsState(
        targetValue = ambientColorOf(currentSeed, pageBackground, darkTheme),
        animationSpec = Motion.fade(Motion.Duration.Slow),
        label = "homeHeroAmbient",
    )

    // 单一连续氛围渐变铺满整个头图及底部留白，避免图片底缘与指示器之间出现色阶硬切线
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0.00f to ambientColor,
                    0.56f to ambientColor,
                    0.72f to lerp(ambientColor, pageBackground, 0.25f),
                    0.84f to lerp(ambientColor, pageBackground, 0.62f),
                    0.94f to lerp(ambientColor, pageBackground, 0.90f),
                    1.00f to pageBackground,
                ),
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(heroHeight),
        ) {
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                key = { albums[it].id },
                modifier = Modifier
                    .fillMaxSize()
                    .isolateHorizontalScroll(),
            ) { page ->
                val album = albums[page]
                val url = remember(album.cover, imgDomains) { coverUrl(album.cover, imgDomains) }

                if (tablet) {
                    Row(
                        modifier = Modifier.fillMaxSize().clickable { onAlbumClick(album) }.padding(Spacing.lg),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xl, Alignment.CenterHorizontally),
                    ) {
                        AlbumCover(
                            coverUrl = url,
                            albumId = album.id,
                            modifier = Modifier.height(heroHeight - Spacing.lg * 2)
                                .aspectRatio(Sizes.CoverAspect).clip(AppShapes.Card),
                            onImageLoaded = { image ->
                                if (album.id !in dominantColors) {
                                    scope.launch {
                                        CoverPalette.extract(url, image)?.let { dominantColors[album.id] = it }
                                    }
                                }
                            },
                        )
                        Column(
                            Modifier.widthIn(max = Sizes.DirectoryMax),
                            verticalArrangement = Arrangement.spacedBy(Spacing.md),
                        ) {
                            Text(
                                maskedTitle(album.title, album.id, workMode),
                                style = MaterialTheme.typography.headlineSmall,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                            HeroMetaPills(
                                category = album.category, pages = album.pages,
                                isSeries = album.is_series, seriesStatus = album.series_status,
                            )
                        }
                    }
                    return@HorizontalPager
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable { onAlbumClick(album) },
                ) {
                    AlbumCover(
                        coverUrl = url,
                        albumId = album.id,
                        contentAlignment = Alignment.TopCenter,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            .drawWithContent {
                                drawContent()
                                drawRect(brush = HomeHeroImageFadeMask, blendMode = BlendMode.DstIn)
                            },
                        onImageLoaded = { image ->
                            if (album.id !in dominantColors) {
                                scope.launch {
                                    CoverPalette.extract(url, image)?.let { argb ->
                                        dominantColors[album.id] = argb
                                    }
                                }
                            }
                        },
                    )

                    // 顶部极轻过渡，保障状态栏与左上角玻璃下拉胶囊在亮色海报上的清晰度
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
                        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        Text(
                            text = maskedTitle(album.title, album.id, workMode),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        HeroMetaPills(
                            category = album.category,
                            pages = album.pages,
                            isSeries = album.is_series,
                            seriesStatus = album.series_status,
                        )
                        if (album.has_mtr || album.has_mcolor) {
                            AiInlineBadges(
                                hasMtr = album.has_mtr,
                                hasMcolor = album.has_mcolor,
                            )
                        }
                    }
                }
            }
        }

        if (albums.size > 1) {
            HeroPageDots(
                count = albums.size,
                current = pagerState.currentPage,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Spacing.xs, bottom = Spacing.lg),
            )
        } else {
            Spacer(Modifier.height(Spacing.lg))
        }
    }
}

@Composable
private fun HeroPageDots(
    count: Int,
    current: Int,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { index ->
            val selected = index == current
            val dotWidth by animateDpAsState(
                targetValue = if (selected) Sizes.HeroDotActiveWidth else Sizes.HeroDotSize,
                animationSpec = Motion.SnappyDp,
                label = "heroDotWidth",
            )
            val dotColor by animateColorAsState(
                targetValue = if (selected) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f)
                },
                animationSpec = Motion.fade(Motion.Duration.Fast),
                label = "heroDotColor",
            )
            Box(
                modifier = Modifier
                    .width(dotWidth)
                    .height(Sizes.HeroDotSize)
                    .clip(AppShapes.Button)
                    .background(dotColor),
            )
        }
    }
}
