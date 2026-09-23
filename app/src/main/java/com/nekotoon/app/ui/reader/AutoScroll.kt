package com.nekotoon.app.ui.reader

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import com.nekotoon.app.data.prefs.AutoSpeed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 自动模式。两种模式共用一个速度口径：**秒 / 屏**（[AutoSpeed]）。
 *
 * 纵向是匀速滚动，单页 / 双页是定时翻一屏 —— 后者「一屏」就是一页（双页模式是一跨页），
 * 于是用户不必记两套刻度。
 */

/**
 * 纵向：按**时间**推进的匀速滚动。
 *
 * 用 `withFrameNanos` 的相邻帧差算位移、而不是「每帧滚固定像素」——
 * 后者在掉帧或高刷屏上速度会跟着帧率变（120Hz 上是 60Hz 的两倍）。
 *
 * [onStop] 走 `rememberUpdatedState`：调用方传的多半是 inline lambda，每次重组都是新实例，
 * 直接拿它当 `LaunchedEffect` 的 key 会让这个循环每次重组都重启（表现为一顿一顿）。
 */
@Composable
internal fun AutoScrollEffect(
    listState: LazyListState,
    enabled: Boolean,
    speed: AutoSpeed,
    onStop: () -> Unit,
) {
    val stop = rememberUpdatedState(onStop)
    LaunchedEffect(listState, enabled, speed) {
        if (!enabled) return@LaunchedEffect
        stopWhenDragged(listState.interactionSource, stop)

        var previous = 0L
        while (isActive) {
            val now = withFrameNanos { it }
            if (previous != 0L) {
                val viewport = listState.layoutInfo.viewportSize.height
                if (viewport > 0) {
                    val step = viewport * ((now - previous) / 1_000_000_000f) / speed.secondsPerScreen
                    // 返回 0 = 已经到底，没得滚了。让它自己停，别留一个「开着但不动」的开关。
                    if (listState.scrollBy(step) <= 0f) {
                        stop.value()
                        break
                    }
                }
            }
            previous = now
        }
    }
}

/**
 * 单页 / 双页：每 [AutoSpeed.secondsPerScreen] 秒翻一屏。
 *
 * 翻一屏走 `animateScrollToPage`（也就是 `PagerState.step` 那条路）——
 * 项目「跳页一律瞬移」那条规则针对的是跨几十页的 seek（动画会扫过路径上每一页、各发一次请求），
 * 这里只翻一屏，手感与点击翻页一致。
 *
 * ## ⚠️ 方向不要自己算
 *
 * **不要按 `ReaderDirection` 去翻 `+1` 的符号。** `HorizontalPager` 的 `reverseLayout`
 * 已经把页序和屏幕左右对齐了（从右往左时，下一页画在**左边**），所以
 * `currentPage + 1` 恒等于「下一页」—— 与同文件里「RTL 时左侧点击区 = 下一页」
 * 那条映射是同一个约定。手动翻一次符号，RTL 下就反了。
 *
 * ## 首屏为什么先等 [FIRST_TURN_DELAY_MS]
 *
 * 第一屏要是等满 [AutoSpeed.secondsPerScreen]（8~20 秒）才动，用户按下开关之后十几秒里
 * **毫无反馈**，只会以为这个开关是坏的。这里用一段短等待换反馈 ——
 * 改成「立刻翻」则会把他正在读的那一页直接跳过去。
 *
 * @param lastIndex 最后一个**真实**屏的下标。尾页（「到头了」那一屏）不在自动前进的范围里 ——
 *   自动模式停在最后一页画面上，不把用户推去一块黑板。
 */
@Composable
internal fun AutoPageEffect(
    pagerState: PagerState,
    lastIndex: Int,
    enabled: Boolean,
    speed: AutoSpeed,
    onStop: () -> Unit,
) {
    val stop = rememberUpdatedState(onStop)
    LaunchedEffect(pagerState, lastIndex, enabled, speed) {
        if (!enabled) return@LaunchedEffect
        stopWhenDragged(pagerState.interactionSource, stop)

        var wait = FIRST_TURN_DELAY_MS
        while (isActive) {
            delay(wait)
            wait = speed.secondsPerScreen * 1000L
            if (pagerState.currentPage >= lastIndex) {
                stop.value()
                break
            }
            pagerState.animateScrollToPage(pagerState.currentPage + 1)
        }
    }
}

/** 打开自动模式后，第一屏只等这么久就翻。见 [AutoPageEffect]。 */
private const val FIRST_TURN_DELAY_MS = 1_500L

/**
 * 用户**手动**拖动就停。
 *
 * ⚠️ 判据是 `DragInteraction` 而不是 `isScrollInProgress` —— 后者对程序化滚动同样为真，
 * 用它会把我们自己每帧的 `scrollBy` 读成「用户介入」，开关一打开就自己关掉。
 *
 * 这条判据成立的前提（已对着源码核过）：列表 / pager 的滚动节点 `ScrollableNode` 就是
 * `DragGestureNode` 的子类，`DragInteraction.Start` 由**拖动**发出，
 * 而 `scrollBy` / `animateScrollToPage` 走的是 `ScrollableState.scroll`，不经过拖动节点。
 * 两个 state 的 `interactionSource` 也都真的接进了各自的 `scrollable`
 * （`LazyLayoutPager.kt` / `LazyList.kt`）。
 *
 * 这里只负责上报，不停循环本身：`stop` → `autoScroll = false` → `enabled` 变 false，
 * `LaunchedEffect` 会连同这个子协程一起重启。
 */
private fun CoroutineScope.stopWhenDragged(source: InteractionSource, stop: State<() -> Unit>) {
    launch {
        source.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) stop.value()
        }
    }
}
