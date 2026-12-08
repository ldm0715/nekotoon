package com.nekotoon.app.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import kotlin.math.roundToInt

/**
 * 胶囊开关：无描边纯色轨道 + 纯白圆形滑块，按压时滑块横向微拉长。
 * 供设置页与二级页统一使用，替换厚重的 M3 原生 Switch。
 */
@Composable
fun AppSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
) {
    val pressed by interactionSource.collectIsPressedAsState()
    val trackColor by animateColorAsState(
        targetValue = if (checked) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest
        },
        animationSpec = Motion.fade(Motion.Duration.Fast),
        label = "switchTrack",
    )
    val thumbWidth by animateDpAsState(
        targetValue = if (pressed && enabled) Sizes.SwitchThumbPressedWidth else Sizes.SwitchThumb,
        animationSpec = Motion.SnappyDp,
        label = "switchThumbWidth",
    )
    val fraction by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = Motion.switchThumb,
        label = "switchFraction",
    )
    val trackPadding = (Sizes.SwitchHeight - Sizes.SwitchThumb) / 2

    Box(
        modifier = modifier
            .size(width = Sizes.SwitchWidth, height = Sizes.SwitchHeight)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(AppShapes.Button)
            .background(trackColor)
            .semantics {
                role = Role.Switch
                toggleableState = ToggleableState(checked)
            }
            .then(
                if (onCheckedChange != null && enabled) {
                    Modifier.pointerInput(checked, onCheckedChange) {
                        detectTapGestures(onTap = { onCheckedChange(!checked) })
                    }
                } else {
                    Modifier
                },
            )
            .padding(trackPadding),
        contentAlignment = Alignment.CenterStart,
    ) {
        val travel = Sizes.SwitchWidth - trackPadding * 2 - thumbWidth
        Box(
            modifier = Modifier
                .offset { IntOffset((travel.toPx() * fraction).roundToInt(), 0) }
                .size(width = thumbWidth, height = Sizes.SwitchThumb)
                .clip(CircleShape)
                .background(Color.White),
        )
    }
}

/**
 * 粗胶囊轨道滑块：12dp 胶囊轨道 + 可选离散圆点刻度 + 纯白圆滑块。
 * 供设置页滑杆行统一使用。
 */
@Composable
fun AppSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
    activeTrackColor: Color = MaterialTheme.colorScheme.primary,
    inactiveTrackColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
) {
    val currentOnChange by rememberUpdatedState(onValueChange)
    val currentOnFinished by rememberUpdatedState(onValueChangeFinished)
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1e-6f)
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)

    val activeTrack = activeTrackColor
    val inactiveTrack = inactiveTrackColor
    val activeDot = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.72f)
    val inactiveDot = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)

    fun mapXToValue(x: Float, widthPx: Float, thumbRadiusPx: Float): Float {
        val usable = (widthPx - thumbRadiusPx * 2f).coerceAtLeast(1f)
        val rawFraction = ((x - thumbRadiusPx) / usable).coerceIn(0f, 1f)
        val snapped = if (steps > 0) {
            val segments = steps + 1
            (rawFraction * segments).roundToInt().toFloat() / segments
        } else {
            rawFraction
        }
        return valueRange.start + snapped * span
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(Sizes.TouchTarget)
            .alpha(if (enabled) 1f else 0.45f)
            .then(
                if (enabled) {
                    Modifier
                        .pointerInput(valueRange, steps) {
                            val thumbRadius = Sizes.SliderThumb.toPx() / 2f
                            detectTapGestures { offset ->
                                currentOnChange(mapXToValue(offset.x, size.width.toFloat(), thumbRadius))
                                currentOnFinished?.invoke()
                            }
                        }
                        .pointerInput(valueRange, steps) {
                            val thumbRadius = Sizes.SliderThumb.toPx() / 2f
                            detectHorizontalDragGestures(
                                onDragEnd = { currentOnFinished?.invoke() },
                                onDragCancel = { currentOnFinished?.invoke() },
                                onHorizontalDrag = { change, _ ->
                                    change.consume()
                                    currentOnChange(
                                        mapXToValue(change.position.x, size.width.toFloat(), thumbRadius),
                                    )
                                },
                            )
                        }
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(Sizes.SliderThumb),
        ) {
            val trackH = Sizes.SliderTrackHeight.toPx()
            val trackY = (size.height - trackH) / 2f
            val corner = CornerRadius(trackH / 2f, trackH / 2f)
            val thumbR = Sizes.SliderThumb.toPx() / 2f
            val usable = (size.width - thumbR * 2f).coerceAtLeast(0f)
            val thumbCx = thumbR + usable * fraction
            val centerY = size.height / 2f

            // 未填充整条轨道
            drawRoundRect(
                color = inactiveTrack,
                topLeft = Offset(0f, trackY),
                size = Size(size.width, trackH),
                cornerRadius = corner,
            )

            // 已填充段（包住滑块左半至中心）
            val fillRight = (thumbCx + trackH / 2f).coerceAtMost(size.width)
            drawRoundRect(
                color = activeTrack,
                topLeft = Offset(0f, trackY),
                size = Size(fillRight.coerceAtLeast(trackH), trackH),
                cornerRadius = corner,
            )

            // 刻度圆点：仅在离散滑块（steps > 0）时绘制，且一颗点严格对应一个真实档位
            if (steps in 1..40) {
                val segments = steps + 1
                val dotR = Sizes.SliderTickDot.toPx() / 2f
                for (i in 0..segments) {
                    val f = i.toFloat() / segments
                    val cx = thumbR + usable * f
                    if (kotlin.math.abs(cx - thumbCx) > thumbR * 0.85f) {
                        drawCircle(
                            color = if (f <= fraction) activeDot else inactiveDot,
                            radius = dotR,
                            center = Offset(cx, centerY),
                        )
                    }
                }
            }

            // 滑块：主色外环 + 纯白实心，在浅色轨道上也清晰可见
            drawCircle(
                color = activeTrack,
                radius = thumbR,
                center = Offset(thumbCx, centerY),
            )
            drawCircle(
                color = Color.White,
                radius = (thumbR - Spacing.xs.toPx() * 0.55f).coerceAtLeast(1f),
                center = Offset(thumbCx, centerY),
            )
        }
    }
}

/**
 * 极简单选圆环：选中态为粗主色环 + 白心，未选中为细轮廓环。
 * 与 [AppSwitch] / [AppSlider] 组成简洁档表单三件套。
 */
@Composable
fun AppRadio(
    selected: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val activeColor = MaterialTheme.colorScheme.primary
    val inactiveColor = MaterialTheme.colorScheme.outline
    val ringWidth by animateDpAsState(
        targetValue = if (selected) 6.dp else 1.5.dp,
        animationSpec = Motion.SnappyDp,
        label = "radioRing",
    )
    val ringColor by animateColorAsState(
        targetValue = if (selected) activeColor else inactiveColor,
        animationSpec = Motion.fade(Motion.Duration.Fast),
        label = "radioColor",
    )
    Canvas(
        modifier = modifier
            .size(Sizes.IconBar)
            .alpha(if (enabled) 1f else 0.38f),
    ) {
        val stroke = ringWidth.toPx()
        val radius = (size.minDimension - stroke) / 2f
        drawCircle(
            color = ringColor,
            radius = radius.coerceAtLeast(1f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke),
        )
    }
}
