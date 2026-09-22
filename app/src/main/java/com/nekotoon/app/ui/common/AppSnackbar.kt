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
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.appGlass
import com.nekotoon.app.ui.theme.cardContainer
import com.nekotoon.app.ui.theme.glassSolidBorder
import com.nekotoon.app.ui.theme.glassSolidColor

/**
 * 提示条（「已复制」「已删除」），全 App 唯一入口。
 *
 * ## 为什么不用 M3 默认的 `Snackbar`
 *
 * 默认那版取 `inverseSurface` / `inverseOnSurface` —— 语义是「反色浮层」，
 * 浅色主题下弹一块深色、深色主题下弹一块亮色。本项目的中性族被 `remapNeutrals`
 * 钉死，**唯独没覆盖 `inverseSurface`**，于是它是全 App 唯一一个不听色板的浮面，
 * 混在这里看着像从别的应用漏进来的。
 *
 * 现在改走本项目的浮起手法：`cardContainer` + 1dp `outlineVariant` 描边、零阴影 ——
 * 与底栏胶囊、图标键同一套。
 *
 * 内边距与 M3 默认同值（左右 16dp / 上下 12dp），加上一行 `bodyMedium` 正好 48dp 高。
 */
@Composable
fun AppSnackbarHost(hostState: SnackbarHostState, modifier: Modifier = Modifier) {
    SnackbarHost(hostState = hostState, modifier = modifier) { data ->
        Surface(
            // 形状、底色、描边交给 `appGlass`（浮在内容之上，没有独立源层 → 玻璃壳）
            modifier = Modifier.appGlass(
                shape = AppShapes.Chip,
                bodyColor = MaterialTheme.colorScheme.cardContainer,
                minDimension = Sizes.ToolbarHeight,
            ),
            shape = AppShapes.Chip,
            color = glassSolidColor(MaterialTheme.colorScheme.cardContainer),
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = glassSolidBorder(
                BorderStroke(Sizes.Stroke, MaterialTheme.colorScheme.outlineVariant),
            ),
        ) {
            Text(
                text = data.visuals.message,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    // 提示条不可点，无障碍通知只能靠 liveRegion（M3 默认 `Snackbar` 也是这么做的）
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .padding(horizontal = Spacing.lg, vertical = Spacing.md),
            )
        }
    }
}
