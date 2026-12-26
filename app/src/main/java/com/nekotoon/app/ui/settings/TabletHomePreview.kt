package com.nekotoon.app.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.DpSize
import com.nekotoon.app.ui.common.LocalWorkMode
import com.nekotoon.app.ui.common.icon
import com.nekotoon.app.ui.common.tabletHeroHeight
import com.nekotoon.app.ui.home.tabletHomeColumns
import com.nekotoon.app.ui.nav.TABS
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.cardContainer

internal data class TabletPreviewLayout(
    val aspectRatio: Float,
    val railFraction: Float,
    val heroFraction: Float,
    val columns: Int,
)

/** 首页占用整个窗口，预览所在的设置面板只限制缩略图尺寸。 */
internal fun tabletPreviewLayout(window: DpSize) = TabletPreviewLayout(
    aspectRatio = window.width / window.height,
    railFraction = Sizes.NavRailWidth / window.width,
    heroFraction = tabletHeroHeight(window.height) / window.height,
    columns = tabletHomeColumns(window.width - Sizes.NavRailWidth - Spacing.lg * 2),
)

@Composable
internal fun TabletHomePreview(layout: TabletPreviewLayout, immersive: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val search = rememberVectorPainter(Icons.Outlined.Search)
    val destinations = TABS.mapIndexed { index, tab ->
        rememberVectorPainter(if (index == 0) tab.iconSelected else tab.icon)
    }
    val actions = listOf(
        rememberVectorPainter(LocalWorkMode.current.icon),
        rememberVectorPainter(Icons.Outlined.AutoAwesome),
    )

    Canvas(Modifier.fillMaxSize()) {
        val rail = size.width * layout.railFraction
        if (rail <= 0f || size.height <= 0f) return@Canvas
        drawPreviewRail(scheme, rail, search, destinations)
        inset(left = rail, top = 0f, right = 0f, bottom = 0f) {
            val hero = size.height * layout.heroFraction
            val header = rail * 1.12f
            val pad = rail * 0.2f
            if (immersive) {
                drawPreviewHero(scheme, hero, rail * 0.32f)
                drawRect(
                    brush = Brush.verticalGradient(
                        listOf(scheme.background.copy(alpha = 0.82f), Color.Transparent),
                        endY = header + pad,
                    ),
                    size = Size(size.width, header + pad),
                )
                // 标题和页码保持居中，不随横屏头图拉宽。
                val caption = minOf(size.width, rail * 5f, hero * 1.3f)
                val margin = (size.width - caption) / 2f
                inset(margin, 0f, margin, 0f) {
                    drawPreviewHeroCaption(scheme, scheme.cardContainer, hero - caption * 0.24f)
                }
            } else {
                drawLine(scheme.outlineVariant, Offset(0f, header), Offset(size.width, header))
            }
            val centerY = header - rail * 0.38f
            repeat(3) { index ->
                val x = pad + index * rail * 0.76f
                val tint = if (index == 0) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.5f)
                drawPreviewLabel(tint, Offset(x, centerY), rail * 0.56f, rail * 0.13f)
            }
            drawRect(scheme.primary, Offset(pad, header - rail * 0.05f), Size(rail * 0.56f, rail * 0.05f))
            actions.forEachIndexed { index, icon ->
                val center = Offset(size.width - pad - rail * (0.32f + index * 0.72f), centerY)
                drawCircle(scheme.cardContainer, rail * 0.28f, center)
                drawPreviewIcon(icon, center, rail * 0.34f, scheme.onSurfaceVariant)
            }

            var sectionY = if (immersive) hero + rail * 0.5f else header + rail * 0.32f
            while (sectionY < size.height) {
                sectionY = drawPreviewSection(scheme, sectionY, pad, layout.columns, rail * 4f) + rail * 0.4f
            }
        }
    }
}

private fun DrawScope.drawPreviewRail(
    scheme: ColorScheme,
    rail: Float,
    search: Painter,
    destinations: List<Painter>,
) {
    drawRect(scheme.surface, size = Size(rail, size.height))
    drawLine(scheme.outlineVariant, Offset(rail, 0f), Offset(rail, size.height))
    val searchCenter = Offset(rail / 2f, rail * 0.74f)
    drawCircle(scheme.primaryContainer, rail * 0.3f, searchCenter)
    drawPreviewIcon(search, searchCenter, rail * 0.36f, scheme.onPrimaryContainer)
    destinations.forEachIndexed { index, icon ->
        val y = if (index == destinations.lastIndex) size.height - rail * 0.85f else rail * (1.68f + index)
        val center = Offset(rail / 2f, y)
        val home = index == 0
        if (home) drawCircle(scheme.primaryContainer, rail * 0.3f, center)
        drawPreviewIcon(icon, center, rail * 0.36f, if (home) scheme.onPrimaryContainer else scheme.onSurfaceVariant)
        drawPreviewLabel(
            if (home) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.5f),
            Offset(rail * 0.3f, y + rail * 0.4f),
            rail * 0.4f,
            rail * 0.09f,
        )
    }
}

private fun DrawScope.drawPreviewIcon(painter: Painter, center: Offset, side: Float, tint: Color) {
    translate(center.x - side / 2f, center.y - side / 2f) {
        with(painter) { draw(Size(side, side), colorFilter = ColorFilter.tint(tint)) }
    }
}

private fun DrawScope.drawPreviewLabel(color: Color, start: Offset, width: Float, height: Float) {
    drawRoundRect(
        color = color,
        topLeft = Offset(start.x, start.y - height / 2f),
        size = Size(width, height),
        cornerRadius = CornerRadius(height / 2f),
    )
}
