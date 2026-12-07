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
import com.nekotoon.app.ui.theme.appGlass
import com.nekotoon.app.ui.theme.cardContainer
import com.nekotoon.app.ui.theme.glassSolidBorder
import com.nekotoon.app.ui.theme.glassSolidColor
import com.nekotoon.app.ui.theme.isClean

@Composable
fun AppSnackbarHost(hostState: SnackbarHostState, modifier: Modifier = Modifier) {
    val clean = LocalUiStyle.current.isClean
    val shape = if (clean) AppShapes.Button else AppShapes.Chip
    SnackbarHost(hostState = hostState, modifier = modifier) { data ->
        Surface(
            modifier = Modifier.appGlass(
                shape = shape,
                bodyColor = MaterialTheme.colorScheme.cardContainer,
                minDimension = Sizes.ToolbarHeight,
            ),
            shape = shape,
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
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .padding(horizontal = Spacing.lg, vertical = Spacing.md),
            )
        }
    }
}
