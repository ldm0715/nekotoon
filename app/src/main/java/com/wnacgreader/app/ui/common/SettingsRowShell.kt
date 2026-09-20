package com.wnacgreader.app.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import com.wnacgreader.app.ui.theme.Sizes
import com.wnacgreader.app.ui.theme.Spacing

/**
 * 设置行共用的外壳：最小行高、点击、内边距与垂直居中。
 * 由 [SettingsRow]、[SettingsSwitchRow] 与 `SettingsOptionRow` 共用。
 *
 * ⚠️ 不绘制底色，也不设置圆角。底色与形状由外层 [SettingsCard] 的 `Surface` 提供；
 * 在此重复绘制会覆盖卡片底色，添加圆角则会在 2dp 间隙两侧形成双层圆弧。
 *
 * ⚠️ 不处理禁用态。禁用态由 [RowTitle]、[RowSubtitle]、[RowValue] 降低文字透明度表达。
 *
 * ⚠️ 不含左右边距，页面边距由调用方提供。单独使用本组件时必须自行包裹容器。
 */
@Composable
internal fun SettingsRowShell(
    onClick: (() -> Unit)?,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    minHeight: Dp = Sizes.SettingsRowMin,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier.clickable(enabled = enabled, onClick = onClick)
                } else {
                    Modifier
                },
            )
            .heightIn(min = minHeight)
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/**
 * 行首的圆形彩色图标底：40dp 圆形与 22dp 图标。取自 AVBox。
 *
 * 底色 `primaryContainer` 与图标色 `onPrimaryContainer` 为配套的语义色对，必须成对使用。
 *
 * ⚠️ 仅用于设置主页的入口行。二级页的行组件一律不配置图标：同类选项逐行添加
 * 彩色圆形图标底会产生视觉噪声。参见 [SettingsRow] 的 `icon` 参数。
 */
@Composable
internal fun SettingsIconBadge(icon: ImageVector) {
    Box(
        modifier = Modifier
            .size(Sizes.SettingsBadge)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(Sizes.SettingsBadgeGlyph),
        )
    }
}

// ---------------- 行内文字三件套 ----------------
// 取自 AVBox。三者的禁用态一致：仅将文字透明度降至 0.38，图标底、开关与单选圈不变。

/** 行的标题。 */
@Composable
internal fun RowTitle(title: String, enabled: Boolean, modifier: Modifier = Modifier) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        // AVBox 的 titleMedium 为 Medium 字重，本项目为 SemiBold，此处覆盖回 Medium
        fontWeight = FontWeight.Medium,
        color = disabledAware(MaterialTheme.colorScheme.onSurface, enabled),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/** 行的副标题：说明该项的用途。文字应简短，较长的说明移入二级页。 */
@Composable
internal fun RowSubtitle(text: String, enabled: Boolean, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = disabledAware(MaterialTheme.colorScheme.onSurfaceVariant, enabled),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(top = Spacing.xs),
    )
}

/**
 * 行的右侧当前值。
 *
 * ⚠️ 调用方必须限制宽度（[Sizes.SettingsValueMaxWidth]）。本组件是行内唯一会自由
 * 变长且不带权重的元素，不限制宽度会把标题栏压缩至零宽。
 */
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

/** 禁用时将透明度降至 0.38。取自 AVBox。 */
private fun disabledAware(color: Color, enabled: Boolean): Color =
    if (enabled) color else color.copy(alpha = 0.38f)
