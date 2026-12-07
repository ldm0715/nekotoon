package com.nekotoon.app.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing

/**
 * 锚定在设置行右侧的弹出下拉选择行：共用全 App 统一的 [AppDropdownMenu]。
 */
@Composable
fun SettingsDropdownRow(
    title: String,
    options: List<SettingsOption>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val currentLabel = options.getOrNull(selectedIndex)?.label.orEmpty()

    Box(modifier = modifier.fillMaxWidth()) {
        SettingsRowShell(
            onClick = { onExpandedChange(true) },
            enabled = enabled,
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

            Box {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (currentLabel.isNotBlank()) {
                        RowValue(
                            text = currentLabel,
                            enabled = enabled,
                            modifier = Modifier
                                .widthIn(max = Sizes.SettingsValueMaxWidth)
                                .padding(start = Spacing.sm),
                        )
                    }
                    RowChevron(enabled = enabled, isPicker = true)
                }

                AppDropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { onExpandedChange(false) },
                    alignEnd = true,
                ) {
                    options.forEachIndexed { index, option ->
                        val selected = index == selectedIndex
                        val prevSelected = index - 1 == selectedIndex
                        if (index > 0 && !selected && !prevSelected) {
                            AppDropdownDivider()
                        }
                        AppDropdownMenuItem(
                            label = option.label,
                            selected = selected,
                            onClick = {
                                onSelect(index)
                                onExpandedChange(false)
                            },
                        )
                    }
                }
            }
        }
    }
}
