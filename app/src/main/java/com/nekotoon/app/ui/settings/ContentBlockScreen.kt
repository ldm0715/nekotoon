package com.nekotoon.app.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nekotoon.app.data.api.dto.ContentBlocks
import com.nekotoon.app.data.repo.AccountState
import com.nekotoon.app.data.repo.BlockEdit
import com.nekotoon.app.ui.common.AccountLoginDialog
import com.nekotoon.app.ui.common.AppDialog
import com.nekotoon.app.ui.common.CompactOutlinedField
import com.nekotoon.app.ui.common.EmptyBox
import com.nekotoon.app.ui.common.ErrorBox
import com.nekotoon.app.ui.common.GroupSheetHint
import com.nekotoon.app.ui.common.LoadingBox
import com.nekotoon.app.ui.common.PrimaryButton
import com.nekotoon.app.ui.common.RowActionButton
import com.nekotoon.app.ui.common.SectionActionLink
import com.nekotoon.app.ui.common.SettingsCardPosition
import com.nekotoon.app.ui.common.SettingsContentCard
import com.nekotoon.app.ui.common.SettingsTopBar
import com.nekotoon.app.ui.common.TagChip
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.tabletLayout

internal enum class BlockKind(val title: String, val limit: Int) {
    UPLOADER("投稿者", ContentBlocks.MAX_UPLOADERS),
    TAG("标签", ContentBlocks.MAX_TAGS),
}

internal fun ContentBlocks.additions(kind: BlockKind, input: String): List<BlockEdit> =
    input.split(',', '，', '、', '\n', '\r').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        .mapNotNull { name ->
            when (kind) {
                BlockKind.UPLOADER -> if (uploaders.any { it.name.trim() == name }) null else BlockEdit.AddUploader(name)
                BlockKind.TAG -> if (name in tags) null else BlockEdit.AddTag(name)
            }
        }

internal fun blockGroupsFit(width: Dp, fontScale: Float): Boolean =
    width >= Sizes.BlockGroupMinWidth * 2 * fontScale.coerceAtLeast(1f) + Spacing.lg

private data class BlockItem(val label: String, val uid: Long? = null) {
    val id: String get() = uid?.toString() ?: label
    val removable: Boolean get() = uid == null || uid > 0
    fun removal(): BlockEdit = if (uid != null) BlockEdit.RemoveUploader(uid) else BlockEdit.RemoveTag(label)
}

@Composable
internal fun ContentBlockScreen(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val account by viewModel.account.collectAsStateWithLifecycle()
    val controller = viewModel.contentBlocks
    val state by controller.state.collectAsStateWithLifecycle()
    val uid = (account as? AccountState.LoggedIn)?.user?.uid
    var login by remember { mutableStateOf(false) }

    LaunchedEffect(uid, state.uid) {
        if (uid != null && uid == state.uid) controller.loadIfNeeded()
    }
    val rules = state.rules
    if (uid != null && uid == state.uid && rules != null) {
        key(uid) { ContentBlockList(rules, state, controller, onBack) }
        return
    }
    SettingsTopBar(onBack = onBack, title = SettingsSection.CONTENT_BLOCKS.title)
    val error = state.error
    when {
        account is AccountState.LoggedOut -> EmptyBox(
            icon = Icons.Outlined.Block,
            title = "登录后管理内容屏蔽",
            description = "按投稿者或标签屏蔽作品，设置与网页版同步。",
            action = { PrimaryButton(onClick = { login = true }) { Text("登录官方账号") } },
        )
        uid != null && uid == state.uid && error != null -> ErrorBox(error = error, onRetry = controller::refresh)
        else -> LoadingBox()
    }
    if (login) AccountLoginDialog(viewModel, onDismiss = { login = false })
}

@Composable
private fun ContentBlockList(
    rules: ContentBlocks,
    state: ContentBlockState,
    controller: ContentBlockController,
    onBack: () -> Unit,
) {
    var selecting by rememberSaveable { mutableStateOf<BlockKind?>(null) }
    var selected by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var adding by rememberSaveable { mutableStateOf<BlockKind?>(null) }
    var input by rememberSaveable { mutableStateOf("") }
    var confirming by rememberSaveable { mutableStateOf(false) }
    var uploaderInfo by remember { mutableStateOf<BlockItem?>(null) }
    var pendingBatch by rememberSaveable { mutableStateOf<Int?>(null) }
    val uploaders = rules.uploaders.map { BlockItem(it.displayName, it.uid) }
    val tags = rules.tags.map { BlockItem(it) }
    val chosen = when (selecting) {
        BlockKind.UPLOADER -> uploaders
        BlockKind.TAG -> tags
        null -> emptyList()
    }.filter { it.removable && it.id in selected }

    fun clearSelection() {
        selecting = null
        selected = arrayListOf()
        confirming = false
        controller.clearEditError()
    }

    fun send(edits: List<BlockEdit>) {
        if (state.busy || edits.isEmpty()) return
        pendingBatch = state.completedBatches + 1
        controller.submitBatch(edits)
    }

    LaunchedEffect(state.completedBatches, pendingBatch) {
        if (pendingBatch != state.completedBatches) return@LaunchedEffect
        pendingBatch = null
        confirming = false
        if (state.failedEdits.isEmpty()) {
            adding = null
            input = ""
            clearSelection()
        } else if (adding != null) {
            input = state.failedEdits.mapNotNull {
                when (it) {
                    is BlockEdit.AddTag -> it.tag
                    is BlockEdit.AddUploader -> it.name
                    else -> null
                }
            }.joinToString("，")
        } else {
            selected = ArrayList(chosen.map { it.id })
        }
    }

    BackHandler(enabled = selecting != null) { if (!state.busy) clearSelection() }
    SettingsTopBar(
        onBack = { if (selecting == null) onBack() else if (!state.busy) clearSelection() },
        title = SettingsSection.CONTENT_BLOCKS.title,
    ) {
        IconButton(onClick = controller::refresh, enabled = !state.busy && selecting == null) {
            Icon(Icons.Outlined.Refresh, contentDescription = "刷新屏蔽名单")
        }
    }

    @Composable
    fun Group(kind: BlockKind, modifier: Modifier = Modifier) {
        val items = if (kind == BlockKind.UPLOADER) uploaders else tags
        val active = selecting == kind
        BlockGroup(
            kind = kind,
            items = items,
            modifier = modifier,
            selecting = active,
            enabled = !state.busy && (selecting == null || active),
            selected = if (active) chosen.map { it.id } else emptyList(),
            onSelect = { ids ->
                controller.clearEditError()
                selecting = kind
                selected = ArrayList(ids)
            },
            onAdd = {
                controller.clearEditError()
                input = ""
                adding = kind
            },
            onInfo = { uploaderInfo = it },
            onCancel = ::clearSelection,
            onConfirm = { confirming = true },
            error = state.editError.takeIf { active },
            resolving = state.resolvingUids,
            onResolve = controller::resolveUploaderIds,
        )
    }

    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val available = minOf(maxWidth, Sizes.DetailMaxWidth) - Spacing.lg * 2
        val split = tabletLayout && blockGroupsFit(available, LocalDensity.current.fontScale)
        Column(
            modifier = Modifier.widthIn(max = if (split) Sizes.DetailMaxWidth else Sizes.ContentMaxWidth)
                .fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.lg).padding(bottom = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.lg),
        ) {
            if (state.busy && state.total == 0) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (split) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.lg)) {
                    Group(BlockKind.UPLOADER, Modifier.weight(1f))
                    Group(BlockKind.TAG, Modifier.weight(1f))
                }
            } else {
                Group(BlockKind.UPLOADER)
                Group(BlockKind.TAG)
            }
            GroupSheetHint("与官方账号同步", Modifier.align(Alignment.CenterHorizontally))
        }
    }
    uploaderInfo?.let { user ->
        AppDialog(
            onDismissRequest = { uploaderInfo = null },
            title = "投稿者信息",
            confirmText = "知道了",
            onConfirm = { uploaderInfo = null },
            dismissText = null,
        ) {
            Text(user.label)
            if (user.label != "UID ${user.uid}") GroupSheetHint("UID ${user.uid}")
        }
    }

    val progress = if (state.total > 1) "${state.processed}/${state.total}" else "提交中…"
    adding?.let { kind ->
        val edits = rules.additions(kind, input)
        val used = if (kind == BlockKind.UPLOADER) uploaders.size else tags.size
        val remaining = (kind.limit - used).coerceAtLeast(0)
        val error = when {
            state.busy -> null
            state.editError != null -> state.editError
            edits.size > remaining -> "还可添加 $remaining 项，请减少输入"
            input.isNotBlank() && edits.isEmpty() -> "没有可新增的${kind.title}"
            else -> null
        }
        fun dismiss() {
            controller.clearEditError()
            adding = null
            input = ""
        }
        AppDialog(
            onDismissRequest = ::dismiss,
            title = "屏蔽${kind.title}",
            confirmText = when {
                state.busy -> progress
                edits.isEmpty() -> "屏蔽"
                else -> "屏蔽（${edits.size}）"
            },
            confirmEnabled = !state.busy && edits.size in 1..remaining,
            dismissEnabled = !state.busy,
            dismissOnBackPress = !state.busy,
            dismissOnClickOutside = !state.busy,
            onConfirm = { send(edits) },
        ) {
            Column(
                modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                CompactOutlinedField(
                    value = input,
                    onValueChange = {
                        input = it
                        controller.clearEditError()
                    },
                    label = if (kind == BlockKind.UPLOADER) "投稿者完整昵称" else "完整标签名",
                    hint = "多项用逗号或换行分隔",
                    enabled = !state.busy,
                    minLines = 2,
                    maxLines = 5,
                )
                if (error != null) {
                    Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                } else if (!state.busy) {
                    GroupSheetHint("还可添加 $remaining 项，重复项自动跳过")
                }
            }
        }
    }

    if (confirming) {
        AppDialog(
            onDismissRequest = { confirming = false },
            title = "解除屏蔽",
            confirmText = if (state.busy) progress else "确认解除",
            confirmEnabled = !state.busy && chosen.isNotEmpty(),
            dismissEnabled = !state.busy,
            dismissOnBackPress = !state.busy,
            dismissOnClickOutside = !state.busy,
            onConfirm = { send(chosen.map { it.removal() }) },
        ) {
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                if (!state.busy) {
                    Text("确定解除以下 ${chosen.size} 项屏蔽？", style = MaterialTheme.typography.bodyMedium)
                    GroupSheetHint(chosen.joinToString("、") { it.label })
                } else {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BlockGroup(
    kind: BlockKind,
    items: List<BlockItem>,
    modifier: Modifier,
    selecting: Boolean,
    enabled: Boolean,
    selected: List<String>,
    onSelect: (List<String>) -> Unit,
    onAdd: () -> Unit,
    onInfo: (BlockItem) -> Unit,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    error: String?,
    resolving: Boolean,
    onResolve: () -> Unit,
) {
    val selectable = items.filter { it.removable }.map { it.id }
    val full = items.size >= kind.limit
    val all = selected.isNotEmpty() && selected.size == selectable.size
    SettingsContentCard(SettingsCardPosition.SINGLE, modifier, verticalPadding = Spacing.lg) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text(kind.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.alignByBaseline())
                Text(
                    if (selecting) "已选 ${selected.size} 项" else "${items.size} / ${kind.limit}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (selecting) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.alignByBaseline(),
                )
            }
            if (selecting) {
                RowActionButton(
                    text = if (all) "全不选" else "全选",
                    enabled = enabled && selectable.isNotEmpty(),
                    onClick = { onSelect(if (all) emptyList() else selectable) },
                )
                RowActionButton("取消", onClick = onCancel, enabled = enabled)
            } else {
                RowActionButton(
                    text = if (full) "已满" else "添加",
                    icon = if (full) null else Icons.Outlined.Add,
                    onClick = onAdd,
                    enabled = enabled && !full,
                )
                RowActionButton("解除", onClick = { onSelect(emptyList()) }, enabled = enabled && selectable.isNotEmpty())
            }
        }
        if (items.isEmpty()) {
            GroupSheetHint("暂无屏蔽的${kind.title}", Modifier.padding(top = Spacing.md))
        } else {
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(top = Spacing.md),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                items.forEach { item ->
                    val checked = item.id in selected
                    TagChip(
                        text = item.label,
                        selected = checked,
                        showCheck = selecting && item.removable,
                        muted = !item.removable || !enabled,
                        enabled = enabled && item.removable,
                        onClick = {
                            when {
                                selecting -> onSelect(if (checked) selected - item.id else selected + item.id)
                                item.uid != null -> onInfo(item)
                                else -> onSelect(listOf(item.id))
                            }
                        },
                        onLongClick = if (selecting) null else ({ onSelect(listOf(item.id)) }),
                        onLongClickLabel = "多选解除屏蔽",
                    )
                }
            }
        }
        if (items.any { !it.removable }) {
            Row(Modifier.padding(top = Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
                GroupSheetHint(if (resolving) "正在同步投稿者 UID…" else "部分投稿者 UID 未同步", Modifier.weight(1f))
                if (!resolving && enabled) SectionActionLink("重试同步", onClick = onResolve, emphasized = true)
            }
        }
        if (selecting) {
            if (error != null) {
                Text(
                    error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = Spacing.sm),
                )
            }
            PrimaryButton(
                onClick = onConfirm,
                enabled = enabled && selected.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().padding(top = Spacing.md),
            ) {
                Text(if (selected.isEmpty()) "解除屏蔽" else "解除屏蔽（${selected.size}）")
            }
        }
    }
}

/** 搜索面板只读取当前账号的屏蔽名单。 */
@Composable
internal fun searchContentBlocks(viewModel: SettingsViewModel): ContentBlockState? {
    val account by viewModel.account.collectAsStateWithLifecycle()
    val uid = (account as? AccountState.LoggedIn)?.user?.uid ?: return null
    val controller = viewModel.contentBlocks
    val state by controller.state.collectAsStateWithLifecycle()
    LaunchedEffect(uid, state.uid) {
        if (uid == state.uid) controller.loadIfNeeded()
    }
    return state.takeIf { it.uid == uid }
}
