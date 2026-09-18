package com.wnacgreader.app.ui.common

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wnacgreader.app.ui.theme.AppShapes
import com.wnacgreader.app.ui.theme.Spacing

/** 假输入框的高度。48dp 是无障碍触达下限，别再往下压。 */
private val BAR_HEIGHT = 48.dp

/**
 * 「点一下跳走」的假输入框 —— 首页顶部的搜索入口。
 *
 * 长得像输入框，点下去是跳转，而不是就地编辑。
 *
 * 分类页的分类选择器**曾经**也用它，现在改成了 [ListToolbar] 里那个紧凑的筛选按钮 ——
 * 通栏假输入框把首屏内容压得太低。这条注释保留是因为那套尺寸（16/10/14/11/18/8）
 * 的来历还在：之前两处各写了一遍近似实现，逐值相同，改一处漏一处。
 *
 * 高度固定 [BAR_HEIGHT]：之前靠内边距撑，实际高度随字体大小浮动，
 * 系统字体调大后会明显变高。
 */
@Composable
fun BarButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    labelColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm)
            .height(BAR_HEIGHT),
        shape = AppShapes.Button,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = labelColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = Spacing.sm),
            )
            if (trailingIcon != null) {
                Icon(
                    imageVector = trailingIcon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
