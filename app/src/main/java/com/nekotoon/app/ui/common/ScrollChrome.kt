package com.nekotoon.app.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import kotlin.math.abs

/** 底栏「随滚动收起」的一次采样结果。 */
internal data class ChromeScrollStep(
    /** 新的累计位移（带符号）。 */
    val accumulated: Float,
    /** `null` = 不动；`true` = 收起来；`false` = 显示出来。 */
    val hidden: Boolean?,
)

/**
 * 累计**同一方向**的位移，过 [threshold] 就切换。
 *
 * [delta] 是这一次**真正滚掉**的纵向位移（`onPostScroll` 的 `consumed.y`）——
 * 负值 = 往下读（内容往上走），正值 = 往回看。
 *
 * ⚠️ 方向一反就**清零重来**，不是反着减：来回小幅晃两下不该凑够阈值。
 * ⚠️ 切换之后累计也清零，否则下一次同方向滚动会立刻又切一次。
 */
internal fun stepChromeScroll(
    accumulated: Float,
    delta: Float,
    threshold: Float,
): ChromeScrollStep {
    if (delta == 0f) return ChromeScrollStep(accumulated, null)
    // 反方向：丢掉旧的累计，从这一次重新开始
    val flipped = accumulated != 0f && (accumulated > 0f) != (delta > 0f)
    val next = if (flipped) delta else accumulated + delta
    return if (abs(next) >= threshold) {
        ChromeScrollStep(accumulated = 0f, hidden = next < 0f)
    } else {
        ChromeScrollStep(accumulated = next, hidden = null)
    }
}

/**
 * 底栏「随滚动收起」的连接。挂在 tab 层那个 pager 上 —— 四个 tab 页的纵向滚动容器
 * 都是它的后代，挂一次收全，不必挨个页面接。
 *
 * ⚠️ **只观察、不消费**（返回 `Offset.Zero`）：它不该对滚动本身有任何影响。
 *
 * ⚠️ 判据取 `consumed.y` 而**不是** `available.y`。后者是「手指想滚多少」，前者是
 * 「内容真的滚掉了多少」—— 列表到底时手指还在动、内容已经不动，用后者会在底部误触发。
 *
 * ⚠️ 开关关着时**整条连接都不挂**（调用点条件性地加修饰符，`ui-design.md` §五第 2 条），
 * 不要留一个永远挂着、什么都不做的节点在命中路径上。
 */
@Composable
internal fun rememberChromeScrollConnection(
    hidden: MutableState<Boolean>,
    thresholdPx: Float,
): NestedScrollConnection {
    // 累计量不进组合 —— 它每帧都在变，放进状态就等于每滚一帧都重组
    val accumulated = remember { floatArrayOf(0f) }
    return remember(hidden, thresholdPx) {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                val step = stepChromeScroll(accumulated[0], consumed.y, thresholdPx)
                accumulated[0] = step.accumulated
                step.hidden?.let { hidden.value = it }
                return Offset.Zero
            }
        }
    }
}
