package com.wnacgreader.app.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Whatshot
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.wnacgreader.app.data.api.dto.AlbumBrief
import com.wnacgreader.app.data.repo.RECOMMEND_LIMIT
import com.wnacgreader.app.ui.common.AlbumCard
import com.wnacgreader.app.ui.common.AlbumMeta
import com.wnacgreader.app.ui.common.DEFAULT_COLUMNS
import com.wnacgreader.app.ui.common.SectionTitle
import com.wnacgreader.app.ui.theme.Spacing

/**
 * 详情页底部的「热门推荐」：一行**固定三张**，点了进那本的详情页。
 *
 * 和 `PreviewGrid` 一样，它是**增值信息** —— 拿不到就整块不出现。这块显不显示由调用方决定，
 * 这里只管画。
 *
 * ## 为什么是三个
 *
 * [RECOMMEND_LIMIT] 同时也是接口的抽样条数，正好对上列表页的 [DEFAULT_COLUMNS] 三列网格，
 * 卡片宽度和分类页看到的一模一样。多几张就得横向滑 —— 那是在详情页里再塞一个滚动容器。
 *
 * ## 为什么用普通 `Row` 而不是 `LazyRow`
 *
 * 固定三张不需要懒加载，而且详情页正文是 `verticalScroll(Column)` ——
 * 在里面再放一个横向 `scrollable` 只会多一份手势竞争
 * （`PreviewGrid` 和首页 `RecommendPane` 都记录过「懒容器塞进纵向滚动」的坑）。
 *
 * ## 卡片宽度不许写死
 *
 * 每张卡走 `weight(1f)`，宽度由父 `Row` 分 —— 详情页正文那层 `Column` 已经
 * `padding(horizontal = Spacing.lg)`，和 `AlbumGrid` 的 `contentPadding` 是同一个值，
 * 可用宽度相同，所以这里的卡片宽度**天然等于**列表页三列网格的卡片宽度。
 * 在这里补一个 `width(120.dp)` 之类的字面量，两边就会漂。
 *
 * 封面和标题分别走 `AlbumCover` / `maskedTitle`（在 [AlbumCard] 内部），
 * **工作场合模式自动生效**，这里不需要再判断 `LocalWorkMode`。
 */
@Composable
fun RecommendRow(
    albums: List<AlbumBrief>,
    imgDomains: List<String>,
    onAlbumClick: (AlbumBrief) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        SectionTitle(icon = Icons.Outlined.Whatshot, text = "热门推荐")

        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            albums.take(RECOMMEND_LIMIT).forEach { album ->
                AlbumCard(
                    album = album,
                    imgDomains = imgDomains,
                    onClick = { onAlbumClick(album) },
                    modifier = Modifier.weight(1f),
                    // 要的是「封面 + 标题 + 页数/分类」。`AlbumCard` 默认只给类别，
                    // 所以这里显式补齐。取法和 `AlbumList.defaultAlbumMeta` 一致：
                    // `pages` 为 0 时那一项直接不出现，不写「0P」。
                    meta = listOfNotNull(
                        AlbumMeta("${album.pages}P", Icons.Outlined.Description)
                            .takeIf { album.pages > 0 },
                        AlbumMeta(album.category.ifBlank { "未分类" }, Icons.Outlined.Category),
                    ),
                )
            }
            // 不满三个就把剩下的槽位占掉。**不能省** —— `weight(1f)` 是按剩余空间平分的，
            // 只回来两张时它们会各自撑到半屏宽，比上面的九宫格大一圈，
            // 看着像这一行坏了。空位用 `Spacer` 顶住，卡片宽度才恒定
            // （同 `PreviewGrid` 末尾补空位的做法）。
            repeat(RECOMMEND_LIMIT - albums.take(RECOMMEND_LIMIT).size) {
                Spacer(Modifier.weight(1f))
            }
        }
    }
}
