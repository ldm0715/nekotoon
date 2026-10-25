package com.nekotoon.app.ui.theme

import android.os.Build
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min

/**
 * 连续曲率圆角（squircle）。
 *
 * 圆弧圆角在半径较大时会「塌」下去，四条边与角的过渡能看出一个明确的转折；
 * 连续曲率把角摊得更平，读起来是一整块被磨圆的形状。**半径含义不变** ——
 * 与 `RoundedCornerShape(radius)` 摆在一起时宽度一致，只有曲率不同。
 *
 * 取自 miuix-squircle（Apache-2.0），经 NeriPlayer 的 `ContinuousRoundedCornerShape`
 * 转写。几何参数（[CONTINUOUS_CORNER_EXTENSION] / [CONTINUOUS_CORNER_CONTROL]）照原值。
 *
 * ⚠️ [Outline.Generic] 的命中测试在 Android 11 以下不可靠，所以那里回落圆弧
 * （视觉上少一层连续曲率，不影响点击）；超长路径也回落，避免 Skia 丢边。
 */
internal class ContinuousRoundedCornerShape(
    topStart: CornerSize,
    topEnd: CornerSize,
    bottomEnd: CornerSize,
    bottomStart: CornerSize,
    private val extension: Float = CONTINUOUS_CORNER_EXTENSION,
) : CornerBasedShape(topStart, topEnd, bottomEnd, bottomStart) {

    override fun copy(
        topStart: CornerSize,
        topEnd: CornerSize,
        bottomEnd: CornerSize,
        bottomStart: CornerSize,
    ): ContinuousRoundedCornerShape = ContinuousRoundedCornerShape(
        topStart = topStart,
        topEnd = topEnd,
        bottomEnd = bottomEnd,
        bottomStart = bottomStart,
        extension = extension,
    )

    override fun createOutline(
        size: Size,
        topStart: Float,
        topEnd: Float,
        bottomEnd: Float,
        bottomStart: Float,
        layoutDirection: LayoutDirection,
    ): Outline {
        if (topStart + topEnd + bottomEnd + bottomStart == 0f) {
            return Outline.Rectangle(size.toRect())
        }
        val ltr = layoutDirection == LayoutDirection.Ltr
        val topLeft = if (ltr) topStart else topEnd
        val topRight = if (ltr) topEnd else topStart
        val bottomRight = if (ltr) bottomEnd else bottomStart
        val bottomLeft = if (ltr) bottomStart else bottomEnd

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R ||
            size.width >= MAX_GENERIC_CLIP_AXIS_PX || size.height >= MAX_GENERIC_CLIP_AXIS_PX
        ) {
            return Outline.Rounded(
                RoundRect(
                    rect = size.toRect(),
                    topLeft = CornerRadius(topLeft),
                    topRight = CornerRadius(topRight),
                    bottomRight = CornerRadius(bottomRight),
                    bottomLeft = CornerRadius(bottomLeft),
                ),
            )
        }
        return Outline.Generic(
            Path().apply {
                addContinuousRoundRect(
                    width = size.width,
                    height = size.height,
                    topLeft = topLeft,
                    topRight = topRight,
                    bottomRight = bottomRight,
                    bottomLeft = bottomLeft,
                    extension = extension,
                )
            },
        )
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ContinuousRoundedCornerShape) return false
        return topStart == other.topStart &&
            topEnd == other.topEnd &&
            bottomEnd == other.bottomEnd &&
            bottomStart == other.bottomStart &&
            extension == other.extension
    }

    override fun hashCode(): Int {
        var result = topStart.hashCode()
        result = 31 * result + topEnd.hashCode()
        result = 31 * result + bottomEnd.hashCode()
        result = 31 * result + bottomStart.hashCode()
        result = 31 * result + extension.hashCode()
        return result
    }

    override fun toString(): String =
        "ContinuousRoundedCornerShape(topStart=$topStart, topEnd=$topEnd, " +
            "bottomEnd=$bottomEnd, bottomStart=$bottomStart)"
}

internal fun ContinuousRoundedCornerShape(radius: Dp): ContinuousRoundedCornerShape {
    val corner = CornerSize(radius)
    return ContinuousRoundedCornerShape(corner, corner, corner, corner)
}

internal fun ContinuousRoundedCornerShape(
    topStart: Dp = 0.dp,
    topEnd: Dp = 0.dp,
    bottomEnd: Dp = 0.dp,
    bottomStart: Dp = 0.dp,
): ContinuousRoundedCornerShape = ContinuousRoundedCornerShape(
    topStart = CornerSize(topStart),
    topEnd = CornerSize(topEnd),
    bottomEnd = CornerSize(bottomEnd),
    bottomStart = CornerSize(bottomStart),
)

/** 角块长度相对名义半径的倍数；1.0 就是圆弧。 */
private const val CONTINUOUS_CORNER_EXTENSION = 1.1f

/** 三次贝塞尔控制点相对角块的比例。 */
private const val CONTINUOUS_CORNER_CONTROL = 0.643f

/** Compose 用 0.01px 的探针路径量轮廓，超长路径会被 Skia 丢掉。 */
private const val MAX_GENERIC_CLIP_AXIS_PX = 8192f

internal fun Path.addContinuousRoundRect(
    width: Float,
    height: Float,
    topLeft: Float,
    topRight: Float,
    bottomRight: Float,
    bottomLeft: Float,
    extension: Float = CONTINUOUS_CORNER_EXTENSION,
) {
    if (width <= 0f || height <= 0f) return
    val halfMin = min(width, height) * 0.5f
    val ext = extension.coerceIn(1f, 2f)
    fun tile(radius: Float) = max(0f, radius * ext).coerceAtMost(halfMin)

    val tl = tile(topLeft)
    val tr = tile(topRight)
    val br = tile(bottomRight)
    val bl = tile(bottomLeft)
    val handle = 1f - CONTINUOUS_CORNER_CONTROL

    moveTo(tl, 0f)
    lineTo(width - tr, 0f)
    cubicTo(width - tr * handle, 0f, width, tr * handle, width, tr)
    lineTo(width, height - br)
    cubicTo(width, height - br * handle, width - br * handle, height, width - br, height)
    lineTo(bl, height)
    cubicTo(bl * handle, height, 0f, height - bl * handle, 0f, height - bl)
    lineTo(0f, tl)
    cubicTo(0f, tl * handle, tl * handle, 0f, tl, 0f)
    close()
}

/** `Canvas` 里画一块连续圆角矩形（主题页缩略图用）。 */
internal fun DrawScope.drawContinuousRoundRect(
    color: Color,
    topLeft: Offset,
    size: Size,
    cornerRadius: Float,
) {
    if (size.width <= 0f || size.height <= 0f) return
    val path = Path().apply {
        addContinuousRoundRect(
            width = size.width,
            height = size.height,
            topLeft = cornerRadius,
            topRight = cornerRadius,
            bottomRight = cornerRadius,
            bottomLeft = cornerRadius,
        )
    }
    translate(left = topLeft.x, top = topLeft.y) {
        drawPath(path, color)
    }
}
