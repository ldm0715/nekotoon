package com.nekotoon.app.ui.shelf

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.nekotoon.app.ui.common.AppDialog
import com.nekotoon.app.ui.theme.AppShapes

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

    AppDialog(
        onDismissRequest = onDismiss,
        title = title,
        confirmText = "添加",
        confirmEnabled = name.isNotEmpty() && !duplicate,
        onConfirm = { onConfirm(name) },
        dismissText = "取消",
        onDismiss = onDismiss,
    ) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            singleLine = true,
            isError = duplicate,
            shape = AppShapes.Chip,
            placeholder = { Text("标签名") },
            modifier = Modifier.fillMaxWidth(),
            supportingText = {
                Text(
                    text = when {
                        name.isEmpty() -> "输入要添加的标签名"
                        duplicate -> "已在该分组中"
                        moving -> "确定后移入该分组"
                        else -> "加入该分组"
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
}
