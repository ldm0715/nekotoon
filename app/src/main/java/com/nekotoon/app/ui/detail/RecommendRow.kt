package com.nekotoon.app.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Whatshot
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.ui.common.AlbumCard
import com.nekotoon.app.ui.common.SectionTitle
import com.nekotoon.app.ui.common.gridCardWidth
import com.nekotoon.app.ui.theme.Spacing

/**
 * 详情页底部的「热门推荐」：一条**横向滑动**的作品行，点了进那本的详情页。
 *
 * 和 `PreviewGrid` 一样，它是**增值信息** —— 拿不到就整块不出现。这块显不显示由调用方决定，
 * 这里只管画。
 *
 * ## 卡片宽度 = 网格卡片宽度
 *
 * 宽度取 [gridCardWidth]，和分类 / 排行 / 搜索那几个网格算出来的是同一个值 ——
 * 同一张作品卡在详情页不许比列表页胖或瘦。`LazyRow` 里没有 `weight` 可用（它是按内容排的），
 * 所以只能先把宽度算出来。
 *
 * ⚠️ **这里是「页面宽度」，所以约束要通栏拿** —— 自己带 [Spacing.lg] 边距的话量到的是
 * 可用宽度，算出来的卡会窄一圈。
 *
 * ## 画几张：能滑，所以不必挤
 *
 * 按网格卡的宽度，一屏（左右各留 [Spacing.lg]）**只放得下 2 张**。这一行原来是
 * 「张数 = 网格列数」的普通 `Row`，3 列时正好 3 张；09-20 网格改成 2 列之后跟着掉到 2 张，
 * 第 3 本明明拉回来了却画不出来。改横滑之后张数不再由版面决定，拿到几本画几本
 * （条数由 `DetailViewModel` 给，见那边的 `RECOMMEND_LIMIT`）。
 *
 * ## 通栏，边距进 `contentPadding`
 *
 * 详情页正文那一层 `Column` **不带左右边距**（边距由各块自己加，见 `DetailContent` 的说明），
 * 就是为了这一行：横向行不通栏的话，视口两侧各有一块永远划不到的空白，卡片滑到边上会卡住。
 * 左右边距改由 [LazyRow] 的 `contentPadding` 给，首卡因此仍落在页面的 16dp 竖线上。
 *
 * ## 用 `LazyRow` 而不是普通 `Row`
 *
 * 条数多了（最多 6 本）而且只有滑到的才需要出图 —— `LazyRow` 只组合视口里的那两三张，
 * 封面请求数不随条数涨。`PreviewGrid` 记的「懒容器塞进纵向滚动」那个坑是**纵向**懒容器
 * （会拿到无限高约束），横向的 `LazyRow` 放进 `verticalScroll` 是常规组合。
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
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        // 这一段自己带回页面边距 —— 通栏的是下面那条横向行，标题仍要对齐页面的 16dp 竖线
        SectionTitle(
            icon = Icons.Outlined.Whatshot,
            text = "热门推荐",
            modifier = Modifier.padding(horizontal = Spacing.lg),
        )

        BoxWithConstraints {
            val cardWidth = gridCardWidth(maxWidth)
            LazyRow(
                // 与 AlbumGrid 的 horizontalArrangement 同一个值 —— 两处不一致的话，
                // 同一张卡在详情页会比在列表页挤或松。
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                contentPadding = PaddingValues(horizontal = Spacing.lg),
            ) {
                items(albums, key = { it.id }) { album ->
                    AlbumCard(
                        album = album,
                        imgDomains = imgDomains,
                        onClick = { onAlbumClick(album) },
                        modifier = Modifier.width(cardWidth),
                        // 类别和页数由 `AlbumCard` 自己画在封面底部的胶囊里 ——
                        // 这里**不要**再传 `meta` 补一遍，那会让「67P 同人誌／漢化」
                        // 在胶囊下面又出现一行。
                    )
                }
            }
        }
    }
}
