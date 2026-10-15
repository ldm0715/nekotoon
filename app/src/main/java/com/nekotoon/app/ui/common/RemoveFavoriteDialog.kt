package com.nekotoon.app.ui.common

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable

/**
 * 「取消收藏」的二次确认。
 *
 * ## 为什么取消要确认、收藏不要
 *
 * 加收藏是纯增量、点错再点一下就回来了；**取消会连带丢掉分组归属** —— 那一条不在
 * 书架上任何地方显示，用户点的时候看不见它，事后也没法还原成原来的分组。
 * 破坏性且不可见的东西才需要拦一下。
 *
 * ⚠️ 文案**只陈述比对过的后果**，而且要把「分组」那条说清楚：
 * 这本可能同时属于**好几个**分组，取消收藏是**从所有分组里一并移除** ——
 * 只说「分组归属没掉」会让人以为是某一个。
 * 作品本身、已下载的文件、阅读进度都不受影响 —— 这几句是全部事实。
 * （`ui-design.md` §四 那条「只陈述比对过的项，不下判语」是同一条原则。）
 *
 * ⚠️ 它**不知道**这本具体属于几个分组（那要每个 aid 单独查一次 `observeGroupIdsOf`），
 * 所以写成条件句 —— 不在任何分组里时那句依然是真话，不构成噪声。
 */
@Composable
fun RemoveFavoriteDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("取消收藏？") },
        text = {
            Text(
                text = "这本会从书架移除。如果它加入了分组，会从所有分组里一并移除。" +
                    "已下载的文件和阅读进度都保留。",
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            TonalButton(onClick = onConfirm) { Text("取消收藏") }
        },
        dismissButton = {
            AppTextButton(onClick = onDismiss) { Text("再想想") }
        },
    )
}
