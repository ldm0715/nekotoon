package com.nekotoon.app.ui.shelf

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import com.nekotoon.app.data.db.FavoriteTagEntity
import com.nekotoon.app.data.db.FavoriteTagGroupEntity
import com.nekotoon.app.data.repo.TagDrawer
import com.nekotoon.app.data.repo.buildTagDrawers
import com.nekotoon.app.ui.common.AppDialog
import com.nekotoon.app.ui.common.AppDropdownDivider
import com.nekotoon.app.ui.common.AppDropdownMenu
import com.nekotoon.app.ui.common.AppDropdownMenuItem
import com.nekotoon.app.ui.common.AppTextButton
import com.nekotoon.app.ui.common.EmptyBox
import com.nekotoon.app.ui.common.GroupNameDialog
import com.nekotoon.app.ui.common.IconButtonSurface
import com.nekotoon.app.ui.common.LocalActiveTab
import com.nekotoon.app.ui.common.LocalBottomBarOverlap
import com.nekotoon.app.ui.common.SecondaryButton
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
 * - 分组标题行点一下收起 / 展开；行尾 ⋮ 重命名 / 添加标签 / 删除标签 / 解散
 *
 * ## 手动添加标签
 *
 * 标签本来只能从详情页的作品标签里收藏。⋮ 里的「添加标签」是兜底：作品标签之外的词
 * （比如自己起的搜索词）也能直接放进这个分组。没有标签时，空态里也留了同一入口。
 *
 * ## 批量删除标签
 *
 * ⋮ 里的「删除标签」进入编辑态：该组标签开始抖动、点按变成勾选，标题行出现
 * 「删除 / 取消」。删除前有确认框，只删「收藏标签」这一份，不动作品收藏。
 * 编辑态只作用于一个分组；其余分组压暗、不响应点按。
 *
 * 标签用与详情页**同一颗** `TagChip` 平铺，分组本身是一张卡片底。
 * 「未分组」是默认分组，恒存在 —— 没归组的标签总要有地方落。
 *
 * ⚠️ 展开 / 收起状态**只在本次会话里记**（`rememberSaveable`），不落盘。
 */

/** 编辑态下标签的抖动角度。 */
private const val TAG_JIGGLE_DEGREES = 1.2f

/** 编辑别的分组时，其余分组整块压暗。 */
private const val DIMMED_ALPHA = 0.45f

/** 未选中任何标签时，垃圾桶置灰（`IconButtonSurface` 自己不改颜色）。 */
private const val DISABLED_BUTTON_ALPHA = 0.38f

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagShelfTab(
    tags: List<FavoriteTagEntity>,
    groups: List<FavoriteTagGroupEntity>,
    /** 这一列当前是否可见；返回键只在可见时接管。 */
    active: Boolean,
    onSearch: (String) -> Unit,
    onRemove: (String) -> Unit,
    /** 批量删除标签（只删「收藏标签」，不动作品收藏）。 */
    onRemoveTags: (List<String>) -> Unit,
    onAssign: (tag: String, groupId: Long?, newGroupName: String?) -> Unit,
    /** 手动把标签加进某个分组（分组菜单的兜底入口）。 */
    onAddTag: (tag: String, groupId: Long?) -> Unit,
    onCreateGroup: (String) -> Unit,
    onRenameGroup: (Long, String) -> Unit,
    onDeleteGroup: (Long) -> Unit,
    /** 与「收藏」列同步键同一个入口（探云端 / 覆盖确认 / 上传）。 */
    onBackup: () -> Unit,
    backupBusy: Boolean,
    modifier: Modifier = Modifier,
) {
    val drawers = remember(tags, groups) { buildTagDrawers(tags, groups) }
    // 记「收起了哪些」，默认全展开。分组 id 稳定，重命名不影响。
    var collapsed by rememberSaveable { mutableStateOf(listOf<Long>()) }
    var assignTarget by remember { mutableStateOf<FavoriteTagEntity?>(null) }
    var creatingGroup by remember { mutableStateOf(false) }
    var renamingGroup by remember { mutableStateOf<FavoriteTagGroupEntity?>(null) }
    var deletingGroup by remember { mutableStateOf<FavoriteTagGroupEntity?>(null) }
    /** 正在批量编辑的分组 key；`null` = 普通态。 */
    var editingKey by remember { mutableStateOf<Long?>(null) }
    var selectedTags by remember { mutableStateOf(emptySet<String>()) }
    /** 待确认删除的标签快照（弹框开着时列表可能变）。 */
    var pendingTagDelete by remember { mutableStateOf<List<String>?>(null) }
    /** 正在往哪个分组手动添加标签；`null` = 没有开弹层。 */
    var addingTagTo by remember { mutableStateOf<TagDrawer?>(null) }

    fun exitEdit() {
        editingKey = null
        selectedTags = emptySet()
    }

    fun startEdit(drawer: TagDrawer) {
        editingKey = drawer.key
        selectedTags = emptySet()
        // 编辑态必须看得见标签
        collapsed = collapsed - drawer.key
    }

    fun toggleTag(name: String) {
        selectedTags = if (name in selectedTags) selectedTags - name else selectedTags + name
    }

    // 返回键退出编辑，而不是切走整页。⚠️ 内层四列全部常驻组合，必须看 `active`。
    BackHandler(enabled = LocalActiveTab.current && active && editingKey != null) {
        exitEdit()
    }
    // 离开这一列就退出编辑，免得下次进来还停在一个看不见的编辑态
    LaunchedEffect(active) { if (!active) exitEdit() }
    // 分组被外部改掉（同步 / 删除）时，别留着一个指向不存在分组的编辑态
    LaunchedEffect(drawers) {
        if (editingKey != null && drawers.none { it.key == editingKey }) exitEdit()
    }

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

        if (tags.isEmpty() && groups.isEmpty()) {
            EmptyBox(
                icon = Icons.Outlined.Sell,
                title = "还没有收藏标签",
                description = "在作品详情页收藏标签，或在这里手动添加一个。",
                action = {
                    SecondaryButton(onClick = { addingTagTo = drawers.last() }) {
                        Text("手动添加")
                    }
                },
                modifier = Modifier.weight(1f),
            )
        } else {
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
                    val editing = editingKey == drawer.key
                    val dimmed = editingKey != null && !editing
                    TagGroupPanel(
                        drawer = drawer,
                        collapsed = drawer.key in collapsed,
                        editing = editing,
                        selected = selectedTags,
                        dimmed = dimmed,
                        onToggle = {
                            if (editingKey == null) {
                                collapsed = if (drawer.key in collapsed) {
                                    collapsed - drawer.key
                                } else {
                                    collapsed + drawer.key
                                }
                            }
                        },
                        onTagClick = { tag ->
                            when {
                                editing -> toggleTag(tag.name)
                                editingKey == null -> onSearch(tag.name)
                            }
                        },
                        onAssign = { assignTarget = it },
                        onRemove = onRemove,
                        onAddTag = if (!dimmed) ({ addingTagTo = drawer }) else null,
                        onBatchDelete = if (!dimmed && drawer.tags.isNotEmpty()) {
                            { startEdit(drawer) }
                        } else {
                            null
                        },
                        onCancelEdit = ::exitEdit,
                        onDeleteSelected = {
                            if (selectedTags.isNotEmpty()) {
                                pendingTagDelete = selectedTags.sorted()
                            }
                        },
                        onRename = if (dimmed) null else drawer.groupId?.let { id ->
                            { renamingGroup = groups.firstOrNull { it.id == id } }
                        },
                        onDelete = if (dimmed) null else drawer.groupId?.let { id ->
                            { deletingGroup = groups.firstOrNull { it.id == id } }
                        },
                    )
                }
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
        AppDialog(
            onDismissRequest = { deletingGroup = null },
            title = "解散「${group.name}」？",
            confirmText = "解散分组",
            destructive = true,
            onConfirm = {
                onDeleteGroup(group.id)
                deletingGroup = null
            },
            dismissText = "取消",
            onDismiss = { deletingGroup = null },
        ) {
            Text(
                text = "分组里的 $count 个标签会退回「未分组」，收藏保留。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    pendingTagDelete?.let { names ->
        val preview = names.take(4).joinToString("、")
        val suffix = if (names.size > 4) " 等 ${names.size} 个" else ""
        AppDialog(
            onDismissRequest = { pendingTagDelete = null },
            title = "删除这 ${names.size} 个标签？",
            confirmText = "删除",
            destructive = true,
            onConfirm = {
                onRemoveTags(names)
                pendingTagDelete = null
                exitEdit()
            },
            dismissText = "取消",
            onDismiss = { pendingTagDelete = null },
        ) {
            Text(
                text = "将从收藏标签移除：$preview$suffix，作品本身不受影响。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    addingTagTo?.let { drawer ->
        val inGroup = drawer.tags.mapTo(HashSet()) { it.name }
        TagNameDialog(
            title = "添加标签到「${drawer.name}」",
            existingInGroup = inGroup,
            existingElsewhere = tags.mapTo(HashSet()) { it.name } - inGroup,
            onConfirm = { name ->
                onAddTag(name, drawer.groupId)
                addingTagTo = null
            },
            onDismiss = { addingTagTo = null },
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
    editing: Boolean,
    selected: Set<String>,
    dimmed: Boolean,
    onToggle: () -> Unit,
    onTagClick: (FavoriteTagEntity) -> Unit,
    onAssign: (FavoriteTagEntity) -> Unit,
    onRemove: (String) -> Unit,
    onAddTag: (() -> Unit)?,
    onBatchDelete: (() -> Unit)?,
    onCancelEdit: () -> Unit,
    onDeleteSelected: () -> Unit,
    onRename: (() -> Unit)?,
    onDelete: (() -> Unit)?,
) {
    val expanded = !collapsed
    // 一条时间轴驱动这一组的全部标签；chip 在绘制期读它，不触发重组
    val jiggle = if (editing) rememberTagJiggle() else null

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (dimmed) DIMMED_ALPHA else 1f),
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
                editing = editing,
                selectedCount = selected.size,
                onToggle = onToggle,
                onCancelEdit = onCancelEdit,
                onDeleteSelected = onDeleteSelected,
                onAddTag = onAddTag,
                onBatchDelete = onBatchDelete,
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
                        drawer.tags.forEachIndexed { index, tag ->
                            ShelfTagChip(
                                tag = tag,
                                editing = editing,
                                selected = editing && tag.name in selected,
                                jiggle = jiggle,
                                // 相邻两颗反向摆，避免整块像一块板在动
                                jiggleSign = if (index % 2 == 0) 1f else -1f,
                                onClick = { onTagClick(tag) },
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

/** 编辑态的抖动：一条无限往返，chip 自己在绘制期读它。 */
@Composable
private fun rememberTagJiggle(): State<Float> {
    val transition = rememberInfiniteTransition(label = "tag-jiggle")
    return transition.animateFloat(
        initialValue = -TAG_JIGGLE_DEGREES,
        targetValue = TAG_JIGGLE_DEGREES,
        animationSpec = infiniteRepeatable(
            animation = tween(Motion.Duration.Fast, easing = Motion.Easing.Standard),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "tag-jiggle-angle",
    )
}

/** 标签云里的一颗：点一下搜索；长按弹出「移入分组 / 取消收藏」。编辑态下点按 = 勾选。 */
@Composable
private fun ShelfTagChip(
    tag: FavoriteTagEntity,
    editing: Boolean,
    selected: Boolean,
    jiggle: State<Float>?,
    jiggleSign: Float,
    onClick: () -> Unit,
    onAssign: (FavoriteTagEntity) -> Unit,
    onRemove: (String) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val jiggleModifier = if (jiggle != null) {
        Modifier.graphicsLayer { rotationZ = jiggle.value * jiggleSign }
    } else {
        Modifier
    }

    Box {
        TagChip(
            text = tag.name,
            onClick = onClick,
            modifier = jiggleModifier,
            selected = selected,
            // 编辑态不给长按菜单：点按就是勾选
            onLongClick = if (editing) null else ({ menuOpen = true }),
            onLongClickLabel = if (editing) null else "标签操作",
        )
        if (!editing) {
            AppDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                AppDropdownMenuItem(
                    label = "移入分组",
                    onClick = {
                        menuOpen = false
                        onAssign(tag)
                    },
                )
                AppDropdownDivider()
                AppDropdownMenuItem(
                    label = "取消收藏",
                    destructive = true,
                    onClick = {
                        menuOpen = false
                        onRemove(tag.name)
                    },
                )
            }
        }
    }
}

/** 分组标题：整行点一下收起 / 展开；分组自己的操作收在行尾的 ⋮ 里。 */
@Composable
private fun TagGroupHeader(
    name: String,
    count: Int,
    expanded: Boolean,
    editing: Boolean,
    selectedCount: Int,
    onToggle: () -> Unit,
    onCancelEdit: () -> Unit,
    onDeleteSelected: () -> Unit,
    onAddTag: (() -> Unit)?,
    onBatchDelete: (() -> Unit)?,
    onRename: (() -> Unit)?,
    onDelete: (() -> Unit)?,
) {
    var menuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Sizes.TouchTarget)
            .then(
                if (editing) Modifier else Modifier.clickable(onClick = onToggle),
            )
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
        if (editing) {
            Text(
                text = "已选 $selectedCount",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = Spacing.sm),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                // 两枚图标键各自带 48dp 触达槽，并排时可见的 32dp 圆之间会空出 16dp；
                // 负间距收成 8dp，可见圆之间才和普通元素间距一致。重叠的是槽位的空白边，
                // 不是可见圆本身。
                horizontalArrangement = Arrangement.spacedBy(-Spacing.sm),
            ) {
                IconButtonSurface(
                    icon = Icons.Outlined.DeleteOutline,
                    contentDescription = if (selectedCount > 0) {
                        "删除所选的 $selectedCount 个标签"
                    } else {
                        "删除所选标签"
                    },
                    onClick = onDeleteSelected,
                    enabled = selectedCount > 0,
                    modifier = Modifier.alpha(if (selectedCount > 0) 1f else DISABLED_BUTTON_ALPHA),
                )
                IconButtonSurface(
                    icon = Icons.Filled.Close,
                    contentDescription = "退出标签编辑",
                    onClick = onCancelEdit,
                )
            }
        } else {
            Text(
                text = "$count 个",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = Spacing.sm),
            )
            if (onAddTag != null || onRename != null || onDelete != null || onBatchDelete != null) {
                Box {
                    IconButtonSurface(
                        icon = Icons.Filled.MoreVert,
                        contentDescription = "分组操作",
                        onClick = { menuOpen = true },
                    )
                    AppDropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        alignEnd = true,
                    ) {
                        var hasItem = false
                        if (onAddTag != null) {
                            if (hasItem) AppDropdownDivider()
                            hasItem = true
                            AppDropdownMenuItem(
                                label = "添加标签",
                                onClick = {
                                    menuOpen = false
                                    onAddTag()
                                },
                            )
                        }
                        if (onRename != null) {
                            if (hasItem) AppDropdownDivider()
                            hasItem = true
                            AppDropdownMenuItem(
                                label = "重命名分组",
                                onClick = {
                                    menuOpen = false
                                    onRename()
                                },
                            )
                        }
                        if (onBatchDelete != null) {
                            if (hasItem) AppDropdownDivider()
                            hasItem = true
                            AppDropdownMenuItem(
                                label = "删除标签",
                                onClick = {
                                    menuOpen = false
                                    onBatchDelete()
                                },
                            )
                        }
                        if (onDelete != null) {
                            if (hasItem) AppDropdownDivider()
                            hasItem = true
                            AppDropdownMenuItem(
                                label = "解散分组",
                                destructive = true,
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
}
