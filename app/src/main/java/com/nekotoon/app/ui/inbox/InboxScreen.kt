package com.nekotoon.app.ui.inbox

import androidx.compose.material3.VerticalDivider
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import com.nekotoon.app.ui.theme.supportsTwoPanes
import com.nekotoon.app.ui.common.LocalSelectedAlbum
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nekotoon.app.data.api.dto.SixinMessageDto
import com.nekotoon.app.data.repo.AccountState
import com.nekotoon.app.data.repo.extractMentionedAids
import com.nekotoon.app.ui.common.AccountLoginDialog
import com.nekotoon.app.ui.common.AppPullRefreshIndicator
import com.nekotoon.app.ui.common.AppTopBar
import com.nekotoon.app.ui.common.EmptyBox
import com.nekotoon.app.ui.common.ErrorBox
import com.nekotoon.app.ui.common.FilterChipButton
import com.nekotoon.app.ui.common.LoadingBox
import com.nekotoon.app.ui.common.LocalWorkMode
import com.nekotoon.app.ui.common.PillButton
import com.nekotoon.app.ui.common.PrimaryButton
import com.nekotoon.app.ui.common.PullableState
import com.nekotoon.app.ui.common.entryFloat
import com.nekotoon.app.ui.common.freeTextSuppressed
import com.nekotoon.app.ui.common.rememberEntryBatchByIds
import com.nekotoon.app.ui.settings.SettingsViewModel
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.cardContainer

/**
 * 系统通知收件箱（只读）：仅展示 `partner_uid == 0` 的系统通知，如 AI 翻译/上色完成与众筹提醒。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InboxScreen(
    viewModel: InboxViewModel,
    settingsViewModel: SettingsViewModel,
    onBack: () -> Unit,
    onOpenDetail: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val account by settingsViewModel.account.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showLogin by remember { mutableStateOf(false) }

    LaunchedEffect(account) {
        when (account) {
            is AccountState.LoggedIn -> viewModel.ensureLoaded()
            AccountState.LoggedOut -> viewModel.onLoggedOut()
            AccountState.Unknown -> Unit
        }
    }

    Column(modifier.fillMaxSize()) {
        AppTopBar(onBack = onBack, title = "系统收件箱")

        when (account) {
            AccountState.Unknown -> LoadingBox(Modifier.weight(1f))

            AccountState.LoggedOut -> EmptyBox(
                icon = Icons.Outlined.NotificationsNone,
                title = "未登录",
                description = "登录后可查看系统收件箱与 AI 任务完成提醒",
                action = {
                    PrimaryButton(onClick = { showLogin = true }) {
                        Text("登录")
                    }
                },
                modifier = Modifier.weight(1f),
            )

            is AccountState.LoggedIn -> {
                val refreshState = rememberPullToRefreshState()
                val directory = supportsTwoPanes && LocalSelectedAlbum.current == null && state.threads.size > 1
                if (!directory && state.threads.size > 1) {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = Spacing.lg, vertical = Spacing.xs),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        items(state.threads, key = { it.repid }) { thread ->
                            val label = buildString {
                                append(thread.partner.ifBlank { "系统通知" })
                                if (thread.unread > 0) append(" (${thread.unread})")
                            }
                            FilterChipButton(
                                label = label,
                                selected = state.selectedThread?.repid == thread.repid,
                                onClick = { viewModel.selectThread(thread.repid) },
                                arrow = null,
                            )
                        }
                    }
                }

                Row(Modifier.fillMaxWidth().weight(1f)) {
                    if (directory) {
                        LazyColumn(
                            modifier = Modifier.width(Sizes.DirectoryMin).fillMaxHeight(),
                            contentPadding = PaddingValues(Spacing.md),
                            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                        ) {
                            items(state.threads, key = { it.repid }) { thread ->
                                val selected = state.selectedThread?.repid == thread.repid
                                val colors = MaterialTheme.colorScheme
                                val unread = if (thread.unread > 0) " (" + thread.unread + ")" else ""
                                Text(
                                    thread.partner.ifBlank { "系统通知" } + unread,
                                    modifier = Modifier.fillMaxWidth().clip(AppShapes.Card)
                                        .background(if (selected) colors.primaryContainer else colors.surface)
                                        .selectable(selected) { viewModel.selectThread(thread.repid) }
                                        .padding(Spacing.lg),
                                    style = MaterialTheme.typography.titleSmall,
                                )
                            }
                        }
                        VerticalDivider()
                    }
                    PullToRefreshBox(
                        isRefreshing = state.refreshing,
                        onRefresh = viewModel::refresh,
                        state = refreshState,
                        indicator = {
                            AppPullRefreshIndicator(
                                state = refreshState,
                                isRefreshing = state.refreshing,
                                modifier = Modifier.align(Alignment.TopCenter),
                            )
                        },
                        modifier = Modifier
                            .fillMaxHeight()
                            .weight(1f),
                    ) {
                        when {
                            state.error != null && state.messages.isEmpty() -> PullableState {
                                ErrorBox(
                                    error = state.error!!,
                                    onRetry = viewModel::refresh,
                                    centerInWindow = state.threads.size <= 1,
                                )
                            }

                            (state.loading || state.loadingMessages || !state.loadedOnce) && state.messages.isEmpty() ->
                                PullableState { LoadingBox() }

                            state.messages.isEmpty() -> PullableState {
                                EmptyBox(
                                    icon = Icons.Outlined.NotificationsNone,
                                    title = "暂无系统通知",
                                    description = "AI 翻译、上色或众筹状态更新后会显示在这里",
                                    centerInWindow = state.threads.size <= 1,
                                )
                            }

                            else -> {
                                val ids = remember(state.messages) { state.messages.map { it.id } }
                                val batch = rememberEntryBatchByIds(state.entryBatch, ids)
                                val entering by remember(batch.timeline) {
                                    derivedStateOf { batch.timeline.value < 1f }
                                }
                                val liftPx = with(LocalDensity.current) { Motion.EntryStagger.Lift.toPx() }
                                val senderName = state.selectedThread?.partner?.ifBlank { "系统通知" } ?: "系统通知"

                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(
                                        start = Spacing.lg,
                                        top = Spacing.xs,
                                        end = Spacing.lg,
                                        bottom = Spacing.xl,
                                    ),
                                    verticalArrangement = Arrangement.spacedBy(Spacing.md),
                                ) {
                                    itemsIndexed(
                                        items = state.messages,
                                        key = { index, msg -> if (msg.id > 0L) "m-${msg.id}" else "idx-$index" },
                                    ) { index, msg ->
                                        val fresh = remember(msg.id, index, batch) {
                                            batch.isFresh(if (msg.id > 0L) msg.id else -(index + 1L))
                                        }
                                        SystemNoticeCard(
                                            sender = senderName,
                                            message = msg,
                                            onOpenDetail = onOpenDetail,
                                            modifier = Modifier
                                                .animateItem()
                                                .then(
                                                    if (fresh && entering) {
                                                        Modifier.entryFloat(
                                                            batch.timeline,
                                                            if (batch.whole) index else 0,
                                                            liftPx,
                                                        )
                                                    } else {
                                                        Modifier
                                                    },
                                                ),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showLogin) {
        AccountLoginDialog(
            viewModel = settingsViewModel,
            onDismiss = { showLogin = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SystemNoticeCard(
    sender: String,
    message: SixinMessageDto,
    onOpenDetail: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val workMode = LocalWorkMode.current
    val hideText = freeTextSuppressed(workMode)
    val mentionedAids = remember(message.content, hideText) {
        if (hideText) emptyList() else extractMentionedAids(message.content)
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = AppShapes.Card,
        color = MaterialTheme.colorScheme.cardContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = sender,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (message.time.isNotBlank()) {
                    Text(
                        text = message.time,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }

            Text(
                text = if (hideText) {
                    "已隐藏通知内容，切换正常显示后查看"
                } else {
                    message.content.trim().ifEmpty { "（无正文）" }
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (hideText) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )

            if (mentionedAids.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    mentionedAids.forEach { aid ->
                        PillButton(
                            text = "查看作品 #$aid",
                            onClick = { onOpenDetail(aid) },
                            height = Sizes.ChipSmall,
                        )
                    }
                }
            }
        }
    }
}
