package com.nekotoon.app.ui.theme

import androidx.compose.animation.core.AnimationVector4D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing as ComposeEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TwoWayConverter
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/**
 * 动效尺度。**只在这里取值**，不要在各页面现写 `tween(247)`。
 *
 * 在这之前全项目只有一个动画时长字面量（`AlbumCover` 的 `900`），
 * 其余动画走的是 Navigation 的库默认值 —— 四个方向都是 `tween(700)` 的交叉淡化。
 *
 * ## 三条使用规则 ★
 *
 * 1. **位移 / 尺寸 / 缩放 → spring**（[Spatial] / [Snappy] / [Settle] / [Flight]）。
 *    固定时长的曲线在任何一次手势打断下都会「从头重放」，弹簧是速度连续的 ——
 *    这正是这次改造要的手感。
 * 2. **透明度和颜色 → [fade]（tween）**。弹簧对这两个量没有物理意义，
 *    而且过冲会让 alpha 越过 1 再弹回来，看起来是「闪一下」。
 * 3. **跟手拖拽 → 不要用任何 spec**（直接赋值）。手指位置是**输入**不是动画终点：
 *    `HorizontalPager` 的拖动、`ModalBottomSheet` 的拖拽、`Slider` 的拖动、
 *    `ZoomablePage` 的 pinch/pan 都在此列。松手之后的吸附才用 spring。
 *
 * ## 只有这几处该用 tween / 不用动画
 *
 * | 场景 | 用什么 |
 * |---|---|
 * | 透明度、颜色、tint | [fade] |
 * | 跟手拖拽中的位置 | 无 spec |
 * | 阅读器纵向 seek（`ReaderScreen` 的 `scrollToItem`） | 无 spec —— **刻意**，跨几百项做滚动动画又慢又没意义 |
 * | 进度条拖动中的页码文字 | 无 spec（每帧都变） |
 * | 主题深浅切换 | `ThemeReveal` 的圆形展开（快照位图 + 圆形裁剪），**不是**逐 token 的颜色过渡 |
 *
 * 辅助功能：`tween` / `spring` 都会读系统的「动画时长缩放」，用户在开发者选项里
 * 设为 0 时自动退化为瞬时切换，不需要额外代码。
 *
 * > **2026-09-21 更新：`MaterialTheme.motionScheme` 已经接上了** —— 但**只接在
 * > 页面转场那一处**（`AppNav.pageTransitions()`）。原话是「刻意不接，它还挂着
 * > `@ExperimentalMaterial3Api`，等稳定再一次性接」；用户为了和 M3 组件的动感一致
 * > 明确要求用它，于是接受了那个实验 API。
 * >
 * > ⚠️ **本文件里那些手写的 spec 仍然有效**，服务的是**页面内部的小元素**
 * > （指示器、色条、展开收起、阅读器上下栏）。那些地方 `motionScheme` 要么读不到
 * > （非 composable 上下文），要么粒度不对（它只有 空间/效果 × 快中慢 六档）。
 * > **两套并存是有意的**，别去「统一」成一套。
 */
object Motion {

    /**
     * 时长。只有 tween 用得上 —— spring 的「时长」由 `stiffness` 表达。
     *
     * 全部是 20 的倍数，和 [Spacing] 的 4 倍数同一套心算习惯。
     */
    object Duration {
        /** 80ms：颜色、tint、图标 crossfade。再长会「黏手」。 */
        const val Instant = 80

        /** 160ms：淡入淡出、三态切换、网格/列表交叉淡入。 */
        const val Fast = 160

        /** 240ms：阅读器上下栏进出、页面内的中等长度过渡。 */
        const val Medium = 240

        /** 320ms：共享元素飞行。唯一允许「慢」的地方。 */
        const val Slow = 320

        /** 640ms：深浅切换的圆形散开。取自 NeriPlayer `THEME_REVEAL_DURATION_MILLIS`。 */
        const val RevealExpand = 640

        /** 560ms：深浅切换的收回。取自 NeriPlayer `THEME_REVEAL_REVERSE_DURATION_MILLIS`。 */
        const val RevealCollapse = 560
    }

    /**
     * 曲线。
     *
     * ⚠️ 类型标注写的是 `ComposeEasing`（`androidx.compose.animation.core.Easing`
     * 的**导入别名**）—— 不别名的话，这个嵌套 object 会把同名的库类型整个遮住，
     * `val Standard: Easing` 会解析成 `Motion.Easing` 而编译不过。
     */
    object Easing {
        /** M3 标准曲线。tween 的默认选择。 */
        val Standard: ComposeEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

        /** 减速：进场、展开动画的透明度部分。 */
        val Decelerate: ComposeEasing = CubicBezierEasing(0f, 0f, 0f, 1f)

        /** 加速：退场、收起。 */
        val Accelerate: ComposeEasing = CubicBezierEasing(0.3f, 0f, 1f, 1f)

        /** 深浅切换散开。取自 NeriPlayer 的 `SmoothInOut`。 */
        val RevealExpand: ComposeEasing = CubicBezierEasing(0.45f, 0f, 0.15f, 1f)

        /** 深浅切换收回。取自 NeriPlayer 的 `EmphasizedAccelerateSoft`。 */
        val RevealCollapse: ComposeEasing = CubicBezierEasing(0.55f, 0f, 0.3f, 1f)
    }

    /**
     * 位移 / 尺寸 / 缩放：默认。
     *
     * `dampingRatio = 0.9` 允许**极轻微**的过冲 —— 运动这才有「落点」。
     * 整数页位移用更低的阻尼（< 0.7）会明显超调，整屏尺度上读作「飘」，
     * 只有小元素（图标、chip）才吃得住那股劲。
     */
    val Spatial: SpringSpec<Float> =
        spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)

    /** 小元素（色条、指示器、进度条）：更快、且不过冲。 */
    val Snappy: SpringSpec<Float> =
        spring(dampingRatio = 1f, stiffness = Spring.StiffnessMedium)

    /** [Snappy] 的 `Dp` 版 —— 给 `animateDpAsState` 的尺寸动画用。 */
    val SnappyDp: SpringSpec<Dp> =
        spring(dampingRatio = 1f, stiffness = Spring.StiffnessMedium)

    /** 会「落」下来的东西（展开收起、底部操作条升起）：允许一点回弹。 */
    val Settle: SpringSpec<Float> =
        spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessLow)

    /**
     * 共享元素飞行。**唯一作用在 [Rect] 上的**：插值同时覆盖位置和尺寸。
     *
     * ⚠️ 不传 `visibilityThreshold` —— 它对 `Rect` 没有合适的常量，
     * 传 `Rect.Zero` 会让收敛判据变成「四个分量都为 0」，动画永远结束不了。
     *
     * ⚠️ **目前仍然没有调用方。** 2026-10-14 做封面形变时，飞行的矩形是从一条
     * 0..1 的进度 lerp 出来的（进度由详情页那条路由动画给，进入退出共用），
     * 所以实际用的是 [entryMorph]。保留这一条是因为 [RectConverter] 和它配套、
     * 而且「同时插值位置与尺寸」这个能力迟早用得上 —— **不是**没人管的死代码。
     */
    val Flight: SpringSpec<Rect> =
        spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMediumLow)

    /** 阅读器进出的内容缩放。比 [Spatial] 软一点，因为它是大画面的运动。 */
    val Floor: SpringSpec<Float> =
        spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessLow)

    /** 「简洁」档按下 / 松手的缩放：卡片微缩，像按在实体画册上。 */
    val pressIn: SpringSpec<Float> = spring(dampingRatio = 1f, stiffness = 1400f)
    val pressOut: SpringSpec<Float> = spring(dampingRatio = 0.62f, stiffness = 420f)

    /** 玻璃浮层按压微膨（1.04f）与胶囊开关滑块弹簧。 */
    val glassPress: SpringSpec<Float> = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow)
    val switchThumb: SpringSpec<Float> = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)

    /**
     * tab 之间切换的时长：**跟着跨过的页数走**（[distance] 是相隔几页）。
     *
     * 两个极端都不对：
     * - 一律用 [Duration.Medium]：跨 3 页时 240ms 内要走 3 屏，中间页糊成一片，
     *   看起来像是在抖而不是在滑。
     * - 一律按距离线性放大：相邻 tab 也要等半秒，日常最高频的操作变得拖泥带水。
     *
     * 所以只对**跨页**加时间，且封顶在 [Duration.Slow] —— 跨 2 页和跨 3 页
     * 花的时间一样，因为"更远"这件事已经由中间页飞过的数量表达出来了。
     *
     * ⚠️ 这里**只管页面内容怎么滑**，跟底栏那颗选中背景无关 —— 那颗是 [tabIndicator]。
     * 2026-10-14 一度把它也换成弹簧，用户明确说了「不是页面切换有这种感觉」，已换回。
     *
     * @param distance 相隔的页数，相邻为 1
     */
    fun tabSwitch(distance: Int): FiniteAnimationSpec<Float> = tween(
        durationMillis = (Duration.Medium + Duration.Instant * (distance - 1))
            .coerceAtMost(Duration.Slow),
        easing = Easing.Standard,
    )

    /** 透明度 / 颜色：一律 tween，见类注释第 2 条。 */
    fun <T> fade(durationMillis: Int = Duration.Fast): FiniteAnimationSpec<T> =
        tween(durationMillis, easing = Easing.Standard)

    // ⚠️ 这里原本还有一个 `Motion.page`，是页面转场的位移分量。
    // 2026-09-21 页面转场改用 `MaterialTheme.motionScheme` 之后它就没人用了，已删。
    // **不要因为「页面转场需要一个 spec」把它加回来** —— 那件事现在归 `pageTransitions()`。

    /** 同上，给 `slideInHorizontally` / `slideInVertically` 用的整数偏移版本。 */
    val pageOffset: FiniteAnimationSpec<IntOffset> =
        tween(Duration.Medium, easing = Easing.Standard)

    /**
     * 同上，[Settle] 的 `IntOffset` 版 —— 给**可被打断的展开收起**用
     * （浮起菜单从按钮背后升起）。
     *
     * 与 [pageOffset] 的差别就是规则 1 那条：tween 在连点时会从头重放，弹簧是速度连续的。
     *
     * ⚠️ `visibilityThreshold` 必须显式给：spring 靠它判定收敛，`IntOffset` 上不给会收敛不了。
     */
    val settleOffset: SpringSpec<IntOffset> = spring(
        dampingRatio = 0.82f,
        stiffness = Spring.StiffnessLow,
        visibilityThreshold = IntOffset.VisibilityThreshold,
    )

    /**
     * 同上，[Settle] 的 `IntSize` 版 —— 给 `expandVertically` / `shrinkVertically` 用
     * （展开收起的那两块高度）。
     *
     * ⚠️ 与 [settleOffset] 是**两个类型**，不能互相顶替：`AnimatedVisibility` 的
     * 纵向展开收的是尺寸（`IntSize`），位移那几条收的才是 `IntOffset`。
     */
    val settleSize: SpringSpec<IntSize> = spring(
        dampingRatio = 0.82f,
        stiffness = Spring.StiffnessLow,
        visibilityThreshold = IntSize.VisibilityThreshold,
    )

    /**
     * 底栏那颗**选中背景**（滑动高亮胶囊）的位移。
     *
     * ## 两个旋钮，别搞混 ★
     *
     * 弹簧只有两个自由度，手感全由它们决定 —— 调之前先认清说的是哪一个：
     *
     * | 旋钮 | 管 | 往哪调 |
     * |---|---|---|
     * | `stiffness` 刚度 | **软 / 硬**（多快收住） | 越小越**软、越慢** |
     * | `dampingRatio` 阻尼 | **弹 / 不弹**（过冲量） | 越接近 1 越**不弹** |
     *
     * ⚠️ 0.6 的错：**阻尼给了弹性、刚度却留在 `Medium`(1500)** —— 结果是一下又尖又快的
     * 甩动，用户的原话是「太硬太快」。**弹不等于柔**：要「丝滑」得靠降刚度（拉长收束），
     * 阻尼只负责收尾那一点点回落。
     *
     * ## 当前取值
     *
     * 过冲 `e^(-π·0.75/√(1-0.5625)) ≈ 2.8%` —— 收尾有一下**极轻**的回落；
     * 刚度取 [Spring.StiffnessLow]，收束约 0.4~0.5s，比原来慢一倍多。
     * 「软」这条线再往下还有 [Spring.StiffnessVeryLow]，但那个档在每日常用的
     * tab 切换上会显得拖。
     */
    val tabIndicator: SpringSpec<Float> = spring(
        dampingRatio = 0.75f,
        stiffness = Spring.StiffnessLow,
    )

    /**
     * 封面形变的**进入**进度：0 = 封面还在列表里，1 = 已经落到详情页那张上。
     * 详情页那条路由的 `enterTransition` / `popEnterTransition`、以及搜索页**走形变**时
     * 那几条转场也用它 —— 页面淡入和飞行必须同步（搜索页从首页进来时没有飞行，
     * 走的是统一那套滑动，见 `AppNav` 里 `Routes.SEARCH` 的注释）。
     *
     * ## 为什么它比 [tabIndicator] 更软 ★
     *
     * **弹簧的收敛时间与距离无关** —— 同一根弹簧跑 90dp（底栏那颗胶囊）和跑大半屏
     * （封面从列表飞到详情页），花的时间一样多，于是后者的**速度**高得多，读起来
     * 就是「太快、没有落点」。所以跨整屏的这条必须单独降刚度，**不能和胶囊共用一档**。
     *
     * ⚠️ **2026-10-14：刚度从 `100f`（约 1s）提到 [Spring.StiffnessLow]（约 0.65s）。**
     * 「跨整屏要降刚度」那条理由仍然成立（所以没和胶囊共用），但 100f 是过头了 ——
     * 用户反馈「有点影响效率」，而飞这一秒里页面是吃点击的。
     * ⚠️ 这两个值只属于「跨整屏的飞行」，别顺手拿去改底栏那颗胶囊。
     */
    val entryMorph: SpringSpec<Float> = spring(
        dampingRatio = 0.85f,
        stiffness = Spring.StiffnessLow,
    )

    /**
     * 同上的**退场**侧，再快一档（约 0.45s）。
     *
     * ## 为什么进出不对称
     *
     * 进的时候用户刚点完封面、正在看它飞过去，从容一点是值得的；
     * **退的时候用户已经按了返回、想接着看列表了** —— 而详情页在整个退场动画里仍然占着
     * 满屏、照样吃点击（没有任何 API 能让一个正在退场的页面放过点击）。所以退场这一侧
     * 的时长**直接等于用户被卡住的时间**，能短就短。
     *
     * 路由的 `popExitTransition` 也用它：页面淡出得比封面飞回还慢的话，多出来的那段是白等。
     */
    val exitMorph: SpringSpec<Float> = spring(
        dampingRatio = 0.9f,
        stiffness = Spring.StiffnessMediumLow,
    )

    /**
     * **原地长大 / 缩回**那一类的进度：设置行 → 设置二级页（`MorphContent.Page`）。
     *
     * 比 [entryMorph] 硬得多，这是有据的 —— [entryMorph] 的软是按**跨大半屏**定的
     * （弹簧的收敛时间与距离无关，跑得越远速度越高，所以长距离必须降刚度）；
     * 而设置页是**原地长大**：一行宽 → 全屏宽，水平方向几乎没动。
     * 拿那根为长距离定的弹簧去跑，读出来就只剩「慢」，像卡住了。
     * 2026-10-14 用户反馈「收起太慢了」。
     *
     * ⚠️ **2026-10-14 第二次调**：起初是 `dampingRatio = 1f` + `StiffnessMediumLow`
     * （取满是怕 alpha 过冲），但实测「不顺畅、怪怪的」—— **阻尼取满等于完全没有回落**，
     * 收尾是「停住」而不是「落下来」。这一档的透明度分量本来就没走弹簧
     * （路由那条 `fadeIn` / `fadeOut` 现在跟着这条 spec，但 alpha 过冲的实际影响
     * 远小于「整块东西收尾发死」）。改成和 `Motion.Settle` 同参数：
     * 低刚度（收得慢）+ 0.82 阻尼（收尾一下极轻的回落）。
     */
    val sectionExpand: SpringSpec<Float> = spring(
        dampingRatio = 0.82f,
        stiffness = Spring.StiffnessLow,
    )

    /**
     * 作品列表**整批换新**时的错峰浮入（`AlbumGrid` / `AlbumList` 共用）。
     *
     * 只在整批换新时播：搜索落地、换分类、首次进某页。追加（加载更多）不播 ——
     * 那时用户在滚，视口里只露两三条新内容，错峰读出来是「有点迟」而不是「一行行铺开」。
     *
     * 全部项由**同一条时间轴**驱动（`entryProgress` 把 0..1 按行号切成窗口），
     * 不是每项各起一个 `Animatable` —— 所以项滚出屏幕再滚回来时读到的时间轴
     * 早已走完，天然不会重播。
     *
     * ⚠️ **这里用 tween 而不是 spring，是对类注释第 1 条的例外。**
     * spring 既没有固定时长、也没有 `delayMillis`，切不出确定的窗口；
     * 而入场动画不可能被手势打断（列表还没开始交互），spring 的「速度连续」用不上。
     */
    object EntryStagger {
        /** 单项从起点浮到落位的时长。 */
        const val ItemMillis = 300

        /** 相邻两行之间的错开量。 */
        const val RowStepMillis = 50

        /** 错开的封顶行数 —— 更靠下的行不再往后排，免得整批拖长。 */
        const val MaxRowSteps = 8

        /** 时间轴总长：最后一行起步，再加单项时长。 */
        const val TotalMillis = ItemMillis + RowStepMillis * MaxRowSteps

        /** 起点相对落点的下移量。 */
        val Lift: Dp = 12.dp
    }
}

/**
 * [Rect] 的 `TwoWayConverter`，给 `Animatable(Rect.Zero, RectConverter)` 和
 * `Motion.Flight` 用。
 *
 * 手写而不是引用库里的 `Rect.VectorConverter`：那个扩展在哪个 artifact
 * （`animation` 还是 `animation-core`）随版本变过，手写 10 行省掉一类
 * 「升级后编译不过」的噪音。
 */
val RectConverter: TwoWayConverter<Rect, AnimationVector4D> = TwoWayConverter(
    convertToVector = { AnimationVector4D(it.left, it.top, it.right, it.bottom) },
    convertFromVector = { Rect(it.v1, it.v2, it.v3, it.v4) },
)
