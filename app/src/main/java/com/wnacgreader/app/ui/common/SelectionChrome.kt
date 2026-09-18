package com.wnacgreader.app.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.wnacgreader.app.ui.theme.Spacing

/**
 * 多选态的工具条：**已选 N 项 · 全选 / 取消全选 · 退出**。
 * 取代平时的 [ListToolbar]（下载页取代它自己那条工具条）。
 *
 * ## 为什么抽成共享件
 *
 * 这段以前只写在 `DownloadsScreen.DownloadsToolbar` 里。书架两列现在也要多选，
 * 再抄一份就是「同一件事在两个页面表现成两样」—— 那正是这套 UI 一直在避免的。
 *
 * ⚠️ 自带左右页面边距（[Spacing.lg]），父容器必须**通栏**。
 * 高度固定 [TOOLBAR_HEIGHT]，和 [ListToolbar] / [SearchBar] 换进换出时位置不跳。
 *
 * @param allSelected 决定那个按钮写「全选」还是「取消全选」——
 *   **同一个按钮点两下就是选全和取消全**，不是两个按钮。
 */
@Composable
fun SelectionToolbar(
    selectedCount: Int,
    allSelected: Boolean,
    onToggleSelectAll: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(TOOLBAR_HEIGHT)
            .padding(horizontal = Spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "已选 $selectedCount 项",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.weight(1f))
        TextButton(onClick = onToggleSelectAll) {
            Text(if (allSelected) "取消全选" else "全选")
        }
        IconButton(onClick = onExit) {
            Icon(Icons.Filled.Close, contentDescription = "退出多选")
        }
    }
}

/**
 * 底部批量操作条：多选态下从屏幕底部浮出来。
 *
 * 只提供容器（底色 + 内边距 + 一行按钮），**按钮由调用方给** ——
 * 下载页是「开始下载 + 删除」，书架是「删除」，内容不一样。
 *
 * ⚠️ 必须放在**列表之外**（`Column` 里 `Box(weight(1f))` 的兄弟位置），
 * 否则会跟着列表一起滚。
 */
@Composable
fun SelectionActionBar(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg, vertical = Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            content = content,
        )
    }
}
