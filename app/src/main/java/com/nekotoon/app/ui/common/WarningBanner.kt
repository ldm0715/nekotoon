package com.nekotoon.app.ui.common

import androidx.compose.foundation.BorderStroke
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
import com.nekotoon.app.ui.theme.LocalUiStyle
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.isClean

enum class NoticeTone { Warning, Caution }

/**
 * 页面顶部告警提示条：简洁档用淡透明底 + 0.5dp 语义细描边，醒目而不刺眼。
 */
@Composable
fun WarningBanner(
    text: String,
    modifier: Modifier = Modifier,
    tone: NoticeTone = NoticeTone.Warning,
    icon: ImageVector = Icons.Outlined.WarningAmber,
) {
    val clean = LocalUiStyle.current.isClean
    val accent = when (tone) {
        NoticeTone.Warning -> MaterialTheme.colorScheme.error
        NoticeTone.Caution -> MaterialTheme.colorScheme.primary
    }
    val container = if (clean) {
        accent.copy(alpha = 0.08f)
    } else {
        when (tone) {
            NoticeTone.Warning -> MaterialTheme.colorScheme.errorContainer
            NoticeTone.Caution -> MaterialTheme.colorScheme.secondaryContainer
        }
    }
    val content = if (clean) {
        MaterialTheme.colorScheme.onSurface
    } else {
        when (tone) {
            NoticeTone.Warning -> MaterialTheme.colorScheme.onErrorContainer
            NoticeTone.Caution -> MaterialTheme.colorScheme.onSecondaryContainer
        }
    }
    val iconTint = if (clean) accent else content

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        shape = AppShapes.Card,
        color = container,
        contentColor = content,
        border = if (clean) BorderStroke(Spacing.divider, accent.copy(alpha = 0.24f)) else null,
    ) {
        Row(
            modifier = Modifier.padding(Spacing.md),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(Sizes.IconRow),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(start = Spacing.sm),
            )
        }
    }
}
