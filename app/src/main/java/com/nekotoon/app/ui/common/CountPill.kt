package com.nekotoon.app.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.appGlass
import com.nekotoon.app.ui.theme.glassNeutralBody
import com.nekotoon.app.ui.theme.glassSolidBorder
import com.nekotoon.app.ui.theme.glassSolidColor

/**
 * 页内工具条上的读数胶囊（不可点），与 [PillButton] 共用同一套玻璃胶囊外壳 [PillSurface]。
 */
@Composable
internal fun CountPill(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconDescription: String? = null,
    height: Dp = Sizes.ChipHeight,
) {
    PillSurface(
        modifier = modifier,
        onClick = null,
        minDimension = height,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        PillContent(text, icon, iconDescription, height, trailing = false)
    }
}

/**
 * 可点小胶囊：与 [CountPill] 共用同一套玻璃胶囊外壳 [PillSurface]，保证并排时视觉完全统一。
 */
@Composable
internal fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    height: Dp = Sizes.ChipHeight,
) {
    PillSurface(
        modifier = modifier,
        onClick = if (enabled) onClick else null,
        minDimension = height,
        contentColor = if (enabled) {
            MaterialTheme.colorScheme.onSurface
        } else {
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        },
    ) {
        PillContent(text, icon, null, height, trailing = true)
    }
}

@Composable
private fun PillContent(
    text: String,
    icon: ImageVector?,
    iconDescription: String?,
    height: Dp,
    trailing: Boolean,
) {
    val glyph: @Composable () -> Unit = {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = iconDescription,
                modifier = Modifier.size(Sizes.IconInline),
            )
        }
    }

    Row(
        modifier = Modifier
            .height(height)
            .padding(
                start = if (!trailing && icon != null) Spacing.sm else Spacing.md,
                end = if (trailing && icon != null) Spacing.sm else Spacing.md,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.hairline),
    ) {
        if (!trailing) glyph()
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (trailing) glyph()
    }
}

/**
 * 胶囊外壳（[CountPill] 与 [PillButton] 共用）：
 * 可点时由外层 Box 承接 48dp 触达槽与点击，内层 Surface 仅负责绘制可见玻璃胶囊与按压反馈，
 * 确保可点与不可点胶囊在尺寸、玻璃体色、高光边与阴影上逐像素一致。
 */
@Composable
private fun PillSurface(
    modifier: Modifier,
    onClick: (() -> Unit)?,
    contentColor: Color,
    minDimension: Dp = Sizes.ChipHeight,
    content: @Composable () -> Unit,
) {
    val shape = AppShapes.Button
    val body = glassNeutralBody()
    val surfaceColor = glassSolidColor(body)
    val surfaceBorder = glassSolidBorder(
        BorderStroke(Sizes.Stroke, MaterialTheme.colorScheme.outlineVariant),
    )

    if (onClick == null) {
        Surface(
            modifier = modifier.appGlass(
                shape = shape,
                bodyColor = body,
                minDimension = minDimension,
            ),
            shape = shape,
            color = surfaceColor,
            contentColor = contentColor,
            border = surfaceBorder,
            content = content,
        )
    } else {
        val interactionSource = remember { MutableInteractionSource() }
        Box(
            modifier = modifier
                .sizeIn(minWidth = Sizes.TouchTarget, minHeight = Sizes.TouchTarget)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier
                    .appGlass(
                        shape = shape,
                        bodyColor = body,
                        minDimension = minDimension,
                    )
                    .clip(shape)
                    .indication(interactionSource, LocalIndication.current),
                shape = shape,
                color = surfaceColor,
                contentColor = contentColor,
                border = surfaceBorder,
                content = content,
            )
        }
    }
}
