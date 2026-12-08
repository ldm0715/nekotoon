package com.nekotoon.app.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing

enum class NoticeTone { Warning, Caution }

/**
 * 页面顶部告警提示条：淡透明底 + 语义细描边，醒目而不刺眼。
 */
@Composable
fun WarningBanner(
    text: String,
    modifier: Modifier = Modifier,
    tone: NoticeTone = NoticeTone.Warning,
    icon: ImageVector = Icons.Outlined.WarningAmber,
    action: (@Composable () -> Unit)? = null,
) {
    val accent = when (tone) {
        NoticeTone.Warning -> MaterialTheme.colorScheme.error
        NoticeTone.Caution -> MaterialTheme.colorScheme.primary
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        shape = AppShapes.Card,
        color = accent.copy(alpha = 0.08f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(Spacing.divider, accent.copy(alpha = 0.24f)),
    ) {
        Row(
            modifier = Modifier.padding(Spacing.md),
            verticalAlignment = if (action != null) Alignment.CenterVertically else Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(Sizes.IconRow),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            action?.invoke()
        }
    }
}
