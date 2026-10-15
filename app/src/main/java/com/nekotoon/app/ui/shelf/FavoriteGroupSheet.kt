package com.nekotoon.app.ui.shelf

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.nekotoon.app.data.repo.FavoriteGroupItem
import com.nekotoon.app.data.repo.GroupFilter
import com.nekotoon.app.ui.common.sheetAlign
import com.nekotoon.app.ui.common.GROUP_SEARCH_THRESHOLD
import com.nekotoon.app.ui.common.GroupCard
import com.nekotoon.app.ui.common.GroupNameDialog
import com.nekotoon.app.ui.common.GroupScroll
import com.nekotoon.app.ui.common.GroupSearchField
import com.nekotoon.app.ui.common.GroupSelectRow
import com.nekotoon.app.ui.common.GroupSheetBody
import com.nekotoon.app.ui.common.GroupSheetDivider
import com.nekotoon.app.ui.common.GroupSheetEmpty
import com.nekotoon.app.ui.common.GroupSheetTitle
import com.nekotoon.app.ui.common.NewGroupRow

/**
 * 「找分组」弹层。书架顶部那个筛选 chip 打开的，**不是**换分组的常规路径。
 *
 * ```
 * ┌────────────────────────────────────┐
 * │ 收藏分组                            │
 * ├────────────────────────────────────┤
 * │ [⌕ 搜索分组]                        │
 * │ ╭────────────────────────────────╮ │
 * │ │ 全部                    12   ✓ │ │
 * │ │ ────────────────────────────── │ │
 * │ │ 未分组                   3     │ │
 * │ │ ────────────────────────────── │ │
 * │ │ 本子                     5 ✓ ⋯│ │
 * │ │ ────────────────────────────── │ │
 * │ │ 待读                     3   ⋯│ │
 * │ │ ────────────────────────────── │ │
 * │ │ ＋ 新建分组                     │ │
 * │ ╰────────────────────────────────╯ │
 * └────────────────────────────────────┘
 * ```
 *
 * ## 它存在的理由只有一个：**分组多到条里扫不完**
 *
 * 顶部那条常驻胶囊条是 O(n) 的 —— 三五个分组一步就切完，三十个就得横着滚七屏。
 * 所以这里提供的是**打字定位**：搜索框 + 一条纵向扫描路径。
 * 顺带把低频的管理动作（新建 / 重命名 / 删除）也收在这儿，条上就不用再占固定宽度。
 *
 * 因此这里**没有**「选中」以外的任何按钮 —— 点一行 = 筛到那个取值并关闭，
 * 同 `RankingBoardSheet` 的读法。
 *
 * ⚠️ 前两行（「全部」「未分组」）是**合成的取值**，不是真的分组：它们没有 id，
 * 不给 `⋯` 管理菜单，搜索时也一并藏起来（它们不是可以搜出来的分组名）。
 *
 * ## 行装进卡片
 *
 * ⚠️ 行**必须**装进 [GroupCard]。第一版把行裸铺在弹层底色上，文字飘着像没写完的
 * HTML 列表 —— `SettingsCard` 的 KDoc 早就记过这个坑，只是当时没意识到它也适用于弹层。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavoriteGroupSheet(
    groups: List<FavoriteGroupItem>,
    selected: GroupFilter,
    onDismiss: () -> Unit,
    onSelect: (GroupFilter) -> Unit,
    onCreate: (String) -> Unit,
    onRename: (Long, String) -> Unit,
    onDelete: (Long) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    // 前两行恒为「全部」「未分组」（见 buildGroupItems），它们不参与搜索，也没有管理入口
    val syntheticItems = remember(groups) { groups.filter { it.id == null } }
    val userGroups = remember(groups) { groups.filter { it.id != null } }

    var query by remember { mutableStateOf("") }
    var naming by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<FavoriteGroupItem?>(null) }
    var deleting by remember { mutableStateOf<FavoriteGroupItem?>(null) }

    val visible = if (query.isBlank()) {
        userGroups
    } else {
        userGroups.filter { it.name.contains(query.trim(), ignoreCase = true) }
    }

    // 查重按**全量**算。重命名时把分组自己原来的名字排掉，否则「不改名直接确定」会被判重。
    val selfName = renaming?.name
    val existingNames = userGroups.map { it.name }.filter { it != selfName }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.sheetAlign(),
        sheetState = sheetState,
    ) {
        Column(Modifier.fillMaxWidth()) {
            GroupSheetTitle("收藏分组")
            GroupSheetDivider()

            GroupSheetBody {
                GroupSearchField(
                    query = query,
                    onQueryChange = { query = it },
                    show = userGroups.size >= GROUP_SEARCH_THRESHOLD,
                )

                GroupScroll {
                    GroupCard {
                        // 搜索时藏起合成的两行 —— 它们是取值不是用户分组，不该出现在搜索结果里
                        if (query.isBlank()) {
                            syntheticItems.forEach { item ->
                                GroupSelectRow(
                                    label = item.name,
                                    count = item.count,
                                    selected = item.filter == selected,
                                    onClick = { onSelect(item.filter) },
                                )
                            }
                        }

                        visible.forEach { item ->
                            GroupSelectRow(
                                label = item.name,
                                count = item.count,
                                selected = item.filter == selected,
                                onClick = { onSelect(item.filter) },
                                trailing = {
                                    ManageMenu(
                                        name = item.name,
                                        onRename = { renaming = item },
                                        onDelete = { deleting = item },
                                    )
                                },
                            )
                        }

                        NewGroupRow(
                            draftName = query.takeIf { it.isNotBlank() },
                            onClick = { naming = true },
                        )
                    }

                    if (query.isNotBlank() && visible.isEmpty()) {
                        GroupSheetEmpty("没有匹配的分组")
                    }
                }
            }
        }
    }

    if (naming) {
        GroupNameDialog(
            title = "新建分组",
            existing = userGroups.map { it.name },
            initial = query.trim(),
            onConfirm = { name ->
                onCreate(name)
                naming = false
                query = ""
            },
            onDismiss = { naming = false },
        )
    }

    renaming?.let { item ->
        GroupNameDialog(
            title = "重命名分组",
            existing = existingNames,
            initial = item.name,
            onConfirm = { name ->
                onRename(item.id!!, name)
                renaming = null
            },
            onDismiss = { renaming = null },
        )
    }

    deleting?.let { item ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("删除分组「${item.name}」？") },
            text = {
                Text(
                    "只是解散这个分组，里面的 ${item.count} 本作品不会取消收藏，" +
                        "只是不再属于任何分组。",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDelete(item.id!!)
                        deleting = null
                    },
                ) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } },
        )
    }
}

/**
 * 行尾的 `⋯` 菜单。
 *
 * ⚠️ 菜单必须**贴着**触发它的那一行弹出，所以每行各包一层 `Box` 当锚点 ——
 * 整张卡片共用一个锚点的话，几十行时菜单会飘在离手指很远的地方。
 *
 * 用 `DropdownMenu`（全 App 第一个）而不是再套一层「你选了哪个分组」的对话框：
 * 两个动作而已，套对话框等于要点三次。
 */
@Composable
private fun ManageMenu(
    name: String,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { menuOpen = true }) {
            Icon(
                imageVector = Icons.Filled.MoreVert,
                contentDescription = "管理「$name」",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text("重命名") },
                onClick = {
                    menuOpen = false
                    onRename()
                },
            )
            DropdownMenuItem(
                text = { Text("删除") },
                onClick = {
                    menuOpen = false
                    onDelete()
                },
                colors = MenuDefaults.itemColors(textColor = MaterialTheme.colorScheme.error),
            )
        }
    }
}
