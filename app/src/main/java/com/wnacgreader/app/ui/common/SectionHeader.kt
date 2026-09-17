package com.wnacgreader.app.ui.common

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.wnacgreader.app.ui.theme.Spacing

/**
 * 区块标题行：左边标题，右边可选动作（「更多」这类）。
 *
 * ⚠️ **自带左右页面边距**（[Spacing.lg]），所以父容器必须是**通栏**的 ——
 * 别再给外层加一次水平内边距，否则会叠成双倍。
 *
 * 默认样式是**弱色小标签**，给设置页的分组标题用 —— 那上面还有页面标题
 * （`titleLarge`），分组标签不该和内容标题抢权重。
 * 内容区块（首页推荐流的分组）传 [Emphasis.STRONG]，
 * 那里的标题是正文级信息，要压得住卡片。
 */
enum class Emphasis { NORMAL, STRONG }

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    emphasis: Emphasis = Emphasis.NORMAL,
    action: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = when (emphasis) {
                Emphasis.NORMAL -> MaterialTheme.typography.titleSmall
                Emphasis.STRONG -> MaterialTheme.typography.titleMedium
            },
            color = when (emphasis) {
                Emphasis.NORMAL -> MaterialTheme.colorScheme.onSurfaceVariant
                Emphasis.STRONG -> MaterialTheme.colorScheme.onSurface
            },
            modifier = Modifier.weight(1f),
        )
        action?.invoke()
    }
}
