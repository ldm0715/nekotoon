package com.nekotoon.app.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.LocalAiColors
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing

/** 封面上 AI 图标徽章的落位。 */
enum class AiBadgePosition {
    TOP_START,
    BOTTOM_START,
}

/** AI 翻译与 AI 上色的统一图标。 */
val AiTranslateIcon: ImageVector get() = Icons.Outlined.Translate
val AiColorIcon: ImageVector get() = Icons.Outlined.Palette

/** 上色风格名称（对齐官方 formatAiDetailText）。 */
fun aiColorStyleLabel(style: String): String = when (val trimmed = style.trim()) {
    "lighting" -> "光影"
    "", "default" -> "厚涂"
    else -> trimmed
}

/** AI 上色标签文案；详情页可附带风格说明。 */
fun aiColorLabel(style: String = "", showStyle: Boolean = false): String =
    if (showStyle) "AI上色 · ${aiColorStyleLabel(style)}" else "AI上色"

/** 界面底面用的 AI 图标 + 文字标签（详情页首屏卡、章节列表行共用）。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiInlineBadges(
    hasMtr: Boolean,
    hasMcolor: Boolean,
    modifier: Modifier = Modifier,
    mcolorStyle: String = "",
    showStyle: Boolean = false,
) {
    if (!hasMtr && !hasMcolor) return
    val colors = LocalAiColors.current
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        if (hasMtr) {
            AiInlineTag(
                icon = AiTranslateIcon,
                text = "AI翻译",
                contentColor = colors.translate,
                containerColor = colors.translateBg,
            )
        }
        if (hasMcolor) {
            AiInlineTag(
                icon = AiColorIcon,
                text = aiColorLabel(mcolorStyle, showStyle),
                contentColor = colors.color,
                containerColor = colors.colorBg,
            )
        }
    }
}

@Composable
private fun AiInlineTag(
    icon: ImageVector,
    text: String,
    contentColor: Color,
    containerColor: Color,
) {
    Row(
        modifier = Modifier
            .background(color = containerColor, shape = AppShapes.Chip)
            .padding(horizontal = Spacing.sm, vertical = Spacing.hairline),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(Sizes.IconInline),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            maxLines = 1,
            softWrap = false,
        )
    }
}
