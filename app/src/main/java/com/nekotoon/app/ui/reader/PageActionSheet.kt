package com.nekotoon.app.ui.reader

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.nekotoon.app.ui.common.AppDialog
import com.nekotoon.app.ui.common.ImmersiveDialogWindow

/**
 * 长按页图弹出的保存确认弹窗（走全 App 统一的 [AppDialog]）。
 *
 * 调用方需先关弹窗再落库，避免独立 window 遮挡保存结果提示条。
 */
@Composable
fun PageActionSheet(
    pageNumber: Int,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    AppDialog(
        onDismissRequest = onDismiss,
        title = "保存第 $pageNumber 页",
        confirmText = "保存",
        onConfirm = onSave,
        dismissText = "取消",
        onDismiss = onDismiss,
    ) {
        // 阅读器隐藏系统栏，独立弹窗 window 需再次保持沉浸态。
        ImmersiveDialogWindow()
        Text(
            text = "将当前页原图保存到系统相册。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
