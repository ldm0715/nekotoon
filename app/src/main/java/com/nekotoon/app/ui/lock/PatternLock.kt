package com.nekotoon.app.ui.lock

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntSize
import com.nekotoon.app.data.prefs.extendPattern
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.cardContainer
import com.nekotoon.app.ui.theme.glassActive
import com.nekotoon.app.ui.theme.glassSolidBorder
import kotlin.math.min

/** 每边的点数。九宫格就是它自己乘自己。 */
private const val DOTS_PER_SIDE = 3

/**
 * 九宫格手势锁：3×3 圆盘，按住拖过去连成一条线。
 *
 * 盘与数字键盘的键同一个形态（[LockDisc]，玻璃开着时也是玻璃壳），只是**小两档**：
 * 九点铺在 300dp 的盘上，同尺寸会让它们连成一张网，连线反而看不见。
 *
 * ## 连线在 `Canvas`，圆盘在组合层
 *
 * 玻璃是修饰符（`Modifier.appGlass`），画不进 `Canvas` —— 所以只有**线**留在 Canvas 里
 * （它是第一个孩子，永远压在盘下面，盘因而永远是完整的圆），九个盘走 [LockDisc]。
 * 两层都按 `fillMaxSize()` 铺满同一个 `Box`，格心自然对齐（见 [dotCenters]）。
 *
 * ## 跟手，所以不用 `detectDragGestures`
 *
 * `detectDragGestures` 也要先过 touch slop 才回调，而手势锁**按下就要亮起那个点** ——
 * 用户期待的是「手指一碰它就选中」。所以这里自己写 `awaitEachGesture` 循环，
 * 每次指针移动都做一次命中判定。手势挂在整个 `Box` 上，九个盘自己不挂。
 *
 * ## ⚠️ 路径存在**本地**，不从参数读
 *
 * `pointerInput` 的 lambda 只在 key 变化时重建，闭包捕获到的参数是**按下那一刻**
 * 的值 —— 拖动过程中一路用捕获的 `path` 会让每次都算出同一段路径。所以手势循环里
 * 累积自己的 `local`，只把结果推给外面。
 *
 * @param path 已经连过的点，由调用方持有（拖动中不断更新）。失败重来时由调用方清空。
 * @param onFinish 抬手。调用方在这一刻做校验。
 */
@Composable
fun PatternLock(
    path: List<Int>,
    onPathChange: (List<Int>) -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    // 手势 lambda 的生命周期长于一次重组，回调本身可能换实例 —— 用 rememberUpdatedState
    // 保证循环里调到的永远是**当前**那个。
    val currentOnPathChange by rememberUpdatedState(onPathChange)
    val currentOnFinish by rememberUpdatedState(onFinish)

    // 手指当前位置，只为了画「从最后一个点拖出来的那条线」。抬手后置空。
    var cursor by remember { mutableStateOf<Offset?>(null) }

    val activeColor = MaterialTheme.colorScheme.primary

    // 命中判定的宽容度：取**最近**的点，且在 0.45 个格子的距离内。
    // 太紧会点不准，太松会让相邻两点之间的死区消失、滑过去就误连。
    val hitRatio = 0.45f

    Box(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = Sizes.LockContentWidth)
            .aspectRatio(1f)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val centers = dotCenters(size)
                    val threshold = min(size.width, size.height) / 3f * hitRatio
                    var local: List<Int> = emptyList()

                    val down = awaitFirstDown()
                    cursor = down.position
                    nearestDot(down.position, centers, threshold)?.let {
                        local = listOf(it)
                        currentOnPathChange(local)
                    }

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        cursor = change.position
                        if (!change.pressed) {
                            change.consume()
                            break
                        }
                        nearestDot(change.position, centers, threshold)?.let { dot ->
                            if (dot !in local) {
                                // extendPattern 负责补上被跨过的中间点
                                local = extendPattern(local, dot)
                                currentOnPathChange(local)
                            }
                        }
                        change.consume()
                    }

                    cursor = null
                    currentOnFinish()
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val centers = dotCenters(IntSize(size.width.toInt(), size.height.toInt()))
            val lineWidth = Sizes.PatternLine.toPx()

            path.zipWithNext { a, b ->
                drawLine(
                    color = activeColor,
                    start = centers[a],
                    end = centers[b],
                    strokeWidth = lineWidth,
                    cap = StrokeCap.Round,
                )
            }
            // 从最后一个点拖到手指的实况线
            path.lastOrNull()?.let { last ->
                cursor?.let { pos ->
                    drawLine(
                        color = activeColor,
                        start = centers[last],
                        end = pos,
                        strokeWidth = lineWidth,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }

        Column(Modifier.fillMaxSize()) {
            repeat(DOTS_PER_SIDE) { row ->
                Row(Modifier.weight(1f)) {
                    repeat(DOTS_PER_SIDE) { col ->
                        Box(
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            contentAlignment = Alignment.Center,
                        ) {
                            PatternDotView(on = (row * DOTS_PER_SIDE + col) in path)
                        }
                    }
                }
            }
        }
    }
}

/**
 * 一格。**只有显示，没有手势**（手势挂在外层整块上）。
 *
 * 连上的那一格：**没开玻璃时填主色实心**（改造前的样子），**开着玻璃时只画一圈主色细边** ——
 * 玻璃体一填色就成了不透明块，不是玻璃了，而「把色填淡」在浅色主题下做不到
 * （半浓度的主色压到 45% 后与页面同色）。同 `FilterChipButton` 的选中断。
 */
@Composable
private fun PatternDotView(on: Boolean) {
    val glassOn = glassActive()
    LockDisc(
        size = Sizes.PatternDot,
        bodyColor = if (on && !glassOn) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.cardContainer
        },
        border = when {
            on && glassOn -> BorderStroke(Sizes.Stroke, MaterialTheme.colorScheme.primary)
            on -> null
            else -> glassSolidBorder(
                BorderStroke(Sizes.Stroke, MaterialTheme.colorScheme.outlineVariant),
            )
        },
    )
}

/** 九个点的中心。格子的中心，不是格子的左上角。 */
private fun dotCenters(size: IntSize): List<Offset> {
    val cellW = size.width / 3f
    val cellH = size.height / 3f
    return (0 until 9).map { index ->
        Offset(
            x = (index % 3 + 0.5f) * cellW,
            y = (index / 3 + 0.5f) * cellH,
        )
    }
}

/**
 * 离 [position] 最近且在 [threshold] 以内的点；都在范围外就返回 `null`
 * （手指划到两点之间时不该硬连一个上去）。
 */
private fun nearestDot(position: Offset, centers: List<Offset>, threshold: Float): Int? {
    var best = -1
    var bestDistance = Float.MAX_VALUE
    centers.forEachIndexed { index, center ->
        val distance = (center - position).getDistance()
        if (distance < bestDistance) {
            bestDistance = distance
            best = index
        }
    }
    return if (best >= 0 && bestDistance <= threshold) best else null
}
