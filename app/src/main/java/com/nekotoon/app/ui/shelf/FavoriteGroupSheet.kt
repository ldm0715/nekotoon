package com.nekotoon.app.ui.shelf

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import com.nekotoon.app.data.repo.FavoriteGroupItem
import com.nekotoon.app.data.repo.GroupFilter
import com.nekotoon.app.ui.common.AppDialog
import com.nekotoon.app.ui.common.AppDialogShell
import com.nekotoon.app.ui.common.AppDropdownDivider
import com.nekotoon.app.ui.common.AppDropdownMenu
import com.nekotoon.app.ui.common.AppDropdownMenuItem
import com.nekotoon.app.ui.common.GROUP_SEARCH_THRESHOLD
import com.nekotoon.app.ui.common.GroupNameDialog
import com.nekotoon.app.ui.common.GroupRowDivider
import com.nekotoon.app.ui.common.GroupSearchField
import com.nekotoon.app.ui.common.GroupSelectRow
import com.nekotoon.app.ui.common.NewGroupRow
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Spacing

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

    val listMaxHeight = (LocalConfiguration.current.screenHeightDp * 0.48f).dp

    AppDialogShell(onDismissRequest = onDismiss) {
        Text(
            text = "收藏分组",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )

        if (userGroups.size >= GROUP_SEARCH_THRESHOLD) {
            Spacer(Modifier.height(Spacing.md))
            GroupSearchField(
                query = query,
                onQueryChange = { query = it },
                show = true,
            )
        }

        Spacer(Modifier.height(Spacing.md))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = AppShapes.Card,
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = listMaxHeight)
                    .verticalScroll(rememberScrollState()),
            ) {
                var hasRows = false
                if (query.isBlank()) {
                    syntheticItems.forEach { item ->
                        if (hasRows) GroupRowDivider()
                        hasRows = true
                        GroupSelectRow(
                            label = item.name,
                            count = item.count,
                            selected = item.filter == selected,
                            onClick = { onSelect(item.filter) },
                        )
                    }
                }

                visible.forEach { item ->
                    if (hasRows) GroupRowDivider()
                    hasRows = true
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

                if (hasRows) GroupRowDivider()
                NewGroupRow(
                    draftName = query.takeIf { it.isNotBlank() },
                    onClick = { naming = true },
                )
            }
        }

        if (query.isNotBlank() && visible.isEmpty()) {
            Text(
                text = "没有匹配的分组",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Spacing.sm),
            )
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
        AppDialog(
            onDismissRequest = { deleting = null },
            title = "删除分组「${item.name}」？",
            confirmText = "删除",
            destructive = true,
            onConfirm = {
                onDelete(item.id!!)
                deleting = null
            },
            dismissText = "取消",
            onDismiss = { deleting = null },
        ) {
            Text(
                text = "仅解散分组，里面的 ${item.count} 本作品仍保留在收藏中。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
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
        AppDropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
            alignEnd = true,
        ) {
            AppDropdownMenuItem(
                label = "重命名",
                onClick = {
                    menuOpen = false
                    onRename()
                },
            )
            AppDropdownDivider()
            AppDropdownMenuItem(
                label = "删除",
                destructive = true,
                onClick = {
                    menuOpen = false
                    onDelete()
                },
            )
        }
    }
}
