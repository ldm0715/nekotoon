package com.nekotoon.app.ui.common

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekotoon.app.ui.theme.LocalUiStyle
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.isClean

/**
 * 线路单选行：统一走 [SettingsRowShell] 与 [AppRadio]，与全 App 设置页保持同一排版与交互语言。
 */
@Composable
fun RouteListItem(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: String? = null,
    trailingIsError: Boolean = false,
    trailingColor: Color? = null,
    selected: Boolean = false,
    onTest: (() -> Unit)? = null,
    testEnabled: Boolean = true,
    testing: Boolean = false,
) {
    val clean = LocalUiStyle.current.isClean
    val accent = MaterialTheme.colorScheme.primary

    SettingsRowShell(
        onClick = onClick,
        enabled = true,
        hasSubtitle = !subtitle.isNullOrBlank(),
        modifier = modifier,
    ) {
        if (clean) {
            AppRadio(selected = selected)
        } else {
            RadioButton(selected = selected, onClick = null)
        }
        Spacer(Modifier.width(Spacing.md))

        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) accent else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                RowSubtitle(text = subtitle, enabled = true)
            }
        }

        if (trailing != null) {
            AnimatedContent(
                targetState = trailing,
                transitionSpec = {
                    fadeIn(Motion.fade()) togetherWith fadeOut(Motion.fade())
                },
                label = "routeTrailing",
            ) { text ->
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    color = when {
                        trailingIsError -> MaterialTheme.colorScheme.error
                        trailingColor != null -> trailingColor
                        selected -> accent
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.padding(start = Spacing.sm),
                )
            }
        }

        if (onTest != null) {
            Spacer(Modifier.width(Spacing.xs))
            Box(
                modifier = Modifier
                    .size(Sizes.IconButtonSlot)
                    .clip(CircleShape)
                    .clickable(enabled = testEnabled && !testing, onClick = onTest),
                contentAlignment = Alignment.Center,
            ) {
                if (testing) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(Sizes.IconInline),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Speed,
                        contentDescription = "测这一条",
                        tint = disabledAware(MaterialTheme.colorScheme.onSurfaceVariant, testEnabled),
                        modifier = Modifier.size(Sizes.IconRow),
                    )
                }
            }
        }
    }
}
