package com.nekotoon.app.ui.common

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.nekotoon.app.ui.theme.Spacing

enum class Emphasis { NORMAL, STRONG }

/**
 * 区块标题行：自带左右页面边距（[Spacing.lg]），无左侧竖线装饰。
 * [Emphasis.STRONG] 用 `titleLarge` 对齐主内容分组标题，[Emphasis.NORMAL] 用弱色 `titleSmall`。
 */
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
                Emphasis.STRONG -> MaterialTheme.typography.titleLarge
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
