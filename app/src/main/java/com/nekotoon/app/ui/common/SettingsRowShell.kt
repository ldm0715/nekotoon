package com.nekotoon.app.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.outlined.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.isLightScheme
import com.nekotoon.app.ui.theme.settingsIconColor

/**
 * 设置行共用的外壳：最小行高、点击、内边距与垂直居中。
 *
 * 不绘制底色与圆角（由外层 [SettingsCard] 提供），不处理整行禁用态（由文字降透明表达）。
 */
@Composable
internal fun SettingsRowShell(
    onClick: (() -> Unit)?,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    minHeight: Dp = Sizes.SettingsRowMin,
    hasSubtitle: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onClick == null) {
                    Modifier
                } else if (onLongClick != null) {
                    Modifier.combinedClickable(
                        enabled = enabled,
                        onLongClickLabel = onLongClickLabel,
                        onLongClick = onLongClick,
                        onClick = onClick,
                    )
                } else {
                    Modifier.clickable(enabled = enabled, onClick = onClick)
                },
            )
            .heightIn(
                min = if (!hasSubtitle && minHeight == Sizes.SettingsRowMin) {
                    Sizes.TouchTarget
                } else {
                    minHeight
                },
            )
            .padding(
                horizontal = Spacing.lg,
                vertical = if (!hasSubtitle) Spacing.xs else Spacing.md,
            ),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** 设置主页入口行的行首图标：32dp 极淡同色圆底 + 18dp 鲜明线性图标，不随种子色变化。 */
@Composable
internal fun SettingsIconBadge(icon: ImageVector) {
    val dark = !isLightScheme()
    val tint = settingsIconColor(icon.name, dark = dark)
    val bgAlpha = if (dark) 0.18f else 0.12f
    Box(
        modifier = Modifier
            .size(Sizes.SettingsBadge)
            .clip(CircleShape)
            .background(tint.copy(alpha = bgAlpha)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(Sizes.SettingsBadgeGlyph),
        )
    }
}

@Composable
internal fun RowTitle(title: String, enabled: Boolean, modifier: Modifier = Modifier) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Medium,
        color = disabledAware(MaterialTheme.colorScheme.onSurface, enabled),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

@Composable
internal fun RowSubtitle(text: String, enabled: Boolean, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = disabledAware(MaterialTheme.colorScheme.onSurfaceVariant, enabled),
        modifier = modifier.padding(top = Spacing.xs),
    )
}

@Composable
internal fun RowValue(
    text: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    emphasis: Boolean = false,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = when {
            !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
            emphasis -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

internal fun disabledAware(color: Color, enabled: Boolean): Color =
    if (enabled) color else color.copy(alpha = 0.38f)

/** 行内弱色取值文字标记。 */
@Composable
internal fun SettingsValueBadge(text: String, modifier: Modifier = Modifier) {
    RowValue(text = text, enabled = true, modifier = modifier)
}

@Composable
internal fun RowChevron(
    enabled: Boolean = true,
    isPicker: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Icon(
        imageVector = if (isPicker) Icons.Outlined.UnfoldMore else Icons.Filled.ChevronRight,
        contentDescription = null,
        tint = disabledAware(MaterialTheme.colorScheme.onSurfaceVariant, enabled),
        modifier = if (isPicker) modifier.padding(start = Spacing.xs).size(Sizes.IconInline) else modifier,
    )
}
