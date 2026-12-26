package com.nekotoon.app.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.cardContainer
import com.nekotoon.app.ui.theme.tabletLayout

/** 推荐页预览随窗口、配色和沉浸式视图开关更新。 */
@Composable
internal fun ThemePreviewBlock(
    immersive: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val cardColor = scheme.cardContainer
    val tablet = if (tabletLayout) {
        val window = LocalWindowInfo.current.containerDpSize
        if (window.width <= 0.dp || window.height <= 0.dp) return
        tabletPreviewLayout(window)
    } else null
    val frame = if (tablet != null) {
        val maxHeight = if (tablet.aspectRatio < 1f) Sizes.TabletPreviewPortraitMaxHeight else Sizes.ThemePreviewHeight
        Modifier
            .widthIn(max = Sizes.TabletPreviewMaxWidth)
            .heightIn(max = maxHeight)
            .aspectRatio(tablet.aspectRatio)
    } else {
        Modifier.width(Sizes.ThemePreviewWidth).height(Sizes.ThemePreviewHeight)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(Spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Surface(
            modifier = frame,
            shape = if (tablet != null) AppShapes.Card else AppShapes.GroupCard,
            color = scheme.background,
            border = BorderStroke(Sizes.Stroke, scheme.outlineVariant),
        ) {
            AnimatedContent(
                targetState = immersive,
                transitionSpec = {
                    fadeIn(Motion.fade(Motion.Duration.Medium)) togetherWith
                        fadeOut(Motion.fade(Motion.Duration.Fast))
                },
                label = "themePreviewStyle",
            ) { isImmersive ->
                if (tablet != null) {
                    TabletHomePreview(tablet, isImmersive)
                } else {
                    Canvas(Modifier.fillMaxSize()) {
                        if (isImmersive) {
                            drawImmersiveHomeMock(scheme, cardColor)
                        } else {
                            drawStandardHomeMock(scheme, cardColor)
                        }
                        drawStatusBarMock(scheme)
                        drawFloatingBottomBarMock(scheme, cardColor)
                    }
                }
            }
        }

        Text(
            text = buildString {
                if (tablet != null) append("平板")
                append(if (immersive) "推荐页预览 · 沉浸式视图" else "推荐页预览 · 默认视图")
            },
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurfaceVariant,
        )
    }
}

/** 顶部微型状态栏（左时间短条 + 中听筒/镜头点 + 右信号与电池短条），强化手机屏观感。 */
private fun DrawScope.drawStatusBarMock(scheme: ColorScheme) {
    val w = size.width
    val padX = w * 0.085f
    val y = w * 0.048f
    val barH = w * 0.020f
    val tint = scheme.onSurface.copy(alpha = 0.36f)
    // 左侧时间短条
    drawRoundRect(
        color = tint,
        topLeft = Offset(padX, y),
        size = Size(w * 0.11f, barH),
        cornerRadius = CornerRadius(barH / 2f),
    )
    // 中央微型前置打孔
    drawCircle(
        color = scheme.onSurface.copy(alpha = 0.22f),
        radius = w * 0.017f,
        center = Offset(w / 2f, y + barH / 2f),
    )
    // 右侧电池短条
    drawRoundRect(
        color = tint,
        topLeft = Offset(w - padX - w * 0.09f, y),
        size = Size(w * 0.09f, barH),
        cornerRadius = CornerRadius(barH / 2f),
    )
}

/** 默认视图模拟：顶栏三段胶囊 + 分组标题 + 3×2 裸海报封面网格 + 底部次组露出。 */
private fun DrawScope.drawStandardHomeMock(
    scheme: ColorScheme,
    cardColor: Color,
) {
    val w = size.width
    val padX = w * 0.065f
    val topY = w * 0.115f
    val pillH = w * 0.112f
    val pillR = CornerRadius(pillH / 2f)

    // 左上三段无外框切页胶囊（首项淡主色高亮）
    val tabW = w * 0.185f
    val tabGap = w * 0.025f
    for (i in 0..2) {
        val x = padX + i * (tabW + tabGap)
        if (i == 0) {
            drawRoundRect(
                color = scheme.primary.copy(alpha = 0.16f),
                topLeft = Offset(x, topY),
                size = Size(tabW, pillH),
                cornerRadius = pillR,
            )
        }
        val barW = tabW * 0.56f
        val barH = pillH * 0.28f
        drawRoundRect(
            color = if (i == 0) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.35f),
            topLeft = Offset(x + (tabW - barW) / 2f, topY + (pillH - barH) / 2f),
            size = Size(barW, barH),
            cornerRadius = CornerRadius(barH / 2f),
        )
    }

    // 右上圆形显示级别键
    val actionR = pillH * 0.50f
    val actionCenter = Offset(w - padX - actionR, topY + pillH / 2f)
    drawCircle(color = cardColor, radius = actionR, center = actionCenter)
    drawCircle(
        color = scheme.outlineVariant,
        radius = actionR,
        center = actionCenter,
        style = Stroke(width = w * 0.005f),
    )
    drawCircle(color = scheme.onSurfaceVariant.copy(alpha = 0.5f), radius = actionR * 0.32f, center = actionCenter)

    val headerY = topY + pillH + w * 0.080f
    val titleH = w * 0.044f
    val nextY = drawPreviewSection(scheme, headerY, padX)
    drawRoundRect(
        color = scheme.onSurface.copy(alpha = 0.65f),
        topLeft = Offset(padX, nextY + w * 0.055f),
        size = Size(w * 0.24f, titleH),
        cornerRadius = CornerRadius(titleH / 2f),
    )
    drawMockCoverRows(
        scheme = scheme,
        startY = nextY + w * 0.055f + titleH + w * 0.055f,
        rows = 1,
        padX = padX,
    )
}

/** 手机和平板共用的沉浸式头图，按当前主题色绘制。 */
internal fun DrawScope.drawPreviewHero(scheme: ColorScheme, heroH: Float, fade: Float) {
    val w = size.width
    val ambient = lerp(scheme.background, scheme.primary, 0.26f)
    val posterTint = lerp(scheme.background, scheme.primary, 0.44f)

    // 顶部出血海报底 + 无缝羽化氛围渐变
    drawRect(
        brush = Brush.verticalGradient(
            0.00f to posterTint,
            0.34f to ambient,
            0.66f to lerp(ambient, scheme.background, 0.42f),
            0.88f to lerp(ambient, scheme.background, 0.85f),
            1.00f to scheme.background,
            startY = 0f,
            endY = heroH + fade,
        ),
        topLeft = Offset.Zero,
        size = Size(w, heroH + fade),
    )

    // 抽象海报构图剪影
    val artPath = Path().apply {
        moveTo(0f, heroH * 0.56f)
        lineTo(w * 0.30f, heroH * 0.25f)
        lineTo(w * 0.56f, heroH * 0.45f)
        lineTo(w * 0.78f, heroH * 0.20f)
        lineTo(w, heroH * 0.43f)
        lineTo(w, heroH * 0.68f)
        lineTo(0f, heroH * 0.68f)
        close()
    }
    drawPath(
        path = artPath,
        brush = Brush.verticalGradient(
            0.0f to scheme.primary.copy(alpha = 0.22f),
            0.7f to scheme.primary.copy(alpha = 0.08f),
            1.0f to Color.Transparent,
            startY = heroH * 0.18f,
            endY = heroH * 0.68f,
        ),
    )
}

private fun DrawScope.drawImmersiveHomeMock(scheme: ColorScheme, cardColor: Color) {
    val w = size.width
    val padX = w * 0.065f
    val heroH = size.height * 0.50f
    drawPreviewHero(scheme, heroH, w * 0.08f)

    // 左上单选项玻璃下拉胶囊 + 右上圆形键
    val topY = w * 0.115f
    val pillH = w * 0.112f
    val dropW = w * 0.30f
    drawRoundRect(
        color = cardColor.copy(alpha = 0.88f),
        topLeft = Offset(padX, topY),
        size = Size(dropW, pillH),
        cornerRadius = CornerRadius(pillH / 2f),
    )
    drawRoundRect(
        color = scheme.outlineVariant.copy(alpha = 0.7f),
        topLeft = Offset(padX, topY),
        size = Size(dropW, pillH),
        cornerRadius = CornerRadius(pillH / 2f),
        style = Stroke(width = w * 0.005f),
    )
    val textBarH = pillH * 0.28f
    drawRoundRect(
        color = scheme.onSurface.copy(alpha = 0.82f),
        topLeft = Offset(padX + dropW * 0.18f, topY + (pillH - textBarH) / 2f),
        size = Size(dropW * 0.38f, textBarH),
        cornerRadius = CornerRadius(textBarH / 2f),
    )
    val arrowCx = padX + dropW * 0.76f
    val arrowCy = topY + pillH * 0.52f
    val arrowHalf = pillH * 0.15f
    val chevron = Path().apply {
        moveTo(arrowCx - arrowHalf, arrowCy - arrowHalf * 0.45f)
        lineTo(arrowCx, arrowCy + arrowHalf * 0.55f)
        lineTo(arrowCx + arrowHalf, arrowCy - arrowHalf * 0.45f)
    }
    drawPath(
        path = chevron,
        color = scheme.onSurfaceVariant,
        style = Stroke(width = w * 0.010f, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )

    // 右上圆形显示级别键
    val actionR = pillH * 0.50f
    val actionCenter = Offset(w - padX - actionR, topY + pillH / 2f)
    drawCircle(color = cardColor.copy(alpha = 0.88f), radius = actionR, center = actionCenter)
    drawCircle(
        color = scheme.outlineVariant.copy(alpha = 0.7f),
        radius = actionR,
        center = actionCenter,
        style = Stroke(width = w * 0.005f),
    )
    drawCircle(color = scheme.onSurfaceVariant.copy(alpha = 0.55f), radius = actionR * 0.32f, center = actionCenter)

    drawPreviewHeroCaption(scheme, cardColor, heroH * 0.63f)
    drawPreviewSection(scheme, heroH + w * 0.035f, padX)
}

internal fun DrawScope.drawPreviewHeroCaption(scheme: ColorScheme, cardColor: Color, titleY: Float) {
    val w = size.width
    // 居中粗标题条
    val titleW = w * 0.52f
    val titleH = w * 0.048f
    drawRoundRect(
        color = scheme.onSurface.copy(alpha = 0.86f),
        topLeft = Offset((w - titleW) / 2f, titleY),
        size = Size(titleW, titleH),
        cornerRadius = CornerRadius(titleH / 2f),
    )

    // 居中两枚装饰元信息胶囊（左侧主色类别 + 右侧页码）
    val chipY = titleY + titleH + w * 0.042f
    val chipH = w * 0.078f
    val catW = w * 0.25f
    val pageW = w * 0.19f
    val chipGap = w * 0.030f
    val chipsStartX = (w - (catW + chipGap + pageW)) / 2f
    drawRoundRect(
        color = scheme.primary.copy(alpha = 0.16f),
        topLeft = Offset(chipsStartX, chipY),
        size = Size(catW, chipH),
        cornerRadius = CornerRadius(chipH / 2f),
    )
    drawRoundRect(
        color = scheme.primary,
        topLeft = Offset(chipsStartX + catW * 0.22f, chipY + chipH * 0.36f),
        size = Size(catW * 0.56f, chipH * 0.28f),
        cornerRadius = CornerRadius(chipH / 2f),
    )
    val pageX = chipsStartX + catW + chipGap
    drawRoundRect(
        color = cardColor.copy(alpha = 0.90f),
        topLeft = Offset(pageX, chipY),
        size = Size(pageW, chipH),
        cornerRadius = CornerRadius(chipH / 2f),
    )
    drawRoundRect(
        color = scheme.outlineVariant.copy(alpha = 0.7f),
        topLeft = Offset(pageX, chipY),
        size = Size(pageW, chipH),
        cornerRadius = CornerRadius(chipH / 2f),
        style = Stroke(width = w * 0.005f),
    )
    drawRoundRect(
        color = scheme.onSurface.copy(alpha = 0.75f),
        topLeft = Offset(pageX + pageW * 0.22f, chipY + chipH * 0.36f),
        size = Size(pageW * 0.56f, chipH * 0.28f),
        cornerRadius = CornerRadius(chipH / 2f),
    )

    // 居中分页圆点指示器（首点胶囊拉长）
    val dotY = chipY + chipH + w * 0.052f
    val dotH = w * 0.025f
    val activeW = dotH * 2.8f
    val dotGap = dotH * 1.1f
    val totalDotW = activeW + 3 * dotH + 3 * dotGap
    var dx = (w - totalDotW) / 2f
    for (i in 0..3) {
        val dw = if (i == 0) activeW else dotH
        drawRoundRect(
            color = if (i == 0) scheme.onSurface else scheme.onSurface.copy(alpha = 0.25f),
            topLeft = Offset(dx, dotY),
            size = Size(dw, dotH),
            cornerRadius = CornerRadius(dotH / 2f),
        )
        dx += dw + dotGap
    }
}

internal fun DrawScope.drawPreviewSection(
    scheme: ColorScheme,
    sectionY: Float,
    padX: Float,
    columns: Int = 3,
    scaleWidth: Float = size.width,
): Float {
    val secH = scaleWidth * 0.044f
    drawRoundRect(
        color = scheme.onSurface.copy(alpha = 0.72f),
        topLeft = Offset(padX, sectionY),
        size = Size(scaleWidth * 0.28f, secH),
        cornerRadius = CornerRadius(secH / 2f),
    )
    drawRoundRect(
        color = scheme.onSurfaceVariant.copy(alpha = 0.32f),
        topLeft = Offset(size.width - padX - scaleWidth * 0.12f, sectionY + secH * 0.18f),
        size = Size(scaleWidth * 0.12f, secH * 0.68f),
        cornerRadius = CornerRadius(secH / 2f),
    )
    return drawMockCoverRows(
        scheme = scheme,
        startY = sectionY + secH + scaleWidth * 0.055f,
        rows = 2,
        padX = padX,
        columns = columns,
        scaleWidth = scaleWidth,
    )
}

/** 按列数绘制封面，返回最后一行标题的底部位置。 */
private fun DrawScope.drawMockCoverRows(
    scheme: ColorScheme,
    startY: Float,
    rows: Int,
    padX: Float,
    columns: Int = 3,
    scaleWidth: Float = size.width,
): Float {
    val gapX = scaleWidth * 0.042f
    val cardW = (size.width - padX * 2f - gapX * (columns - 1)) / columns
    val cardH = cardW / Sizes.CoverAspect
    val cardRadius = CornerRadius(scaleWidth * 0.045f)
    val labelGap = scaleWidth * 0.025f
    val labelH = scaleWidth * 0.026f
    val rowGap = scaleWidth * 0.060f

    var endY = startY
    for (r in 0 until rows) {
        val y = startY + r * (cardH + labelGap + labelH + rowGap)
        for (c in 0 until columns) {
            val x = padX + c * (cardW + gapX)
            drawRoundRect(
                color = scheme.surfaceContainerHigh,
                topLeft = Offset(x, y),
                size = Size(cardW, cardH),
                cornerRadius = cardRadius,
            )
            // 封面下方微型单行居中标题条
            val labelW = cardW * 0.68f
            drawRoundRect(
                color = scheme.onSurfaceVariant.copy(alpha = 0.36f),
                topLeft = Offset(x + (cardW - labelW) / 2f, y + cardH + labelGap),
                size = Size(labelW, labelH),
                cornerRadius = CornerRadius(labelH / 2f),
            )
        }
        endY = y + cardH + labelGap + labelH
    }
    return endY
}

/** 模拟底部悬浮胶囊导航栏 + 右侧独立圆形搜索钮（按真实 58dp/360dp 比例缩放）。 */
private fun DrawScope.drawFloatingBottomBarMock(
    scheme: ColorScheme,
    cardColor: Color,
) {
    val w = size.width
    val h = size.height
    val barH = w * 0.160f
    val bottomMargin = w * 0.068f
    val barY = h - bottomMargin - barH
    val searchGap = w * 0.032f
    val barW = w * 0.68f
    val searchD = barH
    val startX = (w - (barW + searchGap + searchD)) / 2f

    // 底部柔和托底渐变
    drawRect(
        brush = Brush.verticalGradient(
            0f to Color.Transparent,
            1f to scheme.background.copy(alpha = 0.94f),
            startY = barY - barH * 0.6f,
            endY = h,
        ),
        topLeft = Offset(0f, barY - barH * 0.6f),
        size = Size(w, h - (barY - barH * 0.6f)),
    )

    // 左侧四格胶囊底栏
    drawRoundRect(
        color = cardColor.copy(alpha = 0.94f),
        topLeft = Offset(startX, barY),
        size = Size(barW, barH),
        cornerRadius = CornerRadius(barH / 2f),
    )
    drawRoundRect(
        color = scheme.outlineVariant,
        topLeft = Offset(startX, barY),
        size = Size(barW, barH),
        cornerRadius = CornerRadius(barH / 2f),
        style = Stroke(width = w * 0.005f),
    )

    val cellPad = barH * 0.14f
    val cellW = (barW - cellPad * 2f) / 4f
    val cellH = barH - cellPad * 2f
    drawRoundRect(
        color = scheme.onSurface.copy(alpha = 0.08f),
        topLeft = Offset(startX + cellPad, barY + cellPad),
        size = Size(cellW, cellH),
        cornerRadius = CornerRadius(cellH / 2f),
    )
    for (i in 0..3) {
        val cx = startX + cellPad + cellW * (i + 0.5f)
        val cy = barY + barH / 2f
        drawCircle(
            color = if (i == 0) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.42f),
            radius = barH * 0.17f,
            center = Offset(cx, cy),
        )
    }

    // 右侧独立圆形搜索钮
    val searchCenter = Offset(startX + barW + searchGap + searchD / 2f, barY + searchD / 2f)
    drawCircle(color = cardColor.copy(alpha = 0.94f), radius = searchD / 2f, center = searchCenter)
    drawCircle(
        color = scheme.outlineVariant,
        radius = searchD / 2f,
        center = searchCenter,
        style = Stroke(width = w * 0.005f),
    )
    drawCircle(
        color = scheme.onSurfaceVariant.copy(alpha = 0.6f),
        radius = searchD * 0.18f,
        center = searchCenter,
        style = Stroke(width = w * 0.010f),
    )
}
