package com.nekotoon.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nekotoon.app.data.api.dto.ContentBlocks
import com.nekotoon.app.data.repo.AccountState
import com.nekotoon.app.data.repo.BlockEdit
import com.nekotoon.app.ui.common.AccountLoginDialog
import com.nekotoon.app.ui.common.AppDialog
import com.nekotoon.app.ui.common.AppTextButton
import com.nekotoon.app.ui.common.EmptyBox
import com.nekotoon.app.ui.common.ErrorBox
import com.nekotoon.app.ui.common.GroupCard
import com.nekotoon.app.ui.common.LoadingBox
import com.nekotoon.app.ui.common.PrimaryButton
import com.nekotoon.app.ui.common.RowActionButton
import com.nekotoon.app.ui.common.SettingsCard
import com.nekotoon.app.ui.common.SettingsCardPosition
import com.nekotoon.app.ui.common.SettingsContentCard
import com.nekotoon.app.ui.common.SettingsGroup
import com.nekotoon.app.ui.common.SettingsHeaderCard
import com.nekotoon.app.ui.common.SettingsRow
import com.nekotoon.app.ui.common.SettingsTopBar
import com.nekotoon.app.ui.common.settingsCardPosition
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Spacing

private const val COLLAPSED_BLOCK_COUNT = 5

@Composable
internal fun ContentBlockScreen(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val account by viewModel.account.collectAsStateWithLifecycle()
    val controller = viewModel.contentBlocks
    val state = controller.state.collectAsStateWithLifecycle().value
    val uid = (account as? AccountState.LoggedIn)?.user?.uid
    var login by remember { mutableStateOf(false) }

    LaunchedEffect(uid, state.uid) {
        if (uid != null && uid == state.uid) controller.loadIfNeeded()
    }
    SettingsTopBar(onBack = onBack, title = SettingsSection.CONTENT_BLOCKS.title) {
        if (uid != null) {
            IconButton(onClick = controller::refresh, enabled = !state.busy) {
                Icon(Icons.Outlined.Refresh, contentDescription = "刷新屏蔽名单")
            }
        }
    }
    when {
        account is AccountState.LoggedOut -> EmptyBox(
            icon = Icons.Outlined.Block,
            title = "登录后管理内容屏蔽",
            description = "按投稿者或标签屏蔽作品，设置与网页版同步。",
            action = { PrimaryButton(onClick = { login = true }) { Text("登录官方账号") } },
        )
        uid == null || uid != state.uid -> LoadingBox()
        state.error != null -> ErrorBox(error = state.error, onRetry = controller::refresh)
        state.rules == null -> LoadingBox()
        else -> key(uid) { ContentBlockList(state.rules, state, controller) }
    }
    if (login) AccountLoginDialog(viewModel, onDismiss = { login = false })
}

@Composable
private fun ContentBlockList(
    rules: ContentBlocks,
    state: ContentBlockState,
    controller: ContentBlockController,
) {
    var editor by remember(state.uid, state.saved) { mutableStateOf<BlockEdit?>(null) }
    val initialSave = remember(state.uid) { state.saved }
    val addedRow = remember { BringIntoViewRequester() }
    LaunchedEffect(state.saved) {
        if (state.saved != initialSave && (state.lastEdit is BlockEdit.AddUploader || state.lastEdit is BlockEdit.AddTag)) {
            addedRow.bringIntoView()
        }
    }
    fun edit(next: BlockEdit?) {
        controller.clearEditError()
        editor = next
    }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.lg).padding(bottom = Spacing.xl),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg),
    ) {
        if (state.busy && editor == null) LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(
            "屏蔽后，首页、分类和搜索结果会隐藏匹配的作品。设置与网页版同步。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        BlockGroup(
            title = "投稿者",
            count = rules.uploaders.size,
            limit = ContentBlocks.MAX_UPLOADERS,
            enabled = !state.busy,
            onAdd = { edit(BlockEdit.AddUploader("")) },
        ) { index ->
            val user = rules.uploaders[index]
            BlockRow(
                title = user.displayName,
                modifier = if (index == 0 && state.lastEdit is BlockEdit.AddUploader) {
                    Modifier.bringIntoViewRequester(addedRow)
                } else Modifier,
                subtitle = when {
                    user.uid <= 0 -> if (state.resolvingUids) "正在同步 UID…" else "UID 暂未同步"
                    user.name.isNotBlank() -> "UID ${user.uid}"
                    else -> null
                },
                enabled = !state.busy && (user.uid > 0 || !state.resolvingUids),
                actionLabel = if (user.uid > 0) "解除屏蔽" else if (state.resolvingUids) "同步中" else "重试同步",
                onAction = {
                    if (user.uid > 0) edit(BlockEdit.RemoveUploader(user.uid))
                    else controller.resolveUploaderIds()
                },
            )
        }
        BlockGroup(
            title = "标签",
            count = rules.tags.size,
            limit = ContentBlocks.MAX_TAGS,
            enabled = !state.busy,
            onAdd = { edit(BlockEdit.AddTag("")) },
        ) { index ->
            val tag = rules.tags[index]
            BlockRow(
                title = tag,
                modifier = if (index == 0 && state.lastEdit is BlockEdit.AddTag) {
                    Modifier.bringIntoViewRequester(addedRow)
                } else Modifier,
                enabled = !state.busy,
                onAction = { edit(BlockEdit.RemoveTag(tag)) },
            )
        }
    }

    val pending = editor ?: return
    val target = when (pending) {
        is BlockEdit.RemoveUploader -> rules.uploaders.firstOrNull { it.uid == pending.uid }?.displayName ?: return
        is BlockEdit.RemoveTag -> pending.tag
        else -> null
    }
    val uploader = pending is BlockEdit.AddUploader
    var text by remember(pending) { mutableStateOf("") }
    AppDialog(
        onDismissRequest = { edit(null) },
        title = when {
            target != null -> "解除屏蔽"
            uploader -> "屏蔽投稿者"
            else -> "屏蔽标签"
        },
        confirmText = when {
            state.busy -> "提交中…"
            target == null -> "屏蔽"
            else -> "解除屏蔽"
        },
        confirmEnabled = !state.busy && (target != null || text.isNotBlank()),
        dismissEnabled = !state.busy,
        dismissOnBackPress = !state.busy,
        dismissOnClickOutside = !state.busy,
        onConfirm = {
            controller.submit(
                when (pending) {
                    is BlockEdit.AddUploader -> BlockEdit.AddUploader(text.trim())
                    is BlockEdit.AddTag -> BlockEdit.AddTag(text.trim())
                    else -> pending
                },
            )
        },
    ) {
        if (target == null) {
            OutlinedTextField(
                value = text,
                onValueChange = {
                    text = it
                    controller.clearEditError()
                },
                label = { Text(if (uploader) "投稿者完整昵称" else "完整标签名") },
                modifier = Modifier.fillMaxWidth(),
                shape = AppShapes.Chip,
                enabled = !state.busy,
                isError = state.editError != null,
                singleLine = true,
            )
        } else {
            Text("确定解除对「$target」的屏蔽？")
        }
        state.editError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
private fun BlockGroup(
    title: String,
    count: Int,
    limit: Int,
    enabled: Boolean,
    onAdd: () -> Unit,
    item: @Composable (Int) -> Unit,
) {
    val canExpand = count > COLLAPSED_BLOCK_COUNT
    var expanded by rememberSaveable(canExpand) { mutableStateOf(false) }
    val visibleCount = if (expanded) count else minOf(count, COLLAPSED_BLOCK_COUNT)
    val cardCount = 1 + visibleCount + if (canExpand) 1 else 0
    SettingsGroup {
        SettingsHeaderCard(
            position = SettingsCardPosition.FIRST,
            title = "$title  $count / $limit",
            action = {
                RowActionButton(
                    text = if (count >= limit) "已满" else "添加",
                    icon = if (count >= limit) null else Icons.Outlined.Add,
                    onClick = onAdd,
                    enabled = enabled && count < limit,
                )
            },
        )
        if (count == 0) {
            SettingsContentCard(SettingsCardPosition.LAST) {
                Text(
                    "暂无屏蔽的$title",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        repeat(visibleCount) { index ->
            SettingsContentCard(settingsCardPosition(index + 1, cardCount)) { item(index) }
        }
        if (canExpand) {
            SettingsCard(SettingsCardPosition.LAST) {
                AppTextButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { expanded = !expanded },
                ) {
                    Text(if (expanded) "收起" else "展开剩余 ${count - visibleCount} 条")
                    Icon(
                        imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = null,
                    )
                }
            }
        }
    }
}

@Composable
private fun BlockRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean,
    actionLabel: String = "解除屏蔽",
    onAction: () -> Unit,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        AppTextButton(onClick = onAction, enabled = enabled) { Text(actionLabel) }
    }
}

/** 账号规则独立于本次搜索条件，修改需进入账号屏蔽页。 */
@Composable
internal fun SearchContentBlocks(viewModel: SettingsViewModel, onOpen: () -> Unit) {
    val account by viewModel.account.collectAsStateWithLifecycle()
    val uid = (account as? AccountState.LoggedIn)?.user?.uid ?: return
    val controller = viewModel.contentBlocks
    val state by controller.state.collectAsStateWithLifecycle()
    LaunchedEffect(uid, state.uid) {
        if (uid == state.uid) controller.loadIfNeeded()
    }
    val rules = state.rules?.takeIf { uid == state.uid }
    GroupCard {
        SettingsRow(
            title = "账号内容屏蔽",
            icon = Icons.Outlined.Lock,
            subtitle = when {
                state.error != null -> "读取失败，点此重新加载"
                rules == null -> "正在读取…"
                rules.uploaders.isEmpty() && rules.tags.isEmpty() -> "管理屏蔽的投稿者与标签"
                else -> "已屏蔽 ${rules.uploaders.size} 位投稿者、${rules.tags.size} 个标签"
            },
            onClick = onOpen,
        )
    }
}
