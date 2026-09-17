package com.wnacgreader.app.ui.common

import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.wnacgreader.app.ui.theme.AppShapes

/**
 * 按钮包装件。
 *
 * ⚠️ 存在的理由是：**Material3 的按钮形状不受 `MaterialTheme.shapes` 控制**。
 * `Button` / `OutlinedButton` / `TextButton` 取的是 `ButtonDefaults.shape`，
 * 也就是 `ShapeDefaults.Full` —— 一个两端全圆的胶囊。改主题的圆角尺度对它们
 * 完全无效，必须逐个调用点传 `shape`。包一层就不用记得这件事了。
 */

@Composable
fun PrimaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = AppShapes.Button,
        content = content,
    )
}

@Composable
fun SecondaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = AppShapes.Button,
        content = content,
    )
}

/** 文字按钮同理 —— 形状不影响外观，但影响涟漪的裁切范围。 */
@Composable
fun AppTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    TextButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = AppShapes.Button,
        content = content,
    )
}
