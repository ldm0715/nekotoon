package com.nekotoon.app.ui.detail

import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.nekotoon.app.ui.common.AppTextButton

/**
 * 长按详情页标题弹出的完整书名。卡片里的标题最多三行，长标题看不全，也不好拿去搜。
 *
 * [title] 由调用方传 `maskedTitle()` 之后的值；这个弹窗只在 `WorkMode.OFF` 下打开。
 *
 * @param onSearch 把标题填进搜索框（不自动搜，长标题通常要先删掉一截）。
 */
@Composable
internal fun TitleDialog(
    title: String,
    onDismiss: () -> Unit,
    onCopy: () -> Unit,
    onSearch: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("完整标题") },
        text = {
            // 允许只选一段复制（比如只要作者名）
            SelectionContainer {
                Text(text = title, style = MaterialTheme.typography.bodyLarge)
            }
        },
        confirmButton = {
            AppTextButton(onClick = onSearch) { Text("搜索") }
        },
        dismissButton = {
            AppTextButton(onClick = onCopy) { Text("复制") }
        },
    )
}
