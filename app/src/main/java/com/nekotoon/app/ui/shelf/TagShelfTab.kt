package com.nekotoon.app.ui.shelf

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.nekotoon.app.data.db.FavoriteTagEntity
import com.nekotoon.app.data.db.FavoriteTagGroupEntity
import com.nekotoon.app.data.repo.TagDrawer
import com.nekotoon.app.data.repo.buildTagDrawers
import com.nekotoon.app.ui.common.AppTextButton
import com.nekotoon.app.ui.common.EmptyBox
import com.nekotoon.app.ui.common.GroupNameDialog
import com.nekotoon.app.ui.common.IconButtonSurface
import com.nekotoon.app.ui.common.LocalBottomBarOverlap
import com.nekotoon.app.ui.common.TagChip
import com.nekotoon.app.ui.common.TonalButton
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing

/**
 * 书架「标签」列：全局收藏的标签，按用户自建的分组收成可收起的面板。
 *
 * - 点一颗标签 = 用这个标签去搜（与详情页点标签同一条路径）
 * - 长按标签 = 移入分组 / 取消收藏
 * - 分组标题行点一下收起 / 展开；行尾 ⋮ 重命名 / 解散
 *
 * 标签用与详情页**同一颗** `TagChip` 平铺，分组本身是一张卡片底。
 * 「未分组」是默认分组，恒存在 —— 没归组的标签总要有地方落。
 *
 * ⚠️ 展开 / 收起状态**只在本次会话里记**（`rememberSaveable`），不落盘。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagShelfTab(
    tags: List<FavoriteTagEntity>,
    groups: List<FavoriteTagGroupEntity>,
    onSearch: (String) -> Unit,
    onRemove: (String) -> Unit,
    onAssign: (tag: String, groupId: Long?, newGroupName: String?) -> Unit,
    onCreateGroup: (String) -> Unit,
    onRenameGroup: (Long, String) -> Unit,
    onDeleteGroup: (Long) -> Unit,
    /** 与「收藏」列同步键同一个入口（探云端 / 覆盖确认 / 上传）。 */
    onBackup: () -> Unit,
    backupBusy: Boolean,
    modifier: Modifier = Modifier,
) {
    if (tags.isEmpty()) {
        EmptyBox(
            icon = Icons.Outlined.Sell,
            title = "还没有收藏标签",
            description = "在作品详情页点「收藏标签」，勾选想找回的画师名等标签。",
            modifier = modifier.fillMaxSize(),
        )
        return
    }

    val drawers = remember(tags, groups) { buildTagDrawers(tags, groups) }
    // 记「收起了哪些」，默认全展开。分组 id 稳定，重命名不影响。
    var collapsed by rememberSaveable { mutableStateOf(listOf<Long>()) }
    var assignTarget by remember { mutableStateOf<FavoriteTagEntity?>(null) }
    var creatingGroup by remember { mutableStateOf(false) }
    var renamingGroup by remember { mutableStateOf<FavoriteTagGroupEntity?>(null) }
    var deletingGroup by remember { mutableStateOf<FavoriteTagGroupEntity?>(null) }

    Column(modifier.fillMaxSize()) {
        // 与其余列的工具条同高同位（那里是 ListToolbar，会随列切换出现 / 消失）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = Spacing.sm, start = Spacing.lg, end = Spacing.lg)
                .height(Sizes.ToolbarHeight),
            // 两枚图标键之间**不加额外间距** —— 它们各自带 48dp 的触达槽，
            // 视觉上已经有 16dp，和 `ListToolbar` 右侧那几枚键同一档。
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "共 ${tags.size} 个标签",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButtonSurface(
                icon = Icons.Filled.CloudSync,
                contentDescription = "备份到 WebDAV",
                onClick = onBackup,
                busy = backupBusy,
            )
            IconButtonSurface(
                icon = Icons.Outlined.CreateNewFolder,
                contentDescription = "新建标签分组",
                onClick = { creatingGroup = true },
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = Spacing.lg,
                top = Spacing.sm,
                end = Spacing.lg,
                bottom = Spacing.lg + LocalBottomBarOverlap.current,
            ),
            verticalArrangement = Arrangement.spacedBy(Spacing.lg),
        ) {
            items(drawers, key = { it.key }) { drawer ->
                TagGroupPanel(
                    drawer = drawer,
                    collapsed = drawer.key in collapsed,
                    onToggle = {
                        collapsed = if (drawer.key in collapsed) {
                            collapsed - drawer.key
                        } else {
                            collapsed + drawer.key
                        }
                    },
                    onSearch = onSearch,
                    onRemove = onRemove,
                    onAssign = { assignTarget = it },
                    onRename = drawer.groupId?.let { id ->
                        { renamingGroup = groups.firstOrNull { it.id == id } }
                    },
                    onDelete = drawer.groupId?.let { id ->
                        { deletingGroup = groups.firstOrNull { it.id == id } }
                    },
                )
            }
        }
    }

    assignTarget?.let { tag ->
        TagGroupPickerSheet(
            title = "移入分组",
            hint = "「${tag.name}」只属于一个分组。",
            initialGroupId = tag.groupId?.takeIf { id -> groups.any { it.id == id } },
            groups = groups,
            ungroupedCount = tags.count { it.groupId == null || groups.none { g -> g.id == it.groupId } },
            countOf = { id -> tags.count { it.groupId == id } },
            onDismiss = { assignTarget = null },
            onConfirm = { groupId, newGroupName ->
                onAssign(tag.name, groupId, newGroupName)
                assignTarget = null
            },
        )
    }

    if (creatingGroup) {
        GroupNameDialog(
            title = "新建分组",
            existing = groups.map { it.name },
            onConfirm = { name ->
                onCreateGroup(name)
                creatingGroup = false
            },
            onDismiss = { creatingGroup = false },
        )
    }

    renamingGroup?.let { group ->
        GroupNameDialog(
            title = "重命名分组",
            existing = groups.map { it.name } - group.name,
            initial = group.name,
            onConfirm = { name ->
                onRenameGroup(group.id, name)
                renamingGroup = null
            },
            onDismiss = { renamingGroup = null },
        )
    }

    deletingGroup?.let { group ->
        val count = tags.count { it.groupId == group.id }
        AlertDialog(
            onDismissRequest = { deletingGroup = null },
            title = { Text("解散「${group.name}」？") },
            text = {
                Text(
                    "这个分组里的 $count 个标签会退回「未分组」。标签本身和收藏都保留。",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TonalButton(
                    onClick = {
                        onDeleteGroup(group.id)
                        deletingGroup = null
                    },
                ) { Text("解散分组") }
            },
            dismissButton = {
                AppTextButton(onClick = { deletingGroup = null }) { Text("取消") }
            },
        )
    }
}

/**
 * 一个分组面板：卡片底 + 标题行 + 展开时的标签云。
 *
 * 底取 `surfaceContainerLow`（内容卡那一档）—— 标题与标签因此共享同一块背景，
 * 不再是「一条轻标题压着一排重药丸」。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagGroupPanel(
    drawer: TagDrawer,
    collapsed: Boolean,
    onToggle: () -> Unit,
    onSearch: (String) -> Unit,
    onRemove: (String) -> Unit,
    onAssign: (FavoriteTagEntity) -> Unit,
    onRename: (() -> Unit)?,
    onDelete: (() -> Unit)?,
) {
    val expanded = !collapsed

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = AppShapes.Card,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // 高度跟着收起 / 展开变，走容器高度那一档弹簧（同阅读设置弹层切段）
                .animateContentSize(Motion.settleSize),
        ) {
            TagGroupHeader(
                name = drawer.name,
                count = drawer.tags.size,
                expanded = expanded,
                onToggle = onToggle,
                onRename = onRename,
                onDelete = onDelete,
            )

            if (expanded) {
                if (drawer.tags.isEmpty()) {
                    Text(
                        text = "还没有标签",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(
                            start = Spacing.lg,
                            end = Spacing.lg,
                            bottom = Spacing.lg,
                        ),
                    )
                } else {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.lg),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                    ) {
                        drawer.tags.forEach { tag ->
                            ShelfTagChip(
                                tag = tag,
                                onSearch = onSearch,
                                onAssign = onAssign,
                                onRemove = onRemove,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 标签云里的一颗：点一下搜索；长按弹出「移入分组 / 取消收藏」。 */
@Composable
private fun ShelfTagChip(
    tag: FavoriteTagEntity,
    onSearch: (String) -> Unit,
    onAssign: (FavoriteTagEntity) -> Unit,
    onRemove: (String) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }

    Box {
        TagChip(
            text = tag.name,
            onClick = { onSearch(tag.name) },
            onLongClick = { menuOpen = true },
            onLongClickLabel = "标签操作",
        )
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text("移入分组") },
                onClick = {
                    menuOpen = false
                    onAssign(tag)
                },
            )
            DropdownMenuItem(
                text = { Text("取消收藏") },
                onClick = {
                    menuOpen = false
                    onRemove(tag.name)
                },
            )
        }
    }
}

/** 分组标题：整行点一下收起 / 展开；分组自己的重命名 / 解散收在行尾的 ⋮ 里。 */
@Composable
private fun TagGroupHeader(
    name: String,
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    onRename: (() -> Unit)?,
    onDelete: (() -> Unit)?,
) {
    var menuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Sizes.TouchTarget)
            .clickable(onClick = onToggle)
            .padding(start = Spacing.lg, end = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "$count 个",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = Spacing.sm),
        )
        if (onRename != null || onDelete != null) {
            Box {
                IconButtonSurface(
                    icon = Icons.Filled.MoreVert,
                    contentDescription = "分组操作",
                    onClick = { menuOpen = true },
                )
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    if (onRename != null) {
                        DropdownMenuItem(
                            text = { Text("重命名分组") },
                            onClick = {
                                menuOpen = false
                                onRename()
                            },
                        )
                    }
                    if (onDelete != null) {
                        DropdownMenuItem(
                            text = { Text("解散分组") },
                            onClick = {
                                menuOpen = false
                                onDelete()
                            },
                        )
                    }
                }
            }
        }
        Icon(
            imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = Spacing.xs).size(Sizes.IconRow),
        )
    }
}
