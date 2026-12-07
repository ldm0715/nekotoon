package com.nekotoon.app.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.nekotoon.app.ui.theme.LocalUiStyle
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.isClean

/**
 * 内联开关行：仅含单个布尔值的设置就地开关，不进入二级页。几何与 [SettingsRow] 一致。
 *
 * 判据：该设置只包含一个控件时使用内联开关；包含两个以上控件或需要解释性内容时，
 * 应改为二级页。
 *
 * 整行可点击，开关的 `onCheckedChange` 传 `null`，避免整行与开关各自触发一次。
 *
 * @param subtitle 补充说明。不得用于显示当前状态，状态由开关自身表达。
 * @param icon 与 [SettingsRow] 一致：设置主页传入，二级页不传。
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

        if (LocalUiStyle.current.isClean) {
            AppSwitch(checked = checked, onCheckedChange = null, enabled = enabled)
        } else {
            Switch(checked = checked, onCheckedChange = null, enabled = enabled)
        }
    }
}
