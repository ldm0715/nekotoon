package com.wnacgreader.app.ui.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wnacgreader.app.data.api.dto.CategoryNode

/**
 * 分类选择器 —— **Finder 分栏视图（Miller columns）**。
 *
 * ```
 * ┌────────────┬──────────────┐
 * │ 全部分類    │              │
 * │ 同人誌  ▸ │  日語         │
 * │ 單行本     │  English      │
 * │ 雜誌&短篇  │  漢化      ✓  │
 * │ 寫真&      │  CG畫集       │
 * │   Cosplay  │              │
 * │ 韓漫       │              │
 * └────────────┴──────────────┘
 * ```
 *
 * 层级靠**横向位置**表达：左栏是父，点它右栏就换上它的子项。
 * 不是缩进树（子项在父项下面），也不是折叠面板（一行一张卡）。
 *
 * 点左栏 = 选中该顶级分类并展开它的子项（**不关闭**，好让你接着挑语言）；
 * 点右栏 = 选中该子分类并关闭。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryPickerSheet(
    tree: List<CategoryNode>,
    selectedCateId: Int,
    onDismiss: () -> Unit,
    onSelect: (cateId: Int, closeSheet: Boolean) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        CategoryColumns(
            tree = tree,
            selectedCateId = selectedCateId,
            onSelect = onSelect,
        )
    }
}

@Composable
private fun CategoryColumns(
    tree: List<CategoryNode>,
    selectedCateId: Int,
    onSelect: (cateId: Int, closeSheet: Boolean) -> Unit,
) {
    // 左栏当前「正被浏览」的那一个 —— 它的子项显示在右栏。
    // 初始落在包含当前选中项的那一组上，没有就取第一组。
    var activeTopId by remember {
        mutableIntStateOf(
            tree.firstOrNull { it.owns(selectedCateId) }?.id
                ?: tree.firstOrNull()?.id
                ?: NO_CATE,
        )
    }
    val activeTop = tree.firstOrNull { it.id == activeTopId }

    // 两栏各自滚动，所以整体高度必须显式给定 —— 否则 LazyColumn 拿到无限高约束会崩
    val sheetHeight = (LocalConfiguration.current.screenHeightDp * 0.55f).dp

    Column(Modifier.fillMaxWidth()) {
        Text(
            text = "选择分类",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 12.dp),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Row(Modifier.fillMaxWidth().height(sheetHeight)) {
            LazyColumn(Modifier.weight(1f).fillMaxHeight()) {
                items(tree, key = { it.id }) { node ->
                    ColumnItem(
                        label = node.name,
                        active = node.id == activeTopId,
                        selected = node.id == selectedCateId,
                        hasChildren = node.subs.isNotEmpty(),
                        onClick = {
                            activeTopId = node.id
                            if (node.subs.isEmpty()) {
                                // 没有子分类可展开，点它就是最终选择
                                onSelect(node.id, true)
                            } else {
                                // 有子分类：选中它 + 让右栏换上子项，弹层留着
                                onSelect(node.id, false)
                            }
                        },
                    )
                }
            }

            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            LazyColumn(Modifier.weight(1f).fillMaxHeight()) {
                val subs = activeTop?.subs.orEmpty()
                if (subs.isEmpty()) {
                    item("empty") {
                        Text(
                            text = if (activeTop == null) "" else "该分类没有子分类",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                } else {
                    items(subs, key = { it.id }) { sub ->
                        ColumnItem(
                            label = sub.name,
                            active = false,
                            selected = sub.id == selectedCateId,
                            hasChildren = false,
                            onClick = { onSelect(sub.id, true) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ColumnItem(
    label: String,
    active: Boolean,
    selected: Boolean,
    hasChildren: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                when {
                    active -> MaterialTheme.colorScheme.surfaceContainerHighest
                    else -> Color.Transparent
                },
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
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
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = "已选中",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        } else if (hasChildren) {
            Icon(
                imageVector = Icons.Filled.KeyboardArrowRight,
                contentDescription = "有子分类",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** 「一个都没选中」的哨兵值。分类 id 不会是负数。 */
private const val NO_CATE = -1

/** 这一组（自身或它的某个子分类）是不是当前选中的。 */
internal fun CategoryNode.owns(cateId: Int): Boolean =
    id == cateId || subs.any { it.id == cateId }
