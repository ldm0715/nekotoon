package com.nekotoon.app.ui.common

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.decorationAccent

/**
 * 页内小标题：**图标 + `titleMedium` 文字**，右侧可选动作。
 *
 * 详情页的「标签」「简介」用 —— 那两处是页面正文里的结构分段，
 * 一眼扫过去只有两行字，和上下的正文分不开。
 *
 * ## 为什么不是 [SectionHeader]
 *
 * [SectionHeader] **自带 [Spacing.lg] 左右页面边距**，父容器必须通栏。
 * 详情页这两处在**已经带边距的 `Column` 里**，套上去会叠成双倍边距。
 * 两者是「通栏区块标题」和「列内分段标题」两件事，不合并。
 *
 * 图标取 `primary`（和 [SectionHeader] 的强标题竖线同一个色）——
 * 它们表达的是同一件事：**这里是上一段和下一段的交界**。
 *
 * ⚠️ 图标尺寸用 `Sizes.IconRow`（20dp）：统一图标尺寸时从 18dp 提到了 20dp，
 * 和设置行 / 区块标题的**行首图标**同一档。`titleMedium` 是 16sp，
 * 20dp 的图标仍和首字齐平。
 */
@Composable
fun SectionTitle(
    icon: ImageVector,
    text: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = decorationAccent(),
            modifier = Modifier.size(Sizes.IconRow),
        )
        Spacer(Modifier.width(Spacing.xs))
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
        )
        action?.invoke()
    }
}
