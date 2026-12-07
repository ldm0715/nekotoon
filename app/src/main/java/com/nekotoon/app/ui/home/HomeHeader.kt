package com.nekotoon.app.ui.home

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import com.nekotoon.app.data.prefs.WorkMode
import com.nekotoon.app.ui.common.AppTabRow
import com.nekotoon.app.ui.common.IconButtonSurface
import com.nekotoon.app.ui.common.icon
import com.nekotoon.app.ui.common.label
import com.nekotoon.app.ui.common.next
import com.nekotoon.app.ui.theme.LocalUiStyle
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.appGlass
import com.nekotoon.app.ui.theme.cardContainer
import com.nekotoon.app.ui.theme.glassSolidBorder
import com.nekotoon.app.ui.theme.glassSolidColor
import com.nekotoon.app.ui.theme.isClean
import kotlin.math.roundToInt

/**
 * 把「到底了」那段余量还给表头的连接。挂在 `PullToRefreshBox` 的**内容**上
 * （经 `ui/common/ListTopConnection.kt` 下发，那里有为什么必须在那么深的地方）。
 *
 * 逻辑**逐字照抄** M3 `ExitUntilCollapsedScrollBehavior.onPostScroll` 自己的那一支
 * （`consumed.y >= 0 && available.y > 0` 时 `heightOffset += available.y`）——
 * 记账仍然全是 M3 的，这里只是换了个能收到那段余量的位置，不自己攒偏移。
 *
 * 返回被吃掉的位移：**表头先展开，展开完了才轮到下拉刷新**（`heightOffset` 到 0 之后
 * 返回 0，余量继续往上传给 PTR）。
 */
@Composable
fun rememberHeaderTopConnection(behavior: TopAppBarScrollBehavior): NestedScrollConnection =
    remember(behavior) {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (available.y <= 0f) return Offset.Zero
                val state = behavior.state
                if (state.heightOffset >= 0f) return Offset.Zero
                val before = state.heightOffset
                // 越界由 M3 自己的 setter 收住（`coerceIn(heightOffsetLimit, 0)`）
                state.heightOffset = before + available.y
                return Offset(0f, state.heightOffset - before)
            }
        }
    }

/**
 * 首页表头：展开时两行，往下滑时**跟手**收到一行。
 *
 * ```
 * 展开 (116dp)                        收起 (48dp)
 * ┌───────────────────────────┐      ┌───────────────────────────┐
 * │ ╭───────────────────╮   ◉ │      │ 推荐 分类 排行  ⌕  ◉      │
 * │ │ ⌕ 搜索作品        │     │      └───────────────────────────┘
 * │ ╰───────────────────╯     │
 * │   推荐    分类    排行     │
 * └───────────────────────────┘
 * ```
 *
 * ## ★ 搜索胶囊是**同一个节点缩过去**的
 *
 * 收起态的 ⌕ 不是另一枚键 —— 就是上面那条胶囊。胶囊和圆形键都是
 * `RoundedCornerShape(percent = 50)`，所以**形状根本不用变**，只有宽 / 高 / 位置变：
 * 右缘钉住（始终留出 `显示级别键 + 8dp`），宽从通栏缩到 32dp、高从 48 缩到 32。
 *
 * ⚠️ 所以**不要**改回「胶囊滑走 + 另放一枚 ⌕」：那是两件不相干的事同时发生，
 * 读起来是「有东西划进来」而不是「搜索框缩成了小键」。
 *
 * 内容的左右边距跟着一起收（16dp → 6dp = `(ChipHeight − IconRow) / 2`），
 * 缩到 32dp 时那枚 20dp 的图标正好落在圆心。**边距也是在布局期算的** —— 它必须和宽度
 * 同步跟手，慢一帧图标就会先被压扁。
 *
 * ## 两枚键收起后都是 32dp
 *
 * 收起态那一行就是一条工具条，所以两个键走 `ui-design.md` 里「工具条上 32dp
 * 圆形图标键」那一档（`ListToolbar` 同款）。展开态那一枚跟搜索胶囊同高（48dp）。
 * 简洁档的 tab 胶囊同样跟着 `keySize` 走，收起后与两枚键同高。
 *
 * ## 跟手由 M3 的记账驱动
 *
 * `behavior` 是 `TopAppBarDefaults.exitUntilCollapsedScrollBehavior()`，
 * 它的 `nestedScrollConnection` 挂在 pager 上（见 `HomeScreen`）。
 * 收起量 `state.heightOffset` 是 M3 累加出来的 —— **不自研增量记账**
 * （参照实现 `AVBox/` 自研过两轮、两轮装机 bug，结论在
 * `AVBox/skill/avbox-mobile-ui-spec.md` §6.6）。
 *
 * ## ⚠️ 只在**布局期**读 `heightOffset`
 *
 * 表头里有 `AppTabRow`（Material 档内部是 `PrimaryTabRow` 的 `SubcomposeLayout` + 3 个 tab）。
 * 在组合期读 `state.heightOffset` 算尺寸 = **滚动每一帧都重组整条表头**。所以随收缩变化的量
 * 一律走 `Modifier.layout { }` / `Modifier.offset { }` 的 lambda；只有「收没收起」
 * 这一个**量化过**的布尔量进组合（`derivedStateOf` 只在跨阈值时通知）。
 *
 * ## ⚠️ 节点身份全程稳定
 *
 * 展开态与收起态**不是两棵子树**：一个 `AppTabRow` 节点、一条胶囊、一枚显示级别键，
 * 从头用到尾。用 `if (collapsed) A else B` 或 `AnimatedContent` 换分支会重建
 * `AppTabRow`（Material 档内部的指示器与 SubcomposeLayout 跟着重来）。
 *
 * ## 收缩距离取搜索带的**实测高**
 *
 * `heightOffsetLimit` 默认是 0（= 表头不动），必须由实测值设置；写出前判等，
 * 否则每一帧都写、无限重组。两条都是 AVBox 记过的坑。
 *
 * @param labels 三个 tab 的文字，顺序即下标。
 * @param selectedIndex 当前选中项，由调用方（`HomeScreen`）自己持有，本组件是无状态的。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeHeader(
    behavior: TopAppBarScrollBehavior,
    labels: List<String>,
    selectedIndex: Int,
    onSelectTab: (Int) -> Unit,
    workMode: WorkMode,
    onCycleWorkMode: () -> Unit,
    onSearchClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 简洁 / Editorial 档：搜索已独立移至底栏右侧，顶栏收为单行「Tab 胶囊 + 隐私圆钮」，不折叠。
    if (LocalUiStyle.current.isClean) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = Sizes.TouchTarget)
                .padding(top = Spacing.sm, start = Spacing.lg, end = Spacing.lg, bottom = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppTabRow(
                labels = labels,
                selectedIndex = selectedIndex,
                onSelect = onSelectTab,
                modifier = Modifier.weight(1f),
                cleanHeight = Sizes.ToolbarHeight,
            )
            Spacer(Modifier.width(Spacing.sm))
            IconButtonSurface(
                icon = workMode.icon,
                contentDescription = "显示级别：${workMode.label}（点击切换到${workMode.next().label}）",
                onClick = onCycleWorkMode,
                size = Sizes.ToolbarHeight,
                iconSize = Sizes.IconBar,
            )
        }
        return
    }

    val state = behavior.state
    val density = LocalDensity.current

    // 搜索带实测高 = 收缩距离。见上面「收缩距离取搜索带的实测高」。
    var bandPx by remember { mutableIntStateOf(0) }

    val lgPx = with(density) { Spacing.lg.toPx() }
    val smPx = with(density) { Spacing.sm.toPx() }
    val chipPx = with(density) { Sizes.ChipHeight.toPx() }
    val barPx = with(density) { Sizes.ToolbarHeight.toPx() }
    val touchPx = with(density) { Sizes.TouchTarget.toPx() }
    val slotWPx = with(density) { Sizes.IconButtonSlot.toPx() }

    /** 已收起的像素数。**只在布局期调用**，见类注释。 */
    fun collapsePx(): Int =
        if (bandPx == 0) 0 else (-state.heightOffset).roundToInt().coerceIn(0, bandPx)

    /** 收起进度 0..1。**只在布局期调用**。 */
    fun progress(): Float = if (bandPx == 0) 0f else collapsePx().toFloat() / bandPx

    /**
     * tab 行右端要让出的宽 —— 两个 32dp 的键 + 两条 8dp 缝。
     *
     * ⚠️ 用 `* 3` 让它**比胶囊缩得更快**：让位跟不上时 tab 行的右端还压在键的 x 范围里，
     * 而表头往上收时两者 y 会重叠（圆形键压住「排行」）。填满得早，那一瞬就不存在。
     */
    fun tabReservePx(): Int =
        ((chipPx + smPx) * 2f * (progress() * 3f).coerceAtMost(1f)).roundToInt()

    /**
     * 表头现在是收起态吗。**量化过的派生状态** —— 直接读 `heightOffset` 会让整条表头
     * 每帧重组，这个只在跨过一半时才通知一次，所以下面那两处 `animateDpAsState`
     * 也只有那一下才跑。
     */
    val collapsed by remember {
        derivedStateOf { bandPx > 0 && -state.heightOffset > bandPx * 0.5f }
    }

    // 收起后那排两枚键同高：32dp（工具条图标键那一档）↔ 展开态的 48dp。
    // 尺寸动画是组合期的，但它由上面那个量化状态驱动、跑一次 200ms 左右，不是逐帧。
    val keySize by animateDpAsState(
        targetValue = if (collapsed) Sizes.ChipHeight else Sizes.ToolbarHeight,
        animationSpec = Motion.SnappyDp,
    )
    val keyPx = with(density) { keySize.toPx() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clipToBounds()
            // 表头总高 = 实测自然高 − 收起量。布局期读 → 只失效布局，不重组。
            .layout { measurable, constraints ->
                val collapse = collapsePx()
                val placeable = measurable.measure(constraints)
                val height = (placeable.height - collapse).coerceAtLeast(0)
                layout(placeable.width, height) { placeable.place(0, 0) }
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // 整块随收缩上移。同样是布局期读 —— `offset(y = dp)` 要在组合期算 Dp。
                .offset { IntOffset(0, -collapsePx()) },
        ) {
            // 搜索带：只提供高度。胶囊本身画在下面那层覆盖层上（它不能跟着上移）。
            Spacer(
                Modifier
                    .fillMaxWidth()
                    .height(Spacing.sm + Sizes.ToolbarHeight + Spacing.md)
                    .onSizeChanged { size ->
                        if (size.height != bandPx) {
                            bandPx = size.height
                            state.heightOffsetLimit = -size.height.toFloat()
                        }
                    },
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(Sizes.ToolbarHeight)
                    .padding(horizontal = Spacing.lg),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 与 ShelfScreen 共用同一个组件：Material 档是下划线 tab，
                // 简洁档是浅底胶囊 + 更亮的选中块。
                AppTabRow(
                    labels = labels,
                    selectedIndex = selectedIndex,
                    onSelect = onSelectTab,
                    modifier = Modifier.weight(1f),
                    // 简洁档胶囊跟两枚键同高：展开 48dp、收起 32dp。
                    cleanHeight = keySize,
                )

                Spacer(
                    Modifier.layout { _, _ ->
                        layout(tabReservePx(), 0) {}
                    },
                )
            }
        }

        // 搜索胶囊（覆盖层）。**不在上面那个 Column 里** —— 它不跟着上移，
        // 位置本身就不变，变的只有宽高。见类注释「搜索胶囊是同一个节点缩过去的」。
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .layout { measurable, constraints ->
                    val full = constraints.maxWidth.toFloat()
                    val p = progress()
                    // 右缘钉在「显示级别键左边再留一条缝」。那一枚的可见宽自己在动（48↔32），
                    // 所以每次布局都要重新取。
                    val rightInset = lgPx + keyPx + smPx
                    val maxW = (full - lgPx - rightInset).coerceAtLeast(0f)
                    val wantW = (keyPx + (maxW - keyPx) * (1f - p)).roundToInt()
                    val wantH = (keyPx + (barPx - keyPx) * (1f - p)).roundToInt()
                    val placeable = measurable.measure(Constraints(wantW, wantW, wantH, wantH))
                    // ⚠️ 胶囊是 `Surface(onClick)`，它内部会插 `minimumInteractiveComponentSize()`：
                    // 短边小于 48dp 时节点被撑成 48 并把**内容居中**，所以可见的圆比节点小一圈，
                    // 落点得把这个居中量补回来。（`AppTopBar` 取 `Spacing.sm` 是同一件事的另一面。）
                    val padX = (placeable.width - wantW) / 2f
                    val padY = (placeable.height - wantH) / 2f
                    layout(constraints.maxWidth, (placeable.height + smPx).roundToInt()) {
                        placeable.place(
                            (full - rightInset - wantW - padX).roundToInt(),
                            (smPx - padY).roundToInt(),
                        )
                    }
                },
        ) {
            SearchCapsule(onClick = onSearchClick, progress = ::progress, keySize = keySize)
        }

        // 显示级别键：**单独一层**，全程不重建。展开时在胶囊右边、收起时在 tab 行右边。
        IconButtonSurface(
            icon = workMode.icon,
            contentDescription = "显示级别：${workMode.label}（点击切换到${workMode.next().label}）",
            onClick = onCycleWorkMode,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = Spacing.sm)
                // ⚠️ `IconButtonSurface` 的 48dp 触达槽会把小于它的圆底**居中**（两侧各内缩
                // 一圈），所以这里不能直接写页面边距 —— 要把那一圈补掉，可见的圆才落在
                // 页面 16dp 竖线上。同 `AppTopBar` 取 `Spacing.sm` 的理由，只是这边尺寸在动。
                .offset {
                    val slotW = maxOf(keyPx, slotWPx)
                    val slotH = maxOf(keyPx, touchPx)
                    IntOffset(
                        -(lgPx - (slotW - keyPx) / 2f).roundToInt(),
                        -((slotH - keyPx) / 2f).roundToInt(),
                    )
                },
            size = keySize,
            iconSize = if (collapsed) Sizes.IconRow else Sizes.IconBar,
        )
    }
}

/**
 * 搜索入口：展开时是一条通栏的**假输入框**（点了跳搜索页），收起时缩成 tab 行右端那枚小键。
 *
 * 取 M3 搜索框自己的**形状**，但底色**不取它自己的槽位** —— `surfaceContainerHigh`
 * 靠 `elevation = 6dp` 的 tonal elevation 才抬得起来，本项目零阴影、这一档会塌，
 * 且它经 `remapNeutrals` 钉死彩度、换配色风格纹丝不动。理由全文见
 * `docs/changes/home-search-and-work-mode-toggle.md`。
 *
 * ## 内容边距跟着宽度一起收
 *
 * 收到 32dp 时内宽只剩 20dp，而图标正好是 `Sizes.IconRow`(20dp) —— 落在圆心。
 * 这是算出来的：`(ChipHeight − IconRow) / 2 = 6dp`。
 *
 * ⚠️ 边距**必须在布局期算**（跟着 `progress` 一起），不能在组合期用 `animateDpAsState`
 * 单独跑一段动画：那样滑得快时宽度已经缩到位、边距还在半路，图标会先被压扁再回弹。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchCapsule(onClick: () -> Unit, progress: () -> Float, keySize: Dp) {
    val shape = SearchBarDefaults.inputFieldShape
    val density = LocalDensity.current
    val minPadPx = with(density) { ((Sizes.ChipHeight - Sizes.IconRow) / 2).toPx() }
    val maxPadPx = with(density) { Spacing.lg.toPx() }

    Surface(
        // ⚠️ **不能用可点击的 `Surface`，`appGlass` 不能挂在它的 `modifier` 上。**
        //
        // `Surface(onClick)` / `(selected)` / `(checked)` 那几个重载内部会插一个
        // `minimumInteractiveComponentSize()`（M3 `Surface.kt`：**只有非点击的那个不插**），
        // 而它把 `max(内容, 48dp)` **报给上层** —— 玻璃在它之外就量到 48dp，
        // 它自己的底色在它之内量到真实的 32dp，于是短边小于 48dp 的面上画出
        // **两个同心圆**。这不是新坑：`ui-design.md` §二 与 `IconButtonSurface` 的 KDoc
        // 都记着，`IconButtonSurface` 之所以没事是因为它的 MIS 在**最外层**、玻璃在 MIS 里面。
        //
        // 所以顺序照抄它：MIS 让出槽位 → 真实尺寸 → 玻璃 → clip → 自己挂手势。
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .fillMaxSize()
            .appGlass(
                shape = shape,
                bodyColor = MaterialTheme.colorScheme.cardContainer,
                // 短边会一路缩到 32dp，边饰得跟着缩（同 `IconButtonSurface` 传 `size`）
                minDimension = keySize,
            )
            // `clip` 必须在 `clickable` 之前，否则方形水波纹会露在圆角外
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = glassSolidColor(MaterialTheme.colorScheme.cardContainer),
        border = glassSolidBorder(
            BorderStroke(Sizes.Stroke, MaterialTheme.colorScheme.outlineVariant),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .layout { measurable, constraints ->
                    val pad = (minPadPx + (maxPadPx - minPadPx) * (1f - progress())).roundToInt()
                    val inner = (constraints.maxWidth - 2 * pad).coerceAtLeast(0)
                    val placeable = measurable.measure(
                        Constraints(inner, inner, constraints.minHeight, constraints.maxHeight),
                    )
                    layout(constraints.maxWidth, placeable.height) { placeable.place(pad, 0) }
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = "搜索",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(Sizes.IconRow),
            )
            Text(
                text = "搜索作品",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = Spacing.md),
            )
        }
    }
}
