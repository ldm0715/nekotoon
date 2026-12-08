package com.nekotoon.app.ui.ranking

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekotoon.app.data.api.dto.RankingType
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing

/**
 * 榜单选择器。把原来横占一整行的 5 个 `FilterChip` 收进底部弹层。
 *
 * 样式是 [com.nekotoon.app.ui.browse.CategoryPickerSheet] 的那一套：
 * 标题 16dp 缩进 + `titleMedium`、`HorizontalDivider` 分割、选中项
 * **变主色 + 尾部一个 `Check`**。两个弹层在同一个 App 里必须是同一副长相。
 *
 * ⚠️ 选项列表**故意用普通 `Column` 而不是 `LazyColumn`**：本 App 的
 * `ModalBottomSheet` 给 `LazyColumn` 的是**无限高约束，会崩**
 * （见 `CategoryPickerSheet` 里那条记录）。5 个选项摊开约 270dp，
 * 任何屏幕都放得下，也就不需要 `CategoryPickerSheet` 那种显式高度。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RankingBoardSheet(
    selected: RankingType,
    onDismiss: () -> Unit,
    onSelect: (RankingType) -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(Modifier.fillMaxWidth()) {
            Text(
                text = "选择榜单",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(
                    start = Spacing.lg,
                    end = Spacing.lg,
                    top = 4.dp,
                    bottom = 12.dp,
                ),
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            RankingType.entries.forEach { type ->
                BoardItem(
                    label = TYPE_LABELS[type] ?: type.value,
                    selected = type == selected,
                    onClick = { onSelect(type) },
                )
            }
        }
    }
}

@Composable
private fun BoardItem(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = "已选中",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(Sizes.IconRow),
            )
        }
    }
}
