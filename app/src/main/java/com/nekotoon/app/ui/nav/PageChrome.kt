package com.nekotoon.app.ui.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import com.nekotoon.app.ui.common.LocalContentStartInset
import com.nekotoon.app.ui.common.contentFrame

/**
 * 二级页的外壳：**不透明底 + 系统栏内边距**。
 *
 * ## 为什么必须铺底
 *
 * 二级页不再坐在 `Scaffold` 的内容区里（tab 层才是），于是**页面底色没人给了**。
 * 不铺的话详情页会直接透出下面的列表 —— 而这是最难自查的一类问题，
 * 因为内容一多就看不出来，只有加载中的空档才露馅。
 *
 * ## 背景必须在 insets 之前
 *
 * `background` 写在 `windowInsetsPadding` **前面**，背景才会出血到状态栏底下。
 * 反过来写会在状态栏那一块留出一条页面底色以外的缝。
 *
 * ## 阅读器不挂这个
 *
 * 它自己铺纯黑（`ReaderScreen` 的 `Box(…background(Color.Black))`），
 * 并自己用 `statusBarsPadding()` / `navigationBarsPadding()` 处理系统栏。
 * 挂了反而会在黑底外面套一层主题色。
 */
@Composable
fun Modifier.pageChrome(edgeToEdge: Boolean = false): Modifier = this
    // 整页限宽居中：`contentFrame` 让节点**报满宽**（父容器照旧按满宽摆它），
    // 而内容被收到 [Sizes.ContentMaxWidth] 以内并**居中**；下面几条都在它**之内**，
    // 所以「底」也只铺到内容区 —— 两侧露出下面的 tab 层。
    //
    // ⚠️ **别改成 `wrapContentWidth`。** 那个只在传入的 min 约束大于内容宽时才居中，
    //    而 `NavHost` 给页面的是 `[0, max]`（min = 0）—— 于是页面**贴左**、右边空一片，
    //    看着像「只用了半屏」。踩过一次。
    // ⚠️ 左侧让位在这一层给，**不是**在 `NavHost` 上加 `padding` —— 那样连阅读器也会被
    //    推开一截（它不挂本修饰符，本该整屏铺黑；踩过一次，阅读器左边露出一条页面底色）。
    .contentFrame(startInset = LocalContentStartInset.current)
    .fillMaxWidth()
    .fillMaxHeight()
    // 底色铺满**内容区**（含系统栏那一条的高度）。写在 insets **之前** ——
    // 写在后面的话它只铺 insets 以内，状态栏那一条会露出下面的页面。
    .background(MaterialTheme.colorScheme.background)
    .then(if (edgeToEdge) Modifier else Modifier.windowInsetsPadding(WindowInsets.systemBars))

/**
 * 把这一层变成**触摸屏障**：挡住落在这一层「缝隙」里的按下，别让它点到下面 tab 层。
 *
 * ## 为什么需要
 *
 * 二级页的顶栏（`AppTopBar`）是个普通 `Row`，**本身不是 pointer input 节点** ——
 * 只有它里面那几个图标按钮是。于是点顶栏的空白处时，命中测试在这一层的子树里
 * 找不到任何节点，会继续往后找，**落到下面 pager 的列表上** ——
 * 在那个位置恰好压着的卡片会被点开。详情页的滚动区、搜索页的列表也有同类缝隙。
 *
 * ## ⚠️ 只消费 DOWN，**绝对不能**消费 MOVE ★
 *
 * 这里踩过一个大坑，2026-09-20 才定位清楚。
 *
 * 原实现是「按下的那一刻起，每一帧 `consume()` 掉所有 change」。它确实挡住了穿透，
 * 但**同时废掉了二级页自己所有列表的滚动手势** —— 症状是
 * 「**快速甩能滑，按住停一下再慢慢拖就完全拖不动**，等一会再甩又能滑」。
 *
 * 机制（Compose foundation 1.11.4 源码，`Draggable.kt`）：
 *
 * 1. `scrollable` / `verticalScroll` / `LazyColumn` / `HorizontalPager` 走的
 *    `ScrollableNode` 和 M3 `Slider` 的 `DraggableNode` 是**同一个 `DragGestureNode` 状态机**；
 * 2. DOWN 之后第一帧位移**没过 touch slop** 时，它不立即判定，而是置
 *    `AwaitTouchSlop.verifyConsumptionInFinalPass = true`，把决定推迟到 Final 通道
 *    （`Draggable.kt:871/879/888`）；
 * 3. Main 通道是 **leaf→root**（子节点先跑），所以它这一步算 slop 时看到的是「未被消费」——
 *    **然后**同一帧 Main 末尾，这一层的屏障把 change 消费掉了；
 * 4. Final 通道（root→leaf）它再看到 `isConsumed == true` → 转入 `AwaitGesturePickup`
 *    （`Draggable.kt:913-918`）；
 * 5. 而 `AwaitGesturePickup` 要求「**某一帧所有 change 都未被消费**」才肯复位
 *    （`Draggable.kt:948`）—— 在「每帧都消费」的屏障面前永远不成立。
 *    KDoc 原话：*once a gesture is lost the draggable will pass on to this state
 *    until all fingers are up* → **整个手势内不可能恢复**。
 *
 * 消费标记在**同一帧的三个 pass 之间是保留的**（`HitPathTracker` 三趟用的是同一个
 * `PointerEvent`，`consumedDelegate` 由所有节点的 change 副本共享），所以
 * 「换一条通道消费」也救不了 —— **只要消费 MOVE，这条路就必死**。
 *
 * **只消费 DOWN 就没有这个问题**：`DragGestureNode` 认 DOWN 用的是
 * `isChangedToDown(requireUnconsumed = false)`（`Draggable.kt:752`），
 * **不看消费标记**，所以它照常进入 slop 判定；MOVE 全程未被消费 →
 * slop 一旦跨过就在 Main 通道正常起手。
 *
 * 而挡住穿透**只需要 DOWN**：下面那些卡片的点击走 `detectTapGestures` →
 * `awaitFirstDown()`（`requireUnconsumed` 默认 **true**，`TapGestureDetector.kt:131/311`），
 * DOWN 既然已被这一层消费，它们根本拿不到手势。
 *
 * ⚠️ **已知取舍：不再消费 MOVE，意味着在二级页顶栏上竖着拖，理论上能把下面
 * tab 层的列表拖滚动**（回来才看得见）。横向那半边早就不成立（tab 层现在是
 * `userScrollEnabled = false`），纵向这半边是这一改动**新引入**的，
 * 验收时要专门盯一下。若确实碍事，正解不是把 MOVE 加回来（那会退回原病），
 * 而是把屏障**收窄到真正有缝隙的那几个 chrome 区**（`AppTopBar` 之类），
 * 而不是整个 NavHost。
 *
 * ## ⚠️ 必须是「条件性地加修饰符」，不能是「条件性地生效」
 *
 * ```kotlin
 * // ✗ 错的：挂在 tab 层时这个节点**依然在命中路径上**，pager 会彻底划不动
 * fun Modifier.blockTouches(enabled: Boolean) =
 *     pointerInput(enabled) { if (!enabled) return@pointerInput; awaitEachGesture { … } }
 * ```
 *
 * 一个「永远挂起、什么也不做」的 pointer input 节点**依旧是命中测试的候选**。
 * 这是 Compose 命中测试里很反直觉的一点，只能靠调用方决定加不加这个修饰符来绕开
 * （见 `AppNavHost` 里 `Modifier.then(if (atTabLevel) Modifier else Modifier.blockTouches())`）。
 *
 * ## 不会挡住页面自己的控件
 *
 * 主通道的事件派发是**从最里层往根走**的，子节点先拿到事件然后才轮到这一层。
 * 这里在根上 `consume()` 掉 DOWN 挡住的是**后面的兄弟节点**（下面那层 pager），
 * 详情页自己的按钮、滚动、下拉刷新都先于这一层拿到未消费的 DOWN。
 */
fun Modifier.blockTouches(): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        // **只消费 DOWN** —— 见上面 ⚠️。`awaitEachGesture` 自带
        // `awaitAllPointersUp()`，所以这里返回是安全的，不必自己跟着 MOVE 循环。
        awaitFirstDown(requireUnconsumed = false).consume()
    }
}
