package com.nekotoon.app.ui.reader

import androidx.compose.animation.core.animate
import androidx.compose.runtime.mutableFloatStateOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Velocity
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs

/** 拉到底之后，手指位移只有这个比例变成拉伸量，且越接近上限越小 */
internal const val PULL_RESISTANCE = 0.65f

/** 拉伸量过了上限的这个比例，松手才切话 */
internal const val PULL_COMMIT_FRACTION = 0.65f

/** 提示文字在未过阈值时的透明度，同章节卡的说明文字 */
private const val PULL_HINT_ALPHA = 0.6f

/**
 * 拉伸量的阻尼：朝边缘拉时每一步只吃掉 `delta × 阻力 × (1 − 当前/上限)`，
 * 越拉越难；往回推时一比一退回。返回新的拉伸量，夹在 `0..max`。
 *
 * 线性衰减下要拉到切话线需要的手指位移约为 `max / 阻力 × ln(1 / (1 − 切话线))` ≈ 1.6 × max。
 */
internal fun pullAfter(current: Float, delta: Float, max: Float): Float {
    if (max <= 0f) return 0f
    val next = if (delta > 0f) {
        current + delta * PULL_RESISTANCE * (1f - current / max).coerceAtLeast(0f)
    } else {
        current + delta
    }
    return next.coerceIn(0f, max)
}

/** 阅读器的拉动方向：纵向列表上下、翻页模式左右（RTL 时左右对调）。 */
internal enum class PullAxis { VERTICAL, HORIZONTAL, HORIZONTAL_RTL }

/**
 * 合集两端的「拉一下切话」：列表 / pager **到头之后**多出来的拖动换成带阻尼的拉伸，
 * 过阈值松手才切，没过就弹回。
 *
 * 只认手指拖动（`NestedScrollSource.UserInput`），甩出去的惯性一概不算 ——
 * 防的就是「滑太猛冲进下一话」。松手时把剩余速度整个吞掉，pager 不会顺势吸附。
 *
 * 必须挂在滚动容器的**外层**：它靠嵌套滚动拿到容器自己吃不下的那部分位移。
 */
@Composable
internal fun ChapterPullBox(
    axis: PullAxis,
    nav: SeriesNav?,
    onCommit: (next: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val maxPx = with(LocalDensity.current) { Sizes.ChapterPullMax.toPx() }
    // 拖动中同步改（同一帧里连着几次回调要读到最新值），松手后的回弹才走动画
    val pull = remember { PullState() }
    // 正 = 下一话那一侧，负 = 上一话那一侧；同一时刻只有一侧在拉
    val side = remember { mutableSide() }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val commit by rememberUpdatedState(onCommit)
    val prevOk by rememberUpdatedState(nav?.prevAid != null)
    val nextOk by rememberUpdatedState(nav?.nextAid != null)

    // 容器坐标里的位移 → 「朝下一话为正」
    fun toward(offset: Offset): Float = when (axis) {
        PullAxis.VERTICAL -> -offset.y
        PullAxis.HORIZONTAL -> -offset.x
        PullAxis.HORIZONTAL_RTL -> offset.x
    }

    fun fromToward(value: Float): Offset = when (axis) {
        PullAxis.VERTICAL -> Offset(0f, -value)
        PullAxis.HORIZONTAL -> Offset(-value, 0f)
        PullAxis.HORIZONTAL_RTL -> Offset(value, 0f)
    }

    val connection = remember(axis, maxPx) {
        object : NestedScrollConnection {
            // 正在拉的时候往回推：先退拉伸量，退完了才轮到列表滚
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val current = pull.value
                if (current <= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
                val d = toward(available) * side.sign
                if (d >= 0f) return Offset.Zero
                pull.stopSettle()
                val next = pullAfter(current, d, maxPx)
                pull.value = next
                return fromToward((next - current) * side.sign)
            }

            // 列表已经到头还在拖：剩下的位移变成拉伸
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                val d = toward(available)
                if (d == 0f) return Offset.Zero
                val dir = if (d > 0f) 1 else -1
                if (pull.value > 0f && dir != side.sign) return Offset.Zero
                if (dir > 0 && !nextOk || dir < 0 && !prevOk) return Offset.Zero
                side.sign = dir
                pull.stopSettle()
                pull.value = pullAfter(pull.value, abs(d), maxPx)
                return available
            }

            // 松手：过阈值切话，否则弹回。速度整个吞掉
            override suspend fun onPreFling(available: Velocity): Velocity {
                val current = pull.value
                if (current <= 0f) return Velocity.Zero
                if (current >= maxPx * PULL_COMMIT_FRACTION) commit(side.sign > 0)
                // 切话会整页替换，回弹只是兜底（目标不存在时不至于卡在半空）
                pull.settle(scope)
                return available
            }
        }
    }

    // 越过阈值那一下给个震动，读起来是「卡到位了」
    val armed by remember(maxPx) { derivedStateOf { pull.value >= maxPx * PULL_COMMIT_FRACTION } }
    LaunchedEffect(Unit) {
        snapshotFlow { armed }.distinctUntilChanged().drop(1).collect { on ->
            if (on) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    Box(modifier.nestedScroll(connection)) {
        Box(
            Modifier.graphicsLayer {
                val shift = pull.value * side.sign
                when (axis) {
                    PullAxis.VERTICAL -> translationY = -shift
                    PullAxis.HORIZONTAL -> translationX = -shift
                    PullAxis.HORIZONTAL_RTL -> translationX = shift
                }
            },
            content = content,
        )
        val visible by remember { derivedStateOf { pull.value > 0f } }
        if (visible) {
            PullHint(
                axis = axis,
                nav = nav,
                next = side.sign > 0,
                armed = armed,
                progress = { pull.value / maxPx },
            )
        }
    }
}

/** 拉出来那一截里的提示。位置跟着拉动的那一侧走。 */
@Composable
private fun BoxScope.PullHint(
    axis: PullAxis,
    nav: SeriesNav?,
    next: Boolean,
    armed: Boolean,
    progress: () -> Float,
) {
    val text = chapterPullHint(nav = nav, next = next, armed = armed)
    val alignment = when (axis) {
        PullAxis.VERTICAL -> if (next) Alignment.BottomCenter else Alignment.TopCenter
        PullAxis.HORIZONTAL -> if (next) Alignment.CenterEnd else Alignment.CenterStart
        PullAxis.HORIZONTAL_RTL -> if (next) Alignment.CenterStart else Alignment.CenterEnd
    }
    val size = if (axis == PullAxis.VERTICAL) {
        Modifier.fillMaxWidth().height(Sizes.ChapterPullMax)
    } else {
        Modifier.fillMaxHeight().width(Sizes.ChapterPullMax)
    }
    Box(
        modifier = Modifier
            .align(alignment)
            .then(size)
            .graphicsLayer { alpha = (progress() / PULL_COMMIT_FRACTION).coerceIn(0f, 1f) }
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (armed) Color.White else Color.White.copy(alpha = PULL_HINT_ALPHA),
            textAlign = TextAlign.Center,
        )
    }
}

/** 正在拉哪一侧。不进快照：只在手势回调与绘制期读，变化总伴随拉伸量变化。 */
private class PullSide(var sign: Int = 1)

/** 拉伸量。拖动时同步写，松手回弹走弹簧；新的拖动会打断回弹。 */
private class PullState {
    private val state = mutableFloatStateOf(0f)
    private var settleJob: Job? = null

    var value: Float
        get() = state.floatValue
        set(v) { state.floatValue = v }

    fun stopSettle() {
        settleJob?.cancel()
        settleJob = null
    }

    fun settle(scope: CoroutineScope) {
        stopSettle()
        val from = value
        if (from <= 0f) return
        settleJob = scope.launch {
            animate(from, 0f, animationSpec = Motion.Settle) { v, _ -> value = v }
        }
    }
}

private fun mutableSide() = PullSide()
