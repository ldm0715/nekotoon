package com.nekotoon.app.ui.shelf

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/**
 * 手动添加标签的输入框。**不在作品标签里也能收藏** —— 这是分组菜单的兜底路径。
 *
 * 已在这个分组里时直接拦住（同名标签只占一行）；在别的分组里则允许保存并移过来，
 * 提示文字写清这一后果。
 */
@Composable
internal fun TagNameDialog(
    title: String,
    existingInGroup: Set<String>,
    existingElsewhere: Set<String>,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf("") }
    val name = text.trim()
    val duplicate = name.isNotEmpty() && name in existingInGroup
    val moving = name.isNotEmpty() && name in existingElsewhere

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    isError = duplicate,
                    placeholder = { Text("标签名") },
                    supportingText = {
                        Text(
                            text = when {
                                name.isEmpty() -> "输入要添加的标签名"
                                duplicate -> "这个标签已经在这个分组里"
                                moving -> "已收藏过，确定后会移入这个分组"
                                else -> "标签会加入这个分组"
                            },
                            color = if (duplicate) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    },
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name) },
                enabled = name.isNotEmpty() && !duplicate,
            ) { Text("添加") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
