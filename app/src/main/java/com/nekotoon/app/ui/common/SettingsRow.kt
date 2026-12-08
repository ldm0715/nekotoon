package com.nekotoon.app.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing

/**
 * 设置页的通用行：可选行首图标、标题与副标题、右侧当前值、尾部尖括号。
 *
 * 尖括号仅在 `onClick` 非空时绘制；`icon` 仅由设置主页的入口行传入；
 * `valueText` 限宽 [Sizes.SettingsValueMaxWidth]（120dp）避免挤占标题栏。
 */
@Composable
fun SettingsRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    valueText: String? = null,
    valueEmphasis: Boolean = false,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    SettingsRowShell(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        hasSubtitle = !subtitle.isNullOrBlank(),
    ) {
        if (icon != null) {
            SettingsIconBadge(icon)
            Spacer(Modifier.width(Spacing.lg))
        }

        Column(modifier = Modifier.weight(1f)) {
            RowTitle(title = title, enabled = enabled)
            if (!subtitle.isNullOrBlank()) {
                RowSubtitle(text = subtitle, enabled = enabled)
            }
        }

        if (!valueText.isNullOrBlank()) {
            RowValue(
                text = valueText,
                enabled = enabled,
                emphasis = valueEmphasis,
                modifier = Modifier
                    .widthIn(max = Sizes.SettingsValueMaxWidth)
                    .padding(start = Spacing.sm),
            )
        }
        trailing?.invoke()

        if (onClick != null) {
            RowChevron(enabled = enabled)
        }
    }
}

@Composable
fun SettingsSliderRow(
    title: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    valueText: String? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = Spacing.sm),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RowTitle(title = title, enabled = enabled, modifier = Modifier.weight(1f))
            if (valueText != null) {
                Spacer(Modifier.width(Spacing.lg))
                RowValue(text = valueText, enabled = enabled)
            }
        }
        AppSlider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            enabled = enabled,
            valueRange = valueRange,
            steps = steps,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg),
        )
    }
}

/**
 * 卡片内一行可点击动作：行首朴素图标 + 标题 + 可选尾部件。
 */
@Composable
fun SettingsActionRow(
    title: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    subtitle: String? = null,
    titleTrailing: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
) {
    SettingsRowShell(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        hasSubtitle = !subtitle.isNullOrBlank(),
        onLongClick = onLongClick,
        onLongClickLabel = onLongClickLabel,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = disabledAware(MaterialTheme.colorScheme.onSurfaceVariant, enabled),
            modifier = Modifier
                .padding(end = Spacing.md)
                .size(Sizes.IconRow),
        )
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RowTitle(title = title, enabled = enabled, modifier = Modifier.weight(1f))
                titleTrailing?.invoke()
            }
            if (!subtitle.isNullOrBlank()) {
                RowSubtitle(text = subtitle, enabled = enabled)
            }
        }
        trailing?.invoke()
    }
}
