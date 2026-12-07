package com.nekotoon.app.ui.reader

import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.nekotoon.app.data.api.dto.MtrPageData
import com.nekotoon.app.data.prefs.MtrBg
import com.nekotoon.app.data.prefs.MtrConfig
import com.nekotoon.app.ui.common.LocalWorkMode
import com.nekotoon.app.ui.common.freeTextSuppressed
import com.nekotoon.app.ui.theme.Sizes

private const val BG_SOLID_ARGB = 0xFFFFFFFF.toInt()
private const val BG_HALF_ARGB = 0xC7FFFFFF.toInt() // ~78% 半透明白底

/**
 * AI 翻译气泡叠加层。
 *
 * - **工作场合模式门禁**：非 `WorkMode.OFF` 时完全不绘制（译文台词属于自由文本）。
 * - **零 SubcomposeLayout / 零子 Composable**：在单节点 `drawWithCache` 内一次排版、
 *   双层绘制（先全部气泡底、再全部气泡文字），列表快速滑动零分配且完全透传手势。
 */
@Composable
fun MtrOverlay(
    page: MtrPageData,
    natW: Int,
    natH: Int,
    config: MtrConfig,
    customTypeface: Typeface?,
    modifier: Modifier = Modifier,
) {
    if (freeTextSuppressed(LocalWorkMode.current)) return
    if (page.boxes.isEmpty()) return

    val effectiveW = if (natW > 0) natW else page.w
    val effectiveH = if (natH > 0) natH else page.h
    if (effectiveW <= 0 || effectiveH <= 0) return

    val cornerRadiusDp = Sizes.MtrBubbleRadius

    Spacer(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val density = this.density
                val containerWDp = size.width / density
                val containerHDp = size.height / density
                val fit = MtrLayout.fitRect(containerWDp, containerHDp, effectiveW, effectiveH)
                val bubbles = if (fit != null) {
                    MtrLayout.layoutPage(page, fit.width, fit.height, config)
                } else {
                    emptyList()
                }
                val radiusPx = cornerRadiusDp.toPx()
                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = if (config.bg == MtrBg.HALF) BG_HALF_ARGB else BG_SOLID_ARGB
                }
                val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textAlign = Paint.Align.CENTER
                    typeface = customTypeface ?: if (Build.VERSION.SDK_INT >= 28) {
                        Typeface.create(Typeface.DEFAULT, 600, false)
                    } else {
                        Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    }
                }
                val rect = RectF()

                onDrawBehind {
                    if (fit == null || bubbles.isEmpty()) return@onDrawBehind
                    val oxPx = fit.offsetX * density
                    val oyPx = fit.offsetY * density

                    drawIntoCanvas { canvas ->
                        val native = canvas.nativeCanvas
                        // 第一遍：全部气泡底（防止相邻气泡底遮住前一个气泡的字）
                        for (b in bubbles) {
                            rect.set(
                                oxPx + b.left * density,
                                oyPx + b.top * density,
                                oxPx + (b.left + b.width) * density,
                                oyPx + (b.top + b.height) * density,
                            )
                            native.drawRoundRect(rect, radiusPx, radiusPx, bgPaint)
                        }
                        // 第二遍：全部气泡文字
                        for (b in bubbles) {
                            drawBubbleText(
                                native = native,
                                paint = textPaint,
                                bubble = b,
                                originX = oxPx + b.left * density,
                                originY = oyPx + b.top * density,
                                boxW = b.width * density,
                                boxH = b.height * density,
                                density = density,
                            )
                        }
                    }
                }
            },
    )
}

private fun drawBubbleText(
    native: android.graphics.Canvas,
    paint: Paint,
    bubble: LaidOutBubble,
    originX: Float,
    originY: Float,
    boxW: Float,
    boxH: Float,
    density: Float,
) {
    val fsPx = bubble.fontSize * density
    paint.textSize = fsPx
    paint.color = MtrLayout.parseTextColorArgb(bubble.textColorHex)

    val fm = paint.fontMetrics
    val baselineCenterOffset = -(fm.ascent + fm.descent) / 2f

    native.save()
    native.clipRect(originX, originY, originX + boxW, originY + boxH)

    if (!bubble.vertical) {
        val lineHeightPx = fsPx * MtrLayout.LINE_HEIGHT_RATIO
        val totalH = bubble.lines.size * lineHeightPx
        val startY = originY + (boxH - totalH) / 2f
        val cx = originX + boxW / 2f
        bubble.lines.forEachIndexed { idx, line ->
            val cy = startY + (idx + 0.5f) * lineHeightPx
            native.drawText(line, cx, cy + baselineCenterOffset, paint)
        }
    } else {
        // 竖排：右至左排各列（对齐官方 flexDirection: 'row-reverse'）
        val colWidthPx = fsPx * MtrLayout.LINE_HEIGHT_RATIO
        val charHeightPx = fsPx * MtrLayout.VERTICAL_ADVANCE_RATIO
        val totalW = bubble.lines.size * colWidthPx
        val rightEdge = originX + (boxW + totalW) / 2f
        val maxColChars = bubble.lines.maxOf { it.codePointCount(0, it.length) }
        val blockH = maxColChars * charHeightPx
        val startY = originY + (boxH - blockH) / 2f

        bubble.lines.forEachIndexed { colIdx, col ->
            val colCenterX = rightEdge - (colIdx + 0.5f) * colWidthPx
            val glyphs = MtrLayout.splitCodePoints(col)
            glyphs.forEachIndexed { charIdx, glyph ->
                val charCenterY = startY + (charIdx + 0.5f) * charHeightPx
                when (MtrLayout.verticalTransformOf(glyph)) {
                    VerticalCharTransform.ROTATE_90 -> {
                        native.save()
                        native.rotate(90f, colCenterX, charCenterY)
                        native.drawText(glyph, colCenterX, charCenterY + baselineCenterOffset, paint)
                        native.restore()
                    }
                    VerticalCharTransform.SHIFT_PUNCT -> {
                        val dx = fsPx * 0.3f
                        val dy = -fsPx * 0.3f
                        native.drawText(
                            glyph,
                            colCenterX + dx,
                            charCenterY + dy + baselineCenterOffset,
                            paint,
                        )
                    }
                    VerticalCharTransform.NONE -> {
                        native.drawText(glyph, colCenterX, charCenterY + baselineCenterOffset, paint)
                    }
                }
            }
        }
    }
    native.restore()
}
