package com.wnacgreader.app.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wnacgreader.app.ui.theme.Spacing

/**
 * 「线路」类设置项的统一样式 —— 接口线路、图片线路共用。
 *
 * 之前两者是各写一份的同构代码：每条线路一张 20dp 圆角卡片，
 * 选中态整张铺 `primaryContainer`。列表一长就是一片色块，
 * 而且"选中"这一语义在同一个页面里跟别处长得不一样。
 *
 * 现在：**不是卡片**（靠分割线分组），选中态只用**左侧 3dp 色条 + 标题加重**。
 *
 * @param selected 当前生效的那一条。
 * @param trailing 右侧的延迟数字之类的状态。不可达时配合 [trailingIsError]。
 * @param onTest 传 `null` 就不显示测速按钮（图片线路没有单条测速）。
 * @param showDivider 行尾是否画分割线。由调用方按 `index < lastIndex` 传 ——
 *   最后一行不画，否则会跟区块自己的尾部分割线叠成两条。
 */
@Composable
fun RouteListItem(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: String? = null,
    trailingIsError: Boolean = false,
    selected: Boolean = false,
    onTest: (() -> Unit)? = null,
    testEnabled: Boolean = true,
    showDivider: Boolean = false,
) {
    val accent = MaterialTheme.colorScheme.primary
    val dividerColor = MaterialTheme.colorScheme.outlineVariant
    val barColor = if (selected) accent else Color.Transparent

    Column(modifier.fillMaxWidth()) {
        Surface(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth(),
            // 透明：不做卡片，页面底色直接透出来
            color = Color.Transparent,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    // drawBehind 必须在 padding 之前 —— 色条要占满整行高度
                    .drawBehind {
                        if (barColor != Color.Transparent) {
                            drawRect(color = barColor, size = Size(3.dp.toPx(), size.height))
                        }
                    }
                    .padding(start = Spacing.lg, top = Spacing.md, bottom = Spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (trailing != null) {
                    Text(
                        text = trailing,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (trailingIsError) {
                            MaterialTheme.colorScheme.error
                        } else if (selected) {
                            accent
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(start = Spacing.sm),
                    )
                }

                if (onTest != null) {
                    IconButton(onClick = onTest, enabled = testEnabled) {
                        Icon(
                            imageVector = Icons.Filled.Speed,
                            contentDescription = "测这一条",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        if (showDivider) {
            HorizontalDivider(
                color = dividerColor,
                // 左边缩进跟文字对齐（色条 3dp + 起始内边距），不要顶到行首
                modifier = Modifier.padding(start = Spacing.lg),
            )
        }
    }
}
