package com.nekotoon.app.ui.detail

import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.nekotoon.app.ui.common.AppDialog

@Composable
internal fun TitleDialog(
    title: String,
    onDismiss: () -> Unit,
    onCopy: () -> Unit,
    onSearch: () -> Unit,
) {
    AppDialog(
        onDismissRequest = onDismiss,
        title = "完整标题",
        confirmText = "搜索",
        onConfirm = onSearch,
        dismissText = "复制",
        onDismiss = onCopy,
    ) {
        SelectionContainer {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
