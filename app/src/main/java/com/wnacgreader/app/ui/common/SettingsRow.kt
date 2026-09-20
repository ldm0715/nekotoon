package com.wnacgreader.app.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.wnacgreader.app.ui.theme.Sizes
import com.wnacgreader.app.ui.theme.Spacing

/**
 * 设置页的通用行：可选图标底、标题与副标题、右侧当前值、尾部尖括号。取自 AVBox。
 *
 * `subtitle` 说明该项的用途，内容固定；`valueText` 显示该项的当前取值，随设置变化。
 *
 * ⚠️ 尖括号仅在 `onClick` 非空时绘制。只读行（如「类型」「VPN」）必须传
 * `onClick = null`：为其绘制尖括号会传达「可进入」的错误语义。
 *
 * ⚠️ `icon` 仅由设置主页的入口行传入。二级页一律不传：同行内容为同类选项，
 * 逐行添加彩色图标底会产生视觉噪声。
 *
 * ⚠️ `valueText` 的宽度固定限制为 [Sizes.SettingsValueMaxWidth]（120dp）。
 * 不加限制时，较长的取值（如完整路径）会将标题栏压缩至零宽。
 *
 * @param valueEmphasis 将当前值设为主色，用于标记当前生效的取值。
 * @param enabled 传 `false` 时仅降低文字透明度（0.38），图标底不变。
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
    onClick: (() -> Unit)? = null,
) {
    SettingsRowShell(onClick = onClick, enabled = enabled, modifier = modifier) {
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

        // ⚠️ 不设置 size 与 padding，与 AVBox 一致，使用 Material 图标的默认边长。
        // ⚠️ 必须使用 `ChevronRight`（粗 V 形），不得改用 `KeyboardArrowRight`（细箭头带竖线）。
        if (onClick != null) {
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * 卡片内一行**可点击的动作**：朴素图标 + 标题 + 可选尾部件。
 *
 * 与 [SettingsRow] 的差别只有一处：行首图标是 20dp 的朴素图标（`onSurfaceVariant`），
 * **不是**彩色圆形图标底（[SettingsIconBadge]）。圆底是设置主页入口行的专用语言，
 * 用在「新建文件夹」「添加端点」这类页内动作上会喧宾夺主。
 *
 * 用途是二级页里的两类行：
 * 1. **「添加一项」** —— 放在列表卡的最后一行（`+ 添加端点`、`新建文件夹`）。
 *    这是本项目安置此类动作的**统一做法**，不要改用悬在卡片里的药丸按钮。
 * 2. **可下钻的条目** —— 如 WebDAV 的子文件夹行，此时 `trailing` 传尖括号。
 *
 * ⚠️ 几何与 [SettingsRowShell] 一致（左右 16dp、上下 8dp、最小 64dp），
 * 否则同一组内的卡片高度不齐。
 */
@Composable
fun SettingsActionRow(
    title: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
) {
    SettingsRowShell(onClick = onClick, enabled = enabled, modifier = modifier) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(end = Spacing.md)
                .size(Sizes.IconRow),
        )
        RowTitle(title = title, enabled = enabled, modifier = Modifier.weight(1f))
        trailing?.invoke()
    }
}
