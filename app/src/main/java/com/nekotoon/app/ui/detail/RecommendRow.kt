package com.nekotoon.app.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Whatshot
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.ui.common.AlbumCarousel
import com.nekotoon.app.ui.common.SectionTitle
import com.nekotoon.app.ui.theme.Spacing

/**
 * 详情页底部的「热门推荐」：一条**轮播**的作品行，点了进那本的详情页。
 *
 * 和 `PreviewGrid` 一样，它是**增值信息** —— 拿不到就整块不出现。这块显不显示由调用方决定，
 * 这里只管画。
 *
 * ## 为什么和首页用同一种形态
 *
 * 原来是横向 `LazyRow`。改成轮播是为了**全 App 的作品行只有一种长相** ——
 * 用户不用在「这一条是横滑还是轮播」上再学一遍。
 *
 * ⚠️ 代价是可见的：轮播一次只完整显示一本，一屏能扫到的本数比 `LazyRow` 少，
 * 而卡片也更高（约 291dp 对 220dp）。这一块是页面底部的退场坡道、不是主视觉，
 * 按说更该省地方 —— **这次是拿扫视效率和页面长度换形态一致性，是刻意的。**
 * 真要收回，先把 `AlbumCarousel` 那条窥视比例调大（卡片会跟着变小）。
 *
 * ## 通栏
 *
 * 窥视量要露到屏幕边缘，所以这一行必须**通栏** —— 详情页正文那一层 `Column` 不带左右边距
 * （边距由各块自己加，见 `DetailContent` 的说明），正是为了这里。
 * 标题仍自己带回页面边距，落在页面的 16dp 竖线上。
 *
 * 条数由 `DetailViewModel` 给（见那边的 `RECOMMEND_LIMIT`）；两张以上首尾无限循环。
 *
 * 封面和标题分别走 `AlbumCover` / `maskedTitle`（在 `AlbumCard` 内部），
 * **工作场合模式自动生效**，这里不需要再判断 `LocalWorkMode`。
 */
@Composable
fun RecommendRow(
    albums: List<AlbumBrief>,
    imgDomains: List<String>,
    onAlbumClick: (AlbumBrief) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        // 这一段自己带回页面边距 —— 通栏的是下面那条轮播，标题仍要对齐页面的 16dp 竖线
        SectionTitle(
            icon = Icons.Outlined.Whatshot,
            text = "热门推荐",
            modifier = Modifier.padding(horizontal = Spacing.lg),
        )

        AlbumCarousel(
            items = albums,
            imgDomains = imgDomains,
            onAlbumClick = onAlbumClick,
        )
    }
}
