package com.nekotoon.app.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.nekotoon.app.ui.theme.Spacing

/**
 * 内联开关行：仅含单个布尔值的设置就地开关，整行可点。
 */
@Composable
fun SettingsSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    SettingsRowShell(
        onClick = { onCheckedChange(!checked) },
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

        AppSwitch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}
