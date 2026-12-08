package com.nekotoon.app.ui.detail

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import com.nekotoon.app.ui.common.GroupSheetTitle
import com.nekotoon.app.ui.common.RowTitle
import com.nekotoon.app.ui.common.SettingsCard
import com.nekotoon.app.ui.common.SettingsGroup
import com.nekotoon.app.ui.common.SettingsRowShell
import com.nekotoon.app.ui.common.settingsCardPosition
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing

/**
 * 分享抽屉：将作品标题、编号、官网链接与组合文案拆成整卡行，点哪行复制哪行。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShareSheet(
    items: List<ShareItem>,
    onCopy: (ShareItem) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = Spacing.xl),
        ) {
            GroupSheetTitle("分享")

            SettingsGroup(modifier = Modifier.padding(horizontal = Spacing.lg)) {
                items.forEachIndexed { index, item ->
                    SettingsCard(position = settingsCardPosition(index, items.size)) {
                        SettingsRowShell(
                            onClick = { onCopy(item) },
                            enabled = true,
                            hasSubtitle = true,
                        ) {
                            Icon(
                                imageVector = shareItemIcon(item.label),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(Sizes.IconBar),
                            )
                            Spacer(Modifier.width(Spacing.md))
                            Column(modifier = Modifier.weight(1f)) {
                                RowTitle(title = item.label, enabled = true)
                                Text(
                                    text = item.text,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = Spacing.xs),
                                )
                            }
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .padding(start = Spacing.md)
                                    .size(Sizes.IconRow),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun shareItemIcon(label: String): ImageVector = when (label) {
    "标题" -> Icons.Outlined.Title
    "编号" -> Icons.Outlined.Tag
    "官网链接" -> Icons.Outlined.Link
    else -> Icons.Outlined.Description
}
