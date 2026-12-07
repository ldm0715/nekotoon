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
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.nekotoon.app.ui.theme.LocalUiStyle
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.isClean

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
    /**
     * 传了就把这一行的矩形交给形变 —— 点它进二级页时**页面从这一行长出来**
     * （见 `MorphContent.Page`）。只有**会进二级页**的行才传。
     */
    morphKey: String? = null,
    onClick: (() -> Unit)? = null,
) {
    SettingsRowShell(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        morphKey = morphKey,
        // 窗口里那份替身照这一行的样子画 —— 就是这一行自己的参数，不用调用方再给一遍
        morphGhost = morphKey?.let {
            MorphContent.Page(title = title, subtitle = subtitle, valueText = valueText, icon = icon)
        },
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

        // 简洁档原地弹抽屉的枚举项用上下双箭头（UnfoldMore），进二级页（带 morphKey 或无 valueText）用 ChevronRight。
        if (onClick != null) {
            val isPicker = LocalUiStyle.current.isClean && morphKey == null && !valueText.isNullOrBlank()
            RowChevron(enabled = enabled, isPicker = isPicker)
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
                if (LocalUiStyle.current.isClean) {
                    RowValue(text = valueText, enabled = enabled)
                } else {
                    SettingsValueBadge(valueText)
                }
            }
        }
        if (LocalUiStyle.current.isClean) {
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
        } else {
            Slider(
                value = value,
                onValueChange = onValueChange,
                onValueChangeFinished = onValueChangeFinished,
                enabled = enabled,
                valueRange = valueRange,
                steps = steps,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.sm),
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
 * 2. **需要行首图标的动作行** —— 图标**自身带状态**时才用（如下载页的 ▶ / ⏸）。
 *    纯粹为装饰而行首挂图标的，改用 [SettingsRow]。
 *
 * ⚠️ 几何与 [SettingsRowShell] 一致（左右 16dp、上下 8dp、最小 64dp），
 * 否则同一组内的卡片高度不齐。
 *
 * @param subtitle 与 [SettingsRow] 同一套几何（标题下 4dp）。用于「立即备份」这类
 *   需要带一句状态说明的动作行。
 * @param titleTrailing 与 [SettingsSliderRow] 的取值药丸同一个位置：**标题那一行的右端**。
 *   传 [SettingsValueBadge] 即可得到「跟缓存大小一样的标记」。副标题在下一行，不受影响。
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
        onLongClick = onLongClick,
        onLongClickLabel = onLongClickLabel,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            // ⚠️ 跟着禁用态一起变灰：行灰了、图标还是亮的，读出来就是「这一行能点」——
            // 和 `RowChevron` 是同一条，两处必须一起改。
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
