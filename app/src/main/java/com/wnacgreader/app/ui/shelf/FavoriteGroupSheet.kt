package com.wnacgreader.app.ui.shelf

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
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
import com.wnacgreader.app.data.repo.FavoriteGroupItem
import com.wnacgreader.app.ui.common.GROUP_SEARCH_THRESHOLD
import com.wnacgreader.app.ui.common.GroupChip
import com.wnacgreader.app.ui.common.GroupNameDialog
import com.wnacgreader.app.ui.common.GroupScroll
import com.wnacgreader.app.ui.common.GroupSearchField
import com.wnacgreader.app.ui.common.GroupSheetBody
import com.wnacgreader.app.ui.common.GroupSheetDivider
import com.wnacgreader.app.ui.common.GroupSheetEmpty
import com.wnacgreader.app.ui.common.GroupSheetTitle
import com.wnacgreader.app.ui.common.NewGroupChip
import com.wnacgreader.app.ui.theme.Spacing

/**
 * 分组筛选 + 管理弹层。书架「收藏」tab 左上角那个按钮点开。
 *
 * ```
 * ┌────────────────────────────────────┐
 * │ 收藏分组                            │
 * ├────────────────────────────────────┤
 * │ [ 默认 12 ✓] [ 本子 5 ] [ 待读 3 ]   │
 * │ [ 空分组 ] [ ＋ 新建分组 ]           │
 * └────────────────────────────────────┘
 * ```
 *
 * ## 交互
 *
 * **点胶囊 = 筛到那个分组并关闭**（同 `RankingBoardSheet` 的「选中即关闭」）。
 * **长按用户胶囊 = 重命名 / 删除菜单**；「默认」和「新建」长按没有反应。
 *
 * 长按是照 `SearchHistoryBlock` 的惯例来的（那边是「点重搜、长按删单条」）：
 * 弹层里就只有一排干净的胶囊。给每个胶囊尾巴挂个 `⋯` 会让它宽一截，
 * 而且紧挨着「点一下 = 选中」的触达区，手指一偏就从筛选变成管理。
 *
 * ## 为什么「默认」也在胶囊堆里
 *
 * 它在这里是**筛选项**（= 不筛），和其他胶囊是同一个动作，所以长得一样。
 * 差别只在于它没有可管理的东西 —— 于是它长按弹不出菜单，也不用传 `onLongClick`。
 * （多选弹层里的「默认」是另一回事，那边它当不成选项，见 `FavoriteGroupPickerSheet`。）
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FavoriteGroupSheet(
    groups: List<FavoriteGroupItem>,
    selectedId: Long?,
    onDismiss: () -> Unit,
    onSelect: (Long?) -> Unit,
    onCreate: (String) -> Unit,
    onRename: (Long, String) -> Unit,
    onDelete: (Long) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    // groups[0] 恒为「默认」（见 buildGroupItems），它不参与搜索，也没有管理入口
    val defaultItem = groups.firstOrNull { it.id == null }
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

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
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
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        // 搜索时藏起「默认」—— 它不是用户分组，不该出现在搜索结果里
                        if (query.isBlank() && defaultItem != null) {
                            GroupChip(
                                label = defaultItem.name,
                                count = defaultItem.count,
                                selected = selectedId == null,
                                onClick = { onSelect(null) },
                            )
                        }

                        visible.forEach { item ->
                            ManageableGroupChip(
                                item = item,
                                selected = item.id == selectedId,
                                onClick = { onSelect(item.id) },
                                onRename = { renaming = item },
                                onDelete = { deleting = item },
                            )
                        }

                        NewGroupChip(draftName = query.takeIf { it.isNotBlank() }) { naming = true }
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
                        "它们仍然留在「默认」里。",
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
 * 一个用户分组胶囊 + 它的长按菜单。
 *
 * ⚠️ 菜单必须**贴着**触发它的那个胶囊弹出，所以每个胶囊各包一层 `Box` 当锚点。
 * 整堆共用一个锚点的话，20 个胶囊时菜单会飘在离手指很远的地方。
 *
 * 菜单用 `DropdownMenu`（全 App 第一个）而不是弹一个 `AlertDialog` 选操作：
 * 「重命名 / 删除」两个动作再套一层「你选了哪个分组」的对话框，等于要点三次。
 */
@Composable
private fun ManageableGroupChip(
    item: FavoriteGroupItem,
    selected: Boolean,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }

    Box {
        GroupChip(
            label = item.name,
            count = item.count,
            selected = selected,
            onClick = onClick,
            onLongClick = { menuOpen = true },
        )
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
            )
        }
    }
}
