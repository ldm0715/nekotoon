package com.nekotoon.app.ui.common

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import kotlin.math.abs
import kotlinx.coroutines.flow.drop

/**
 * **窄屏**（行宽 < [Sizes.CarouselWideMin]）两侧各露出的宽度，占轮播这一行可用宽度的比例。
 *
 * ⚠️ **窥视量和卡片宽度是锁死的**（卡片要居中且两侧等宽露边）：
 * `卡片宽 = 行宽 - 2 × 窥视量`。这个值调**小**卡片会变**大**，方向是反的。
 *
 * 0.285 落在「行宽 331dp → 卡片约 142dp」——和网格卡（165dp 上下）同档，
 * 两侧露得多一些。改之前先把目标卡片宽度反推出来核对一遍：
 * 这里出过一次「照着 15% 写、结果卡片被顶到 433dp 高」的事。
 *
 * ⚠️ **不要给它加绝对宽度上限**。试过让卡片在宽屏下不跟着行宽长胖，结果窥视区反过来
 * 比卡片还宽，「两侧的空隙大过中间那本」—— 见 [AlbumCarousel] 里那段说明。
 * 宽屏那一档因此不是「加个上限」，而是**改张数**（[WIDE_CARD_COUNT]）。
 */
private const val PEEK_FRACTION = 0.285f

/**
 * 宽屏（行宽 ≥ [Sizes.CarouselWideMin]）一屏摆几张。
 *
 * 手机竖屏一屏 3 张（正中 + 两侧各露一角）时卡片 = 行宽 × 0.43，行宽一到平板就是 290dp 上下 ——
 * 一屏只扫得到两本半，卡片还比网格卡大出一倍。宽屏改摆 5 张均分，卡片回到 130dp 上下。
 *
 * ⚠️ 张数一变，卡间距占的宽度要跟着重算（`卡片宽 = (行宽 − (张数−1) × 卡间距) / 张数`）——
 * 别只改这个数而让窥视量还按比例算，那样最外侧那张会压不进行宽。
 */
private const val WIDE_CARD_COUNT = 5

/**
 * **窄屏**侧卡缩放：`1 - 0.15`，即退到最边上时缩到 0.85。
 *
 * ⚠️ **宽屏不用它**（[WIDE_CARD_COUNT] 那一档）。缩放是绕**内缘**收的，收缩量
 * （0.15 × 卡宽 ≈ 20dp）全落在卡片**外侧** —— 窄屏每侧只有一层邻卡，看不出来；
 * 宽屏一摆 5 张，「邻卡 → 第二张侧卡」的缝就变成 `8 + 20 = 28dp`，比
 * 「中央卡 → 邻卡」的 8dp 宽出一大截，5 张之间看着疏密不匀。
 * 宽屏那一档因此**只留遮罩**：5 张等大、间距一律 [Spacing.sm]。
 */
private const val SIDE_SCALE_DROP = 0.15f

/** 侧卡遮罩的最大不透明度（退到最边上时）。 */
private const val SIDE_DIM_MAX = 0.55f

/**
 * 拖动时，位移超过**卡片宽度的这个比例**就判定翻页；不到就弹回原张。
 *
 * 默认是 0.5 —— 在这个尺寸下（卡片约 170dp）意味着要拖过约 85dp 才作数，
 * 手上一半的划动被判成「不算数」再弹回来，读起来是黏、是硬。0.25 是「拖过四分之一就翻」。
 *
 * ⚠️ 与 `pagerSnapDistance` 的副作用方向相反：这个只让翻页更**容易**，
 * 不会翻过头（落点仍是一张）。
 */
private const val SNAP_POSITIONAL_THRESHOLD = 0.25f

/** 无限循环的圈数。总页数 = `items.size * LOOP_SETS`，初始页落在正中那一圈。 */
private const val LOOP_SETS = 1000

/**
 * 一组作品的 3D 轮播。首页推荐流每一行都是它，详情页的「热门推荐」也是。
 *
 * 屏幕正中一张完整卡片，左右各露出邻卡一角（窄屏 3 张、宽屏 5 张，见 [PEEK_FRACTION] /
 * [WIDE_CARD_COUNT]）；侧卡压一层暗色遮罩，**窄屏**再缩到 0.85（宽屏不缩，见
 * [SIDE_SCALE_DROP]）。松手吸附回正中（回弹走 [Motion.Spatial]），每次**吸附到位**震一下，
 * 首尾无限循环。
 *
 * ## 行宽 = 内容宽 − 2 × 页边距 ★
 *
 * ⚠️ 轮播**自己收进页面边距**（[Spacing.lg]），**不通栏**。调用方不要再左右留边 ——
 * 组件内部已经加了，外面再加就是两份。
 *
 * 通栏那套是为了让窥视露到**屏幕**边缘。但宽屏下内容列被限宽居中、两侧本来就有留白，
 * 行缘根本不是屏幕边缘 —— 通栏在那里只是让它比同页其他块宽出两个页边距
 * （真机报障：首页那条比搜索框还宽、详情页「热门推荐」也顶出去）。
 * 收进之后两端卡片切在那条 16dp 竖线上，与搜索框逐像素对齐。
 *
 * ## 为什么不用实时高斯模糊
 *
 * 侧卡的「后退感」靠缩放 + 遮罩表达，不叠 `blur`。模糊要离屏缓冲，滚动时每帧重建，
 * 帧率代价远大于它买到的观感 —— 这个取舍是明确的，不要「补」回来。
 *
 * ## ⚠️ 每帧都在变的量必须在绘制期读
 *
 * 侧卡位置由 [pageOffsetOf] 算，它读 `PagerState.currentPage` / `currentPageOffsetFraction`。
 * 这两个读**只能发生在 `graphicsLayer { }` / `drawWithContent { }` 的 lambda 里** ——
 * 那里是绘制期，值变只失效绘制、不触发重组。提到组合期去算，整张卡每帧重组一次。
 */
@Composable
fun AlbumCarousel(
    items: List<AlbumBrief>,
    imgDomains: List<String>,
    onAlbumClick: (AlbumBrief) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return

    // 只有一张时不循环 —— 否则同一张卡会一直转回来，读起来像卡住了。
    val looping = items.size > 1
    val pageCount = if (looping) items.size * LOOP_SETS else 1
    val pagerState = rememberPagerState(initialPage = pageCount / 2) { pageCount }

    // ⚠️ `settledPage` 而不是 `currentPage`：后者过半就更新，前者**停下之后**才更新 ——
    // 正合「吸附到位」。下拉一点点又弹回原页时页码没变，不震；连滑跨多页只震一次。
    // `drop(1)` 挡掉首次组合那一次 emit，否则一进首页整列轮播挨个震一遍。
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.drop(1).collect {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    BoxWithConstraints(
        // 隔离挂在**外层这个盒子**上，不是挂在 pager 的 modifier 上：
        // 手指事件在 Main 通道**从最里层往根走**，pager 内部的 scrollable 先拿到、先消费，
        // 我们这一层只吃它没吃掉的（滚到边界、或落在没有可滚子节点的位置）。
        // 挂在父节点上「子级先」这件事才是结构上成立的，不靠修饰符顺序推断。
        // KDoc 与那条「绝不改成每帧无条件 consume」的警告见 [isolateHorizontalScroll]。
        // ⚠️ 顺序：`isolateHorizontalScroll` 在 `padding` **之前** —— 手势区域要盖住整行
        //    （含两侧那条页边距），否则在页边距上横滑会落到页面自己的 tab 切换上。
        // ⚠️ `padding` 在**这一层**：`maxWidth` 因此已经扣掉了页边距，下面那两档算式
        //    量到的就是「卡片真正能用的行宽」。理由见类头「行宽」那节。
        modifier = modifier
            .fillMaxWidth()
            .isolateHorizontalScroll()
            .padding(horizontal = Spacing.lg),
    ) {
        // 卡片宽 = 行宽 − 2 × peek。**窄屏按比例、宽屏按张数** —— 两档的算法不同。
        //
        // ⚠️ 曾经试过给卡片加一个绝对宽度上限（宽屏下不让它跟着行宽长胖）。**退回来了**：
        // 上限一旦小于「比例算出来的卡宽」，窥视区就会反过来比卡片还宽 —— 表现是
        // 「中央那本两边的空隙大得离谱」，卡片与两侧的关系失去比例感。
        // 这个组件卖的是一张主视觉 + 两侧**可预期**的露出，比例一破就不成立。
        //
        // ⚠️ 宽屏这一档量的是**这一行的可用宽度**，不是窗口宽度分档（`LocalWindowWidth`）——
        // 同 `AlbumGrid` 的列数、列表视图的分列，卡片尺寸跟着可用宽度走。
        // 平板竖持（约 711dp）落在 COMPACT 那一档，但它早就该摆 5 张了。
        val wide = maxWidth >= Sizes.CarouselWideMin
        val peek = if (wide) {
            // 5 张均分。卡间距是**固定值**，所以这里不能用「行宽的比例」：
            // 纯比例会让最外侧那张的边压不进行宽，边上多出一条第 6 张的缝。
            val card = (maxWidth - Spacing.sm * (WIDE_CARD_COUNT - 1)) / WIDE_CARD_COUNT
            (maxWidth - card) / 2
        } else {
            maxWidth * PEEK_FRACTION
        }
        HorizontalPager(
            state = pagerState,
            // 窥视页本来就在视口内、会被组合；多留一页是为了快滑时下一张封面的请求已经发出，
            // 不留的话翻过去那一帧还是空白格。
            //
            // ⚠️ 试过提到 2、配合 `pagerSnapDistance.atMost(2)` 想让重甩连走两格，
            // **退回来了** —— 实际手感是「经常莫名其妙跳过去两张」，而不是「甩得狠才多走」。
            // 这两个参数要动就一起动，但结论是别动。
            beyondViewportPageCount = 1,
            pageSize = PageSize.Fill,
            contentPadding = PaddingValues(horizontal = peek),
            pageSpacing = Spacing.sm,
            flingBehavior = PagerDefaults.flingBehavior(
                state = pagerState,
                // ⚠️ **不要改成 `PagerSnapDistance.atMost(n)`**：试过 `atMost(2)`，
                // 结果不是「甩得狠才多走」，而是经常一次翻过两张 —— 轮播里翻过头比翻不动更烦。
                // 保持默认的 `atMost(1)`。
                //
                // 默认那条 `spring(stiffness = StiffnessMediumLow)` 阻尼比是 1.0，不回弹。
                // 换成 Spatial 的 0.9，就是「轻微弹簧阻尼感」那一点过冲。
                snapAnimationSpec = Motion.Spatial,
                // 见 [SNAP_POSITIONAL_THRESHOLD]。
                snapPositionalThreshold = SNAP_POSITIONAL_THRESHOLD,
            ),
            // ⚠️ 不传 `key`。循环靠 `page % items.size` 取模，同一件作品会落在很多个 page 上，
            // 拿 `album.id` 当 key 会重复 —— pager 要求 key 唯一。不传时以 index 为 key，天然唯一，
            // 代价只是页面内容不跨页复用；封面缓存在 Coil 那边按 URL 走，不受影响。
        ) { page ->
            val album = items[page % items.size]
            CarouselCard(
                album = album,
                imgDomains = imgDomains,
                pagerState = pagerState,
                page = page,
                // 宽屏不缩（见 [SIDE_SCALE_DROP]）—— 5 张之间的缝才一样宽
                sideScaleDrop = if (wide) 0f else SIDE_SCALE_DROP,
                onClick = { onAlbumClick(album) },
            )
        }
    }
}

@Composable
private fun CarouselCard(
    album: AlbumBrief,
    imgDomains: List<String>,
    pagerState: PagerState,
    page: Int,
    sideScaleDrop: Float,
    onClick: () -> Unit,
) {
    // ⚠️ 遮罩取**页面底色**，不是固定黑（`ui-design.md` §二 那条「封面叠加物用固定黑白」
    // 管不到这里）。区别在于覆盖面：角标胶囊只盖**图片**，固定黑是对的；这里盖的是**整张卡**，
    // 包括下面那条 `surfaceContainerLow` 的标题区 —— 浅色下它接近白，拿黑去压会糊成灰的。
    // 取页面底色的效果是侧卡「褪进背景里」，深浅两套都成立，不用分主题写两个值。
    val scrim = MaterialTheme.colorScheme.background
    // `graphicsLayer` 的 lambda 不是 composable，形状要在组合期取出来。
    val cardShape = AppShapes.Card

    AlbumCard(
        album = album,
        imgDomains = imgDomains,
        onClick = onClick,
        modifier = Modifier
            .graphicsLayer {
                // ⚠️ 偏移量只在这里读一次，下面 `drawWithContent` 里读的是同一个 `off`
                // —— 两处都调 `pageOffsetOf` 也行，但那样两次读之间理论上可能跨帧。
                val off = pageOffsetOf(pagerState, page)
                val d = abs(off).coerceIn(0f, 1f)
                val scale = 1f - sideScaleDrop * d
                scaleX = scale
                scaleY = scale

                // ⚠️ 缩放绕**朝中央那条边**转，不是绕卡片中心。
                // 绕中心的话侧卡会从靠中间那一侧缩走，在它和中央卡之间留下
                // `0.075 × 卡宽 + 卡间距` 的空带（本尺寸下约 21dp）——看起来就是
                // 「中央卡两侧各一条很宽的黑边」。绕内缘转，空带只剩卡间距本身（8dp）。
                // ⚠️ 靠「多露出一点」治不了：黑边 = 卡间距 + 0.075 × 卡宽，
                // 要把它减半得让卡宽掉到 31dp。
                // 侧卡在左（off > 0）时朝中央的是它的右缘，在右时是左缘。
                transformOrigin = TransformOrigin(if (off > 0f) 1f else 0f, 0.5f)

                // 圆角与缩放放同一层：`clip` 先于下面的 `drawWithContent`，
                // 遮罩才会被圆角裁掉（顺序反了就是四个黑角露在外面）。
                shape = cardShape
                clip = true
            }
            .drawWithContent {
                drawContent()
                val d = abs(pageOffsetOf(pagerState, page)).coerceIn(0f, 1f)
                drawRect(scrim, alpha = SIDE_DIM_MAX * d)
            },
    )
}

/**
 * 这一页相对居中页的偏移：`0` = 正在正中，`±1` = 完全退到一侧。
 *
 * ⚠️ 只能在**绘制期的 lambda 内**调用，见 [AlbumCarousel] 的 KDoc。
 */
private fun pageOffsetOf(state: PagerState, page: Int): Float =
    (state.currentPage - page) + state.currentPageOffsetFraction
