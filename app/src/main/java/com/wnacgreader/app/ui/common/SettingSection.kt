package com.wnacgreader.app.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.wnacgreader.app.ui.theme.Spacing

/**
 * 设置页的一个分组：**弱色小标题 + 一张装行的卡 + 可选说明**。
 *
 * 「标题在卡外面」是刻意的：组标题的权重天然低于组内内容，
 * 不会和行里的正文抢层级。iOS 分组表、Android 系统设置都是这么排的。
 *
 * @param action 标题右侧的动作（测速 / 说明图标等）。
 * @param hint 组内短说明。**长技术说明不要放这里** —— 会常驻主界面，
 *   应当收进标题右侧的图标按钮后面。
 */
@Composable
fun SettingSection(
    title: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    action: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        SectionHeader(title = title, action = action)
        SettingsCard(content = content)
        if (!hint.isNullOrBlank()) {
            Text(
                text = hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = Spacing.lg),
            )
        }
    }
}
