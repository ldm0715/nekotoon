package com.wnacgreader.app.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Whatshot
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.wnacgreader.app.data.api.dto.AlbumBrief
import com.wnacgreader.app.data.repo.RECOMMEND_LIMIT
import com.wnacgreader.app.ui.common.AlbumCard
import com.wnacgreader.app.ui.common.DEFAULT_COLUMNS
import com.wnacgreader.app.ui.common.SectionTitle
import com.wnacgreader.app.ui.theme.Spacing

/**
 * 详情页底部的「热门推荐」：一行**固定几张**（张数 = [DEFAULT_COLUMNS]），点了进那本的详情页。
 *
 * 和 `PreviewGrid` 一样，它是**增值信息** —— 拿不到就整块不出现。这块显不显示由调用方决定，
 * 这里只管画。
 *
 * ## 为什么是「跟着网格列数走」，而不是写死张数
 *
 * 这一行的存在意义之一是**卡片宽度和分类页看到的一模一样**（见下面「卡片宽度不许写死」）。
 * 所以张数不能独立取值 —— 网格改成 2 列之后，这里必须跟着变 2，
 * 否则同一张作品卡在详情页比在列表页窄一截，就是「卡片大小不一」。
 *
 * ⚠️ **不要改成用 [RECOMMEND_LIMIT]** —— 那是**数据层**的常量，同时是接口的
 * `limit` 参数（`BrowseRepo.recommendQuery`）。为一个纯视觉理由去动它，等于
 * 顺带改了请求行为。多抽回来的那一张不显示是可以接受的代价。
 *
 * ## 为什么用普通 `Row` 而不是 `LazyRow`
 *
 * 数量固定、不需要懒加载，而且详情页正文是 `verticalScroll(Column)` ——
 * 在里面再放一个横向 `scrollable` 只会多一份手势竞争
 * （`PreviewGrid` 和首页 `RecommendPane` 都记录过「懒容器塞进纵向滚动」的坑）。
 *
 * ## 卡片宽度不许写死
 *
 * 每张卡走 `weight(1f)`，宽度由父 `Row` 分 —— 详情页正文那层 `Column` 已经
 * `padding(horizontal = Spacing.lg)`，和 `AlbumGrid` 的 `contentPadding` 是同一个值，
 * 可用宽度相同，所以这里的卡片宽度**天然等于**列表页网格的卡片宽度。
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
    val shown = DEFAULT_COLUMNS
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        SectionTitle(icon = Icons.Outlined.Whatshot, text = "热门推荐")

        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            albums.take(shown).forEach { album ->
                AlbumCard(
                    album = album,
                    imgDomains = imgDomains,
                    onClick = { onAlbumClick(album) },
                    modifier = Modifier.weight(1f),
                    // 类别和页数由 `AlbumCard` 自己画在封面底部的胶囊里 ——
                    // 这里**不要**再传 `meta` 补一遍，那会让「67P 同人誌／漢化」
                    // 在胶囊下面又出现一行。
                )
            }
            // 不满就把剩下的槽位占掉。**不能省** —— `weight(1f)` 是按剩余空间平分的，
            // 只回来一张时它会撑满整行，比列表页的网格大一圈，看着像这一行坏了。
            // 空位用 `Spacer` 顶住，卡片宽度才恒定（同 `PreviewGrid` 末尾补空位的做法）。
            repeat(shown - albums.take(shown).size) {
                Spacer(Modifier.weight(1f))
            }
        }
    }
}
