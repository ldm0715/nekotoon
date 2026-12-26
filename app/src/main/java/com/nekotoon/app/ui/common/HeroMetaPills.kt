package com.nekotoon.app.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.cardContainer

/** 先为 AI 图标留出空间，窄屏时只让作品信息换行。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AlbumMetaRow(
    hasMtr: Boolean,
    hasMcolor: Boolean,
    mcolorStyle: String?,
    modifier: Modifier = Modifier,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(Spacing.xs),
    content: @Composable () -> Unit,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FlowRow(
            modifier = Modifier.weight(1f, fill = false),
            horizontalArrangement = horizontalArrangement,
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            content()
        }
        AiMetaIcons(hasMtr, hasMcolor, mcolorStyle)
    }
}

/** 首页轮播与沉浸式详情页共用的作品信息。 */
@Composable
fun HeroMetaPills(
    category: String,
    pages: Int,
    isSeries: Boolean,
    seriesStatus: Int,
    hasMtr: Boolean,
    hasMcolor: Boolean,
    modifier: Modifier = Modifier,
    mcolorStyle: String? = null,
) {
    val pagesText = pagesLabel(pages, isSeries)
    val statusText = if (isSeries) seriesStatusLabel(seriesStatus) else null
    val hasCategory = category.isNotBlank()
    if (!hasCategory && pagesText == null && statusText == null) {
        AiMetaIcons(hasMtr, hasMcolor, mcolorStyle)
        return
    }

    val scheme = MaterialTheme.colorScheme
    AlbumMetaRow(
        hasMtr = hasMtr,
        hasMcolor = hasMcolor,
        mcolorStyle = mcolorStyle,
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(
            space = Spacing.sm,
            alignment = Alignment.CenterHorizontally,
        ),
    ) {
        if (hasCategory) {
            HeroMetaPill(
                text = category,
                icon = Icons.Outlined.Category,
                containerColor = scheme.primary.copy(alpha = 0.14f),
                borderColor = scheme.primary.copy(alpha = 0.28f),
                contentColor = scheme.primary,
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (pagesText != null) {
            HeroMetaPill(
                text = pagesText,
                icon = if (isSeries) SeriesIcon else Icons.AutoMirrored.Outlined.MenuBook,
                containerColor = scheme.cardContainer.copy(alpha = 0.88f),
                borderColor = scheme.outlineVariant,
                contentColor = scheme.onSurface,
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (statusText != null) {
            HeroMetaPill(
                text = statusText,
                icon = null,
                containerColor = scheme.cardContainer.copy(alpha = 0.72f),
                borderColor = scheme.outlineVariant,
                contentColor = scheme.onSurfaceVariant,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun HeroMetaPill(
    text: String,
    icon: ImageVector?,
    containerColor: Color,
    borderColor: Color,
    contentColor: Color,
    fontWeight: FontWeight,
) {
    Surface(
        shape = AppShapes.Button,
        color = containerColor,
        contentColor = contentColor,
        border = BorderStroke(Spacing.divider, borderColor),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.sm + Spacing.hairline, vertical = Spacing.xs),
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(Sizes.IconInline),
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = fontWeight,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
