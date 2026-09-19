package com.wnacgreader.app.ui.common

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput

/**
 * 把这一层的横向手势**圈住**，不外泄给外层那个 `HorizontalPager`。
 *
 * ## 为什么需要
 *
 * 页面内的 tab 现在是可滑的（见 [TabPager]），于是每一个横向可滚的子块都会和外层
 * 抢手势。默认行为是**嵌套滚动**：子级滚到头之后，用剩的位移继续往上传，外层
 * pager 就跟着动了 —— 表现是「分组胶囊滚到最后一条，页面自己翻到了下一个 tab」。
 *
 * 书架收藏页的分组条要的不是这个：**手指落在它上面，就只滚分组**。
 *
 * ## 两条路都要堵，只堵一条会漏
 *
 * 横向位移有两个来源，走的是两套互不相干的机制：
 *
 * 1. **嵌套滚动** —— 子级 `scrollable` 用剩的位移。挡它靠 [nestedScroll] 的
 *    `onPostScroll`。它负责「胶囊已经滚到头了还在继续划」以及松手后的惯性
 *    （惯性不走指针事件，只有这里能拦）。
 * 2. **指针事件** —— 手指落在这一层里**没有滚动子节点**的地方：左右内边距、
 *    行尾那几个 `IconButton`。这里压根不会触发嵌套滚动派发，只有指针层能挡。
 *
 * ## 为什么这里的 `pointerInput` 不会把子级自己的滚动也堵死
 *
 * `Main` 通道的事件派发是**从最里层往根走**的（同 [`blockTouches`] 的 KDoc），
 * 所以子级那个 `scrollable` 先拿到事件、也先消费。我们在根上再 `consume()` 一次
 * 对已经被消费过的 change 是无害的（幂等），而外层 pager 看到的就是「已消费」。
 *
 * 反过来，子级**没**消费的那些 change（它已经滚到头、或者这块区域就没有可滚的子级），
 * 就轮到我们吃掉了 —— 这正是想要的行为。
 *
 * 点击不受影响：`detectHorizontalDragGestures` 要过了 touch slop 才开始消费，
 * 单纯的按下-抬起（点按钮、点胶囊）不会被它吃掉。
 *
 * ⚠️ **上面「子级先消费、我们再消费是幂等的」这条推理，只在
 * 「我们过了 slop 之后才消费」时成立。** 别再往这里加「更保险」的消费 ——
 * 一旦改成每帧无条件 `consume()`，就会变成 `blockTouches()` 曾经那个坑：
 * 子级在 slop 阶段**并不消费**，它撞的是 `PointerEventPass.Final` 的消费确认，
 * 结果是**子级的滚动永久起不来**（现象：快速甩能滑、慢慢拖完全拖不动）。
 * 完整推导见 `docs/changes/block-touches-vs-scroll-gesture.md`。
 *
 * ## 用在哪
 *
 * 只有书架的收藏分组条这一个调用点。以后任何「横向可滚的子块 + 外层是可滑 pager」
 * 的组合都该挂上它，否则滚到头就会误翻页。
 */
fun Modifier.isolateHorizontalScroll(): Modifier = this
    .nestedScroll(SwallowHorizontalNestedScroll)
    .pointerInput(Unit) {
        detectHorizontalDragGestures { change, _ -> change.consume() }
    }

/**
 * 吃掉所有横向的**剩余**位移，纵向原样放过（这一层上下还有别的东西要用）。
 *
 * `onPostScroll` 而不是 `onPreScroll`：必须让子级先滚，否则子级自己就动不了了。
 * 嵌套滚动的后置派发是**从最里层往外**走的，所以这一层比外层 pager 先拿到 `available`，
 * 吃掉之后 pager 拿到的是 0。
 */
private object SwallowHorizontalNestedScroll : NestedScrollConnection {
    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource,
    ): Offset = Offset(available.x, 0f)
}
