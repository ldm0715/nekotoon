package com.nekotoon.app.ui.downloads

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.nekotoon.app.ui.common.SelectionActionCluster
import com.nekotoon.app.ui.common.SelectionIconAction

/**
 * 下载多选态的批量动作簇：开始 / 删除。
 *
 * 下载页与合集下载详情共用 —— 两处的动作集合、顺序、图标完全一致，
 * 抄一份就是迟早一边改了另一边没改。
 *
 * ⚠️ 顺序：**破坏性的放最上**（离拇指最远）、**主动作放最下**（贴着拇指）。
 */
@Composable
internal fun DownloadSelectionActions(
    selectedCount: Int,
    startableCount: Int,
    onStart: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SelectionActionCluster(modifier) {
        // 选中的都是已经在排队 / 正在下的时它没东西可做 —— 禁用比点了没反应诚实
        SelectionIconAction(
            icon = Icons.Outlined.DeleteOutline,
            // 没有文字了，无障碍读到的就是这一句
            contentDescription = "删除",
            onClick = onDelete,
            enabled = selectedCount > 0,
        )

        SelectionIconAction(
            icon = Icons.Filled.PlayArrow,
            contentDescription = "开始下载",
            onClick = onStart,
            enabled = startableCount > 0,
            // 这一簇里**唯一**那个主动作
            emphasized = true,
        )
    }
}
