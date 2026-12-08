package com.nekotoon.app.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import com.nekotoon.app.ui.theme.Spacing

/** 单选列表项。[description] 用于承载选项说明文字。 */
data class SettingsOption(
    val label: String,
    val description: String? = null,
)

/**
 * 单选项行：标题、可选说明与右侧单选圈。取自 AVBox。
 *
 * 行高与其它设置行同为 `Sizes.SettingsRowMin`。
 *
 * @param enabled 传 `false` 时整行不可点，文字与单选圈一并置灰。
 */
@Composable
fun SettingsOptionRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    enabled: Boolean = true,
) {
    SettingsRowShell(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        hasSubtitle = !description.isNullOrBlank(),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                // 同 RowTitle：本项目的 titleMedium 为 SemiBold，此处覆盖回 AVBox 的 Medium
                fontWeight = FontWeight.Medium,
                color = when {
                    !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                    selected -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurface
                },
            )
            if (!description.isNullOrBlank()) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                        alpha = if (enabled) 1f else 0.38f,
                    ),
                    modifier = Modifier.padding(top = Spacing.xs),
                )
            }
        }
        AppRadio(selected = selected, enabled = enabled)
    }
}
