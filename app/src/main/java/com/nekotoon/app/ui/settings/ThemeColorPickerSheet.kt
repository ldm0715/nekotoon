package com.nekotoon.app.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.nekotoon.app.ui.common.AppSlider
import com.nekotoon.app.ui.common.AppTextButton
import com.nekotoon.app.ui.common.PrimaryButton
import com.nekotoon.app.ui.theme.LocalUiStyle
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.isClean
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 自定义种子色的取色器。色轮与取色算法取自 AVBox `ThemeColorPickerSheet`，
 * 底层弹层换成本项目统一使用的 M3 [ModalBottomSheet]（AVBox 那套自绘滑动 sheet 未移植）。
 *
 * 色轮用 HSV：**角度 = 色相、半径 = 饱和度**，明度另用滑杆。只取 H/S 两维放在圆盘上，
 * 是因为种子色真正决定的是色相与鲜艳度，明度会被 M3 的算法重算。
 *
 * ⚠️ 取色期间**不即时应用**：整页换肤代价高，拖动色轮会一路重算配色。改为确认后一次性提交。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeColorPickerSheet(
    initialColor: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val initialHsv = remember(initialColor) {
        FloatArray(3).also { android.graphics.Color.colorToHSV(initialColor, it) }
    }
    var hsv by remember { mutableStateOf(initialHsv.copyOf()) }
    val currentColor = remember(hsv) { android.graphics.Color.HSVToColor(hsv) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        // 与 SettingsOptionSheet 同一套：面板取页面底，卡片/色块才用更亮的表面
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.xl)
                .padding(bottom = Spacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "自定义颜色",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = Spacing.md),
            )

            HueSatWheel(hsv = hsv, onHsvChanged = { hsv = it })
            Spacer(Modifier.height(Spacing.md))

            Text(
                text = "亮度 ${(hsv[2] * 100f).toInt()}%",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (LocalUiStyle.current.isClean) {
                AppSlider(
                    value = hsv[2],
                    onValueChange = { v -> hsv = floatArrayOf(hsv[0], hsv[1], v) },
                    valueRange = 0f..1f,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Slider(
                    value = hsv[2],
                    onValueChange = { v -> hsv = floatArrayOf(hsv[0], hsv[1], v) },
                    valueRange = 0f..1f,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(Spacing.md))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ColorPreview(label = "原色", color = initialColor)
                ColorPreview(label = "新色", color = currentColor)
            }
            Spacer(Modifier.height(Spacing.lg))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                AppTextButton(onClick = onDismiss) { Text("取消") }
                Spacer(Modifier.size(Spacing.sm))
                PrimaryButton(
                    onClick = {
                        onConfirm(currentColor)
                        onDismiss()
                    },
                ) { Text("确定") }
            }
        }
    }
}

@Composable
private fun ColorPreview(label: String, color: Int) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Spacing.xs))
        Box(
            modifier = Modifier
                .size(SWATCH_SIZE)
                .background(Color(color), MaterialTheme.shapes.small),
        )
    }
}

/** 预览色块的边长。比设置行的图标底略小，两块并排时不会挤满一行。 */
private val SWATCH_SIZE = 40.dp

/** 色轮直径。取自 AVBox —— 小于此值时圆心附近的低饱和区按不准。 */
private val WHEEL_SIZE = 240.dp

/**
 * 色相/饱和度圆盘。
 *
 * 画法：先铺一圈 `sweepGradient`（色相），再叠一层由白到透明的 `radialGradient`
 * （越靠圆心饱和度越低）。指示圈用黑白双描边，保证在任何底色上都看得见。
 */
@Composable
private fun HueSatWheel(
    hsv: FloatArray,
    onHsvChanged: (FloatArray) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val radiusPx = with(density) { WHEEL_SIZE.toPx() } / 2f

    val indicator = remember(hsv) {
        val angle = Math.toRadians(hsv[0].toDouble())
        val r = hsv[1] * radiusPx
        Offset(
            (radiusPx + r * cos(angle)).toFloat(),
            (radiusPx + r * sin(angle)).toFloat(),
        )
    }

    Canvas(
        modifier = modifier
            .size(WHEEL_SIZE)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    updateHsv(down.position, radiusPx, hsv, onHsvChanged)
                    drag(down.id) { change ->
                        updateHsv(change.position, radiusPx, hsv, onHsvChanged)
                        change.consume()
                    }
                }
            },
    ) {
        val center = Offset(radiusPx, radiusPx)
        drawCircle(
            brush = Brush.sweepGradient(
                colors = listOf(
                    Color.Red,
                    Color.Yellow,
                    Color.Green,
                    Color.Cyan,
                    Color.Blue,
                    Color.Magenta,
                    Color.Red,
                ),
                center = center,
            ),
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White, Color.White.copy(alpha = 0f)),
                center = center,
                radius = radiusPx,
            ),
        )
        drawCircle(color = Color.White, radius = 10f, center = indicator, style = Stroke(width = 3f))
        drawCircle(color = Color.Black, radius = 10f, center = indicator, style = Stroke(width = 1f))
    }
}

/**
 * 触点 → HSV。半径截断在圆盘内，圆盘外的拖动按边缘处理（不丢手势）。
 *
 * ⚠️ 明度为 0 时取 1：全黑的种子色派生不出配色，用户会看到一个灰到底的界面。
 */
private fun updateHsv(
    offset: Offset,
    radiusPx: Float,
    currentHsv: FloatArray,
    onHsvChanged: (FloatArray) -> Unit,
) {
    val cx = offset.x - radiusPx
    val cy = offset.y - radiusPx
    val r = sqrt(cx * cx + cy * cy).coerceAtMost(radiusPx)
    val saturation = (r / radiusPx).coerceIn(0f, 1f)
    var hue = Math.toDegrees(atan2(cy.toDouble(), cx.toDouble())).toFloat()
    if (hue < 0f) hue += 360f
    val value = if (currentHsv[2] <= 0f) 1f else currentHsv[2]
    onHsvChanged(floatArrayOf(hue, saturation, value))
}
