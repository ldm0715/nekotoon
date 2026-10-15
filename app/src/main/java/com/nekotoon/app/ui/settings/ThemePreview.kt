package com.nekotoon.app.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import com.nekotoon.app.ui.common.SettingsCardPosition
import com.nekotoon.app.ui.common.SettingsContentCard
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.cardContainer

/**
 * 主题页顶部的**样式缩略图**：一张按当前配色画的手机屏草图。
 *
 * 取自 FlClash 0.9.0 的 `ThemeLivePreview` + `MiniScreen`（`lib/views/theme_preview.dart`）。
 * ⚠️ FlClash 是 Flutter，**只搬参数、不搬实现** —— 这里搬的是几何比例与取色槽位，
 * 画法用 Compose 的 `Canvas` 重写。
 *
 * 手机宽 168dp、比例 9:17、外层卡竖内边距 24dp，都是那边的原值；草图里每个方块
 * 都以 `unit = 手机宽 / 20` 为单位、圆角按方块自身短边走 [AppShapes.fitCorner]。
 *
 * ⚠️ 两处**刻意没照搬**，都是本项目既有决定的必然结果：
 * - **没有 FAB** —— 我们的底栏胶囊本来就没有浮动按钮，参照里那个 `primaryContainer`
 *   圆块画出来会是一个「本 App 不存在的东西」；
 * - 底栏胶囊**不画阴影**（全项目零阴影），改用 1dp `outlineVariant` 描边，
 *   与本 App 真实底栏同一套做法。
 *
 * ⚠️ 配色切换**不做补间**（参照实现是 300ms 的 `ColorScheme.lerp`）——
 * 本项目自己的规矩就是「主题深浅与配色切换不做动画」，缩略图跟着一起瞬变。
 */
@Composable
internal fun ThemePreviewCard(scheme: ColorScheme) {
    SettingsContentCard(
        position = SettingsCardPosition.SINGLE,
        // 参照的外层卡竖内边距就是 24dp
        verticalPadding = Spacing.xl,
    ) {
        val phoneShape = RoundedCornerShape(AppShapes.fitCorner(Sizes.ThemePreviewPhone))
        Box(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .width(Sizes.ThemePreviewPhone)
                .aspectRatio(Sizes.ThemePreviewAspect)
                .clip(phoneShape)
                .background(scheme.surface)
                .border(Sizes.Stroke, scheme.outlineVariant, phoneShape),
        ) {
            Canvas(Modifier.fillMaxSize()) { drawPhoneSketch(scheme) }
        }
    }
}

/**
 * 手机屏里那张草图。页内容一直铺到屏幕下缘，浮动底栏**压在上面** ——
 * 这是参照里 `floatingBar = true` 时的算法（`pageBottom = 0`）。
 */
private fun DrawScope.drawPhoneSketch(scheme: ColorScheme) {
    val unit = size.width / 20f
    val margin = unit * 1.5f
    // 浮动底栏：高 3.2u、左右各留 1.5u。参照里右侧还要再空出一个 FAB 的位置，
    // 我们没有 FAB，所以两边对称。
    val bar = Rect(
        left = margin,
        top = size.height - margin - unit * 3.2f,
        right = size.width - margin,
        bottom = size.height - margin,
    )
    val card = scheme.surfaceContainerLow
    val line = scheme.onSurfaceVariant.copy(alpha = 0.4f)
    val width = size.width - margin * 2

    clipRect(margin, margin, size.width - margin, size.height) {
        var top = margin

        // 顶部标题条 7u × 1.1u
        pill(margin, top, unit * 7f, unit * 1.1f, scheme.onSurface.copy(alpha = 0.72f))
        top += unit * 2.6f

        // 主卡：通栏 × 5u，左边一枚 primary 圆点 + 两行
        block(Rect(margin, top, margin + width, top + unit * 5f), card)
        val dot = unit * 2.2f
        drawCircle(
            color = scheme.primary,
            radius = dot / 2,
            center = Offset(margin + unit + dot / 2, top + unit * 2.5f),
        )
        val lineLeft = margin + unit + dot + unit
        val lineTop = top + (unit * 5f - unit * 2.4f) / 2
        pill(lineLeft, lineTop, unit * 6f, unit, line)
        pill(lineLeft, lineTop + unit * 1.6f, unit * 3.5f, unit * 0.8f, line)
        top += unit * 6f

        // 一对半宽块，右边那块是 secondaryContainer
        val half = (width - unit) / 2
        block(Rect(margin, top, margin + half, top + unit * 4f), card)
        block(
            Rect(margin + half + unit, top, margin + half * 2 + unit, top + unit * 4f),
            scheme.secondaryContainer,
        )
        top += unit * 5f

        // 三张通栏卡
        repeat(3) {
            block(Rect(margin, top, margin + width, top + unit * 4.5f), card)
            top += unit * 5.5f
        }
    }

    // 浮动底栏胶囊 + 四个点，第一个选中（本 App 底栏那套选中态：secondaryContainer + onSecondaryContainer）
    val barRadius = CornerRadius(bar.height / 2)
    drawRoundRect(scheme.cardContainer, bar.topLeft, bar.size, barRadius)
    drawRoundRect(
        color = scheme.outlineVariant,
        topLeft = bar.topLeft,
        size = bar.size,
        cornerRadius = barRadius,
        style = Stroke(width = Sizes.Stroke.toPx()),
    )

    val cell = bar.width / DESTINATIONS
    repeat(DESTINATIONS) { index ->
        val center = Offset(bar.left + cell * index + cell / 2, bar.center.y)
        val dotRadius = unit * 0.45f
        if (index != SELECTED) {
            drawCircle(scheme.onSurfaceVariant, dotRadius, center)
            return@repeat
        }
        drawRoundRect(
            color = scheme.secondaryContainer,
            topLeft = Offset(center.x - unit * 1.4f, center.y - unit * 0.8f),
            size = Size(unit * 2.8f, unit * 1.6f),
            cornerRadius = CornerRadius(unit * 0.8f),
        )
        drawCircle(scheme.onSecondaryContainer, dotRadius, center)
    }
}

/** 底栏圆点的个数与选中项。均为参照实现的值（四个目的地、演示态停在第一个）。 */
private const val DESTINATIONS = 4
private const val SELECTED = 0

/** 通栏 / 行内的一段「文字」：两端半圆的胶囊。 */
private fun DrawScope.pill(left: Float, top: Float, width: Float, height: Float, color: Color) {
    drawRoundRect(color, Offset(left, top), Size(width, height), CornerRadius(height / 2))
}

/** 一块卡片：圆角按自身的短边取档。 */
private fun DrawScope.block(rect: Rect, color: Color) {
    val corner = AppShapes.fitCorner(rect.height.toDp()).toPx()
    drawRoundRect(color, rect.topLeft, rect.size, CornerRadius(corner))
}
