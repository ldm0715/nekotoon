package com.nekotoon.app.ui.common

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable

@Composable
fun RemoveFavoriteDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AppDialog(
        onDismissRequest = onDismiss,
        title = "取消收藏？",
        confirmText = "取消收藏",
        onConfirm = onConfirm,
        destructive = true,
        dismissText = "再想想",
        onDismiss = onDismiss,
    ) {
        Text(
            text = "这本会从书架及所有分组中移除，已下载文件与阅读进度保留。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
