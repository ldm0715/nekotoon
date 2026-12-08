package com.nekotoon.app.ui.browse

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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekotoon.app.data.api.dto.CategoryNode
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing

/**
 * 分类选择器 —— **Finder 分栏视图（Miller columns）**。
 *
 * ```
 * ┌────────────┬──────────────┐
 * │ 全部分類    │  全部         │
 * │ 同人誌  ▸ │  日語         │
 * │ 單行本     │  English      │
 * │ 雜誌&短篇  │  漢化      ✓  │
 * │ 寫真&      │  CG畫集       │
 * │   Cosplay  │              │
 * │ 韓漫       │              │
 * └────────────┴──────────────┘
 * ```
 *
 * 层级靠**横向位置**表达：左栏是父，点它右栏就换上它那一组的内容。
 * 不是缩进树（子项在父项下面），也不是折叠面板（一行一张卡）。
 *
 * ## 左栏只管导航，右栏才是选项
 *
 * 点左栏**只**换右栏 —— 不改筛选条件、不关弹层。
 * 右栏第一行永远是「**全部**」，下面才是它的子分类。
 *
 * 「全部」用的就是左栏这一组**自己的 id**。这不是特例，是服务端本来就认顶级 id：
 * `cate_id=5`（同人誌）返回它旗下全部子类的作品（实测 `pages=17590`，
 * 而 `cate_id=0` 是 24910）。**顶级 id 和子类 id 一样是合法筛选条件。**
 *
 * ## 为什么要这么设计
 *
 * 以前顶级分类**不可选**（点它只展开），唯一例外是「没有子项可展开的那些」点了直接生效。
 * 那条例外路径既自成一类，又和首页的「更多」冲突 —— 「更多」拿到的正是顶级 id
 * （首页各版块的 `cate_id` 是 `5` / `6` / `19` / `3`），
 * 于是它能选中一个在这个选择器里根本选不了的东西。
 *
 * 加了「全部」之后两边就统一了：**进任何一组都是「点左栏 → 点右栏」两步，没有例外**，
 * 而「更多」跳转等价于「选中某组的『全部』」—— 弹层打开时正是那个状态。
 *
 * 代价是没有子项的组（「全部分類」、寫真&Cosplay）也要两步才能选中，右栏只有一行
 * 「全部」。换来的是没有分支的交互。
 *
 * 点右栏任意一行 = 选中并关闭。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryPickerSheet(
    tree: List<CategoryNode>,
    selectedCateId: Int,
    onDismiss: () -> Unit,
    onSelect: (cateId: Int) -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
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
    onSelect: (cateId: Int) -> Unit,
) {
    // 左栏当前「正被浏览」的那一个 —— 它的子项显示在右栏。
    //
    // ⚠️ **存「用户点过哪个」，不要存算好的结果。**
    // 写成 `remember { tree.firstOrNull { … } ?: … }` 是错的：`tree` 是网络来的，
    // 弹层可能在它到达之前就打开（限速时窗口很大），那时算出的是 `NO_CATE`；
    // 而 `remember` 没有 key、**永远不会重算**，树到了也只会在缓存里返回 `NO_CATE`
    // —— 右栏永久空白。这里 `browsedTopId` 初值 `null` 表示「还没点过」，
    // 于是下面的派生值每次重组都重算，树一到就自然落到正确的组上。
    var browsedTopId by remember { mutableStateOf<Int?>(null) }
    val activeTop = tree.firstOrNull { it.id == browsedTopId }
        ?: tree.firstOrNull { it.owns(selectedCateId) }
        ?: tree.firstOrNull()

    // 两栏各自滚动，所以整体高度必须显式给定 —— 否则 LazyColumn 拿到无限高约束会崩
    val sheetHeight = (LocalConfiguration.current.screenHeightDp * 0.55f).dp

    Column(Modifier.fillMaxWidth()) {
        Text(
            text = "选择分类",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(start = Spacing.lg, end = Spacing.lg, top = Spacing.xs, bottom = Spacing.md),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Row(Modifier.fillMaxWidth().height(sheetHeight)) {
            // 左栏：**只浏览**。点它右栏换上这一组的内容，不改条件、不关弹层。
            LazyColumn(Modifier.weight(1f).fillMaxHeight()) {
                items(tree, key = { it.id }) { node ->
                    ColumnItem(
                        label = node.name,
                        active = node.id == activeTop?.id,
                        selected = node.id == selectedCateId,
                        hasChildren = node.subs.isNotEmpty(),
                        onClick = { browsedTopId = node.id },
                    )
                }
            }

            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // 右栏：第一行永远是「全部」，下面是这一组的子分类。
            //
            // 「全部」用的就是左栏这一组**自己的 id**。这不是特例 —— 服务端
            // `cate_id=5`（同人誌）本来就返回它旗下全部子类的作品，所以顶级 id
            // 和子类 id 一样是合法筛选条件。
            //
            // 有了它，左栏就不必再区分「有没有子项」：**每一组都有右栏**，
            // 没有子项的那些（「全部分類」、寫真&Cosplay）右栏就只有孤零零一行「全部」。
            // 换来的统一是：进任何一组都是「点左栏 → 点右栏」两步，没有例外路径。
            LazyColumn(Modifier.weight(1f).fillMaxHeight()) {
                val top = activeTop
                if (top == null) {
                    // 只有树还没到（或真的空了）才会走到这里
                    item("empty") {
                        Text(
                            text = "",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                } else {
                    item("all") {
                        ColumnItem(
                            label = "全部",
                            active = false,
                            selected = top.id == selectedCateId,
                            hasChildren = false,
                            onClick = { onSelect(top.id) },
                        )
                    }
                    items(top.subs, key = { it.id }) { sub ->
                        ColumnItem(
                            label = sub.name,
                            active = false,
                            selected = sub.id == selectedCateId,
                            hasChildren = false,
                            onClick = { onSelect(sub.id) },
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
            maxLines = 2,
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
        } else if (hasChildren) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "有子分类",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(Sizes.IconRow),
            )
        }
    }
}

/** 这一组（自身或它的某个子分类）是不是当前选中的。 */
internal fun CategoryNode.owns(cateId: Int): Boolean =
    id == cateId || subs.any { it.id == cateId }
