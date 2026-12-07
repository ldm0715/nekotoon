package com.nekotoon.app.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.LocalUiStyle
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.cardContainer
import com.nekotoon.app.ui.theme.isClean

/**
 * 全局提示条（「已复制」「已删除」等）：
 * 实心不透明胶囊，亮色为纯白 `cardContainer`、暗色为暖炭 `cardContainer`，配 `outlineVariant` 细描边，
 * 与弹窗和下拉菜单保持同一材质，不走反色黑底也不走无源层半透明玻璃。
 */
@Composable
fun AppSnackbarHost(hostState: SnackbarHostState, modifier: Modifier = Modifier) {
    val clean = LocalUiStyle.current.isClean
    val shape = if (clean) AppShapes.Button else AppShapes.Chip
    val borderWidth = if (clean) Spacing.divider else Sizes.Stroke

    SnackbarHost(hostState = hostState, modifier = modifier) { data ->
        Surface(
            shape = shape,
            color = MaterialTheme.colorScheme.cardContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(borderWidth, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Text(
                text = data.visuals.message,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .padding(horizontal = Spacing.lg, vertical = Spacing.md),
            )
        }
    }
}
