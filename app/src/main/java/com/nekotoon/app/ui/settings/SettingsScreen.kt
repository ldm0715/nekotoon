package com.nekotoon.app.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ChromeReaderMode
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nekotoon.app.data.download.notificationsAllowed
import com.nekotoon.app.data.net.CnDirectState
import com.nekotoon.app.data.prefs.AppLockState
import com.nekotoon.app.data.prefs.LockMethod
import com.nekotoon.app.data.prefs.ReaderMode
import com.nekotoon.app.data.prefs.ThemeMode
import com.nekotoon.app.data.prefs.ThemeSource
import com.nekotoon.app.data.prefs.WorkMode
import com.nekotoon.app.data.repo.AccountState
import com.nekotoon.app.ui.common.AccountLoginDialog
import com.nekotoon.app.ui.common.AiColorIcon
import com.nekotoon.app.ui.common.AiTranslateIcon
import com.nekotoon.app.ui.common.AppDialog
import com.nekotoon.app.ui.common.EmptyBox
import com.nekotoon.app.ui.common.LocalBottomBarOverlap
import com.nekotoon.app.ui.common.LocalNotifier
import com.nekotoon.app.ui.common.LocalSelectedAlbum
import com.nekotoon.app.ui.common.PillButton
import com.nekotoon.app.ui.common.SettingsCard
import com.nekotoon.app.ui.common.SettingsCardPosition
import com.nekotoon.app.ui.common.SettingsGroup
import com.nekotoon.app.ui.common.SettingsRow
import com.nekotoon.app.ui.common.UserAvatar
import com.nekotoon.app.ui.common.formatBytes
import com.nekotoon.app.ui.common.label
import com.nekotoon.app.ui.inbox.InboxScreen
import com.nekotoon.app.ui.inbox.InboxViewModel
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.cardContainer
import com.nekotoon.app.ui.theme.supportsTwoPanes
import com.nekotoon.app.ui.theme.tabletLayout
import com.nekotoon.app.ui.update.UpdateViewModel

/** 空路径显示设置概览，收件箱关闭后恢复打开它之前的页面。 */
internal data class SettingsPaneRoute(val path: List<String>, val inboxOpen: Boolean = false) {
    val root = if (inboxOpen) null else SettingsSection.fromId(path.firstOrNull())
    val id = if (inboxOpen) "inbox" else path.lastOrNull() ?: "overview"
    val depth = path.size + if (inboxOpen) 1 else 0

    fun parent(): SettingsPaneRoute? = when {
        inboxOpen -> copy(inboxOpen = false)
        path.isNotEmpty() -> copy(path = path.dropLast(1))
        else -> null
    }
}

private val settingsDestinations = listOf(
    SettingsSection.THEME to Icons.Outlined.Palette,
    SettingsSection.READER to Icons.AutoMirrored.Outlined.ChromeReaderMode,
    SettingsSection.CONTENT_BLOCKS to Icons.Outlined.Block,
    SettingsSection.PRIVACY to Icons.Outlined.Lock,
    SettingsSection.LINES to Icons.Outlined.Dns,
    SettingsSection.STORAGE to Icons.Outlined.Storage,
    SettingsSection.WEBDAV to Icons.Outlined.CloudSync,
    SettingsSection.ABOUT to Icons.Outlined.Info,
)

@Composable
internal fun SettingsPanes(
    viewModel: SettingsViewModel,
    updateViewModel: UpdateViewModel,
    active: Boolean,
    onOpenSection: (SettingsSection) -> Unit,
    onOpenAiCenter: () -> Unit,
    onOpenInbox: () -> Unit,
    onOpenDownloads: () -> Unit,
    unreadInboxCount: Int,
    inboxViewModel: InboxViewModel,
    onOpenDetail: (Long) -> Unit,
    modifier: Modifier,
) {
    val account by viewModel.account.collectAsStateWithLifecycle()
    val aiQuota by viewModel.aiQuota.collectAsStateWithLifecycle()
    val cnDirect by viewModel.cnDirect.collectAsStateWithLifecycle()
    LaunchedEffect(account) {
        if (account is AccountState.LoggedIn) {
            viewModel.loadAiQuotaIfNeeded()
            viewModel.loadCnDirectIfNeeded()
        }
    }

    val updateMessage by updateViewModel.message.collectAsStateWithLifecycle()
    val notify = LocalNotifier.current
    LaunchedEffect(updateMessage?.id) {
        val text = updateMessage?.text ?: return@LaunchedEffect
        notify(text)
        updateViewModel.consumeMessage()
    }

    var path by rememberSaveable { mutableStateOf(listOf<String>()) }
    val showingAlbum = LocalSelectedAlbum.current != null
    val split = supportsTwoPanes && !showingAlbum
    var inboxOpen by rememberSaveable { mutableStateOf(false) }
    if (!split && path.isEmpty() && !inboxOpen) {
        SettingsScreen(
            viewModel, onOpenSection, onOpenAiCenter, onOpenInbox,
            unreadInboxCount, modifier,
        )
        return
    }
    val route = SettingsPaneRoute(path, inboxOpen)
    val parent = route.parent()
    val pageStates = rememberSaveableStateHolder()
    val back: () -> Unit = {
        if (parent != null) {
            path = parent.path
            inboxOpen = parent.inboxOpen
        }
    }
    BackHandler(enabled = active && !showingAlbum && parent != null, onBack = back)
    val open: (SettingsSection) -> Unit = { target ->
        inboxOpen = false
        path = path + target.id
    }
    BoxWithConstraints(modifier) {
        val menuWidth = (maxWidth * 0.32f).coerceIn(Sizes.DirectoryMin, Sizes.DirectoryMax)
        Row(Modifier.fillMaxSize()) {
            if (split) {
                LazyColumn(
                    modifier = Modifier.width(menuWidth).fillMaxHeight(),
                    contentPadding = PaddingValues(
                        start = Spacing.lg,
                        top = Spacing.section,
                        end = Spacing.lg,
                        bottom = Spacing.lg,
                    ),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    item(key = "account-header") {
                        AccountHeaderCard(
                            account = account,
                            aiQuota = aiQuota,
                            cnDirect = cnDirect,
                            viewModel = viewModel,
                            onOpenAccount = {
                                inboxOpen = false
                                path = listOf(SettingsSection.ACCOUNT.id)
                            },
                        )
                        Spacer(Modifier.height(Spacing.md))
                    }
                    settingsDestinations.forEach { (target, icon) ->
                        item(target.id) {
                            val selected = route.root == target
                            val colors = MaterialTheme.colorScheme
                            SettingsRow(
                                title = target.title,
                                icon = icon,
                                modifier = Modifier.clip(AppShapes.Card)
                                    .background(if (selected) colors.primaryContainer else colors.background)
                                    .selectable(selected, enabled = active) {
                                        inboxOpen = false
                                        path = listOf(target.id)
                                    },
                            )
                        }
                    }
                    item {
                        HorizontalDivider(Modifier.padding(vertical = Spacing.md))
                        SettingsRow("AI 中心", icon = Icons.Outlined.AutoAwesome, onClick = onOpenAiCenter)
                        SettingsRow(
                            "系统收件箱",
                            icon = Icons.Outlined.Inbox,
                            valueText = unreadInboxCount.takeIf { it > 0 }?.toString(),
                            valueEmphasis = unreadInboxCount > 0,
                            onClick = { if (active) inboxOpen = true },
                        )
                    }
                }
                VerticalDivider()
            }
            Box(
                Modifier.weight(1f).fillMaxHeight(),
                contentAlignment = Alignment.TopCenter,
            ) {
                if (active) {
                    AnimatedContent(
                        targetState = route,
                        transitionSpec = {
                            when {
                                targetState.depth > initialState.depth ->
                                    (slideInHorizontally(Motion.pageOffset) { it / 4 } + fadeIn(Motion.fade())) togetherWith
                                        (slideOutHorizontally(Motion.pageOffset) { -it / 8 } + fadeOut(Motion.fade()))
                                targetState.depth < initialState.depth ->
                                    (slideInHorizontally(Motion.pageOffset) { -it / 4 } + fadeIn(Motion.fade())) togetherWith
                                        (slideOutHorizontally(Motion.pageOffset) { it / 8 } + fadeOut(Motion.fade()))
                                else ->
                                    (fadeIn(Motion.fade()) + slideInHorizontally(Motion.pageOffset) { it / 12 }) togetherWith
                                        fadeOut(Motion.fade())
                            }
                        },
                        label = "settingsPaneContent",
                    ) { target ->
                        if (target.id == "overview") {
                            SettingsOverview()
                            return@AnimatedContent
                        }
                        if (target.id == "inbox") {
                            InboxScreen(
                                viewModel = inboxViewModel,
                                settingsViewModel = viewModel,
                                onBack = back,
                                onOpenDetail = onOpenDetail,
                                modifier = Modifier.fillMaxSize(),
                            )
                            return@AnimatedContent
                        }
                        val targetSection = SettingsSection.fromId(target.id) ?: return@AnimatedContent
                        pageStates.SaveableStateProvider(target.id) {
                            SettingsDetailScreen(
                                section = targetSection,
                                viewModel = viewModel,
                                updateViewModel = updateViewModel,
                                onOpenSection = open,
                                onBack = back,
                                onOpenDownloads = onOpenDownloads,
                                onOpenRestore = { open(SettingsSection.WEBDAV_RESTORE) },
                                onOpenFolderPicker = { open(SettingsSection.WEBDAV_FOLDER) },
                                modifier = Modifier.widthIn(max = Sizes.ContentMaxWidth),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 平板设置页的初始状态。左侧没有选中项时保持中性，避免把某个分类伪装成默认入口。
 */
@Composable
private fun SettingsOverview() {
    EmptyBox(
        icon = Icons.Outlined.Settings,
        title = "选择设置项",
        description = "从左侧选择一个分类开始设置。",
        modifier = Modifier.fillMaxSize(),
    )
}

/**
 * 设置主页：顶部账号卡 + 收拢后的 4 组核心入口，其余细项归并进对应二级页。
 */
@Composable
private fun SettingsScreen(
    viewModel: SettingsViewModel,
    onOpenSection: (SettingsSection) -> Unit,
    onOpenAiCenter: () -> Unit,
    onOpenInbox: () -> Unit,
    unreadInboxCount: Int = 0,
    modifier: Modifier = Modifier,
) {
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val themeSource by viewModel.themeSource.collectAsStateWithLifecycle()
    val workMode by viewModel.workMode.collectAsStateWithLifecycle()
    val readerMode by viewModel.readerMode.collectAsStateWithLifecycle()
    val lockState by viewModel.lockState.collectAsStateWithLifecycle()
    val proxyGuard by viewModel.proxyGuard.collectAsStateWithLifecycle()
    val cacheLimitMb by viewModel.cacheLimitMb.collectAsStateWithLifecycle()
    val dohProvider by viewModel.dohProvider.collectAsStateWithLifecycle()
    val downloadLocation by viewModel.downloadLocation.collectAsStateWithLifecycle()
    val webdavSettings by viewModel.webdavSettings.collectAsStateWithLifecycle()
    val shelfMode by viewModel.shelfMode.collectAsStateWithLifecycle()
    val account by viewModel.account.collectAsStateWithLifecycle()
    val aiQuota by viewModel.aiQuota.collectAsStateWithLifecycle()
    val cnDirect by viewModel.cnDirect.collectAsStateWithLifecycle()

    Column(modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(
                start = Spacing.lg,
                top = Spacing.lg,
                end = Spacing.lg,
                bottom = Spacing.xl + LocalBottomBarOverlap.current,
            ),
            verticalArrangement = Arrangement.spacedBy(Spacing.xxl),
        ) {
            item("account") {
                AccountHeaderCard(
                    account = account,
                    aiQuota = aiQuota,
                    cnDirect = cnDirect,
                    viewModel = viewModel,
                    onOpenAccount = { onOpenSection(SettingsSection.ACCOUNT) },
                )
            }

            item("ai-center") {
                SettingsGroup {
                    SettingsCard(SettingsCardPosition.FIRST) {
                        SettingsRow(
                            title = "AI 中心",
                            icon = Icons.Outlined.AutoAwesome,
                            valueText = "任务与众筹",
                            onClick = onOpenAiCenter,
                        )
                    }
                    SettingsCard(SettingsCardPosition.MIDDLE) {
                        SettingsRow(
                            title = "系统收件箱",
                            icon = Icons.Outlined.Inbox,
                            valueText = if (unreadInboxCount > 0) "$unreadInboxCount 条未读" else null,
                            valueEmphasis = unreadInboxCount > 0,
                            onClick = onOpenInbox,
                        )
                    }
                    SettingsCard(SettingsCardPosition.LAST) {
                        SettingsRow(
                            title = SettingsSection.CONTENT_BLOCKS.title,
                            icon = Icons.Outlined.Block,
                            valueText = "投稿者与标签",
                            onClick = { onOpenSection(SettingsSection.CONTENT_BLOCKS) },
                        )
                    }
                }
            }

            item("experience") {
                SettingsGroup {
                    SettingsCard(SettingsCardPosition.FIRST) {
                        SettingsRow(
                            title = SettingsSection.THEME.title,
                            icon = Icons.Outlined.Palette,
                            valueText = themeSummary(themeSource, themeMode),
                            onClick = { onOpenSection(SettingsSection.THEME) },
                        )
                    }
                    SettingsCard(SettingsCardPosition.LAST) {
                        SettingsRow(
                            title = SettingsSection.READER.title,
                            icon = Icons.AutoMirrored.Outlined.ChromeReaderMode,
                            valueText = readerModeLabel(readerMode),
                            onClick = { onOpenSection(SettingsSection.READER) },
                        )
                    }
                }
            }

            item("system") {
                SettingsGroup {
                    SettingsCard(SettingsCardPosition.FIRST) {
                        SettingsRow(
                            title = SettingsSection.PRIVACY.title,
                            icon = Icons.Outlined.Lock,
                            valueText = privacySummary(workMode, lockState, proxyGuard),
                            onClick = { onOpenSection(SettingsSection.PRIVACY) },
                        )
                    }
                    SettingsCard(SettingsCardPosition.MIDDLE) {
                        SettingsRow(
                            title = SettingsSection.LINES.title,
                            icon = Icons.Outlined.Dns,
                            valueText = dohProvider.label,
                            onClick = { onOpenSection(SettingsSection.LINES) },
                        )
                    }
                    SettingsCard(SettingsCardPosition.MIDDLE) {
                        SettingsRow(
                            title = SettingsSection.STORAGE.title,
                            icon = Icons.Outlined.Storage,
                            valueText = if (downloadLocation.migration != null) {
                                "迁移中…"
                            } else if (cacheLimitMb >= 1024) {
                                "上限 ${cacheLimitMb / 1024} GB"
                            } else {
                                "上限 $cacheLimitMb MB"
                            },
                            onClick = { onOpenSection(SettingsSection.STORAGE) },
                        )
                    }
                    SettingsCard(SettingsCardPosition.LAST) {
                        SettingsRow(
                            title = SettingsSection.WEBDAV.title,
                            icon = Icons.Outlined.CloudSync,
                            valueText = when (shelfMode) {
                                com.nekotoon.app.data.prefs.ShelfMode.OFFICIAL ->
                                    if (webdavSettings.enabled) "官方 · WebDAV" else "官方书架"
                                com.nekotoon.app.data.prefs.ShelfMode.LOCAL ->
                                    if (webdavSettings.enabled) "本地 · WebDAV" else "本地书架"
                            },
                            onClick = { onOpenSection(SettingsSection.WEBDAV) },
                        )
                    }
                }
            }

            item("about") {
                SettingsGroup {
                    SettingsCard(SettingsCardPosition.SINGLE) {
                        SettingsRow(
                            title = SettingsSection.ABOUT.title,
                            icon = Icons.Outlined.Info,
                            onClick = { onOpenSection(SettingsSection.ABOUT) },
                        )
                    }
                }
            }
        }
    }
}

/**
 * 设置页顶部的账号卡：头像 + 用户名 + 登录 / 退出。
 *
 * 未登录时点击卡片或「登录」胶囊弹出登录弹窗；已登录时点击卡片进入账号详情页。
 */
@Composable
private fun AccountHeaderCard(
    account: AccountState,
    aiQuota: AiQuotaUiState,
    cnDirect: CnDirectState,
    viewModel: SettingsViewModel,
    onOpenAccount: () -> Unit,
) {
    var showLogin by remember { mutableStateOf(false) }
    var confirmLogout by remember { mutableStateOf(false) }
    val cardShape = AppShapes.GroupCard
    val onCardClick: (() -> Unit)? = when (account) {
        AccountState.Unknown -> null
        AccountState.LoggedOut -> { { showLogin = true } }
        is AccountState.LoggedIn -> onOpenAccount
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape),
        shape = cardShape,
        color = MaterialTheme.colorScheme.cardContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (onCardClick != null) Modifier.clickable(onClick = onCardClick) else Modifier,
                ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lg, vertical = Spacing.lg),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                UserAvatar(
                    url = (account as? AccountState.LoggedIn)?.user?.avatar,
                    modifier = Modifier.size(Sizes.Avatar),
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = Spacing.lg),
                ) {
                    Text(
                        text = when (account) {
                            AccountState.Unknown -> "账号"
                            AccountState.LoggedOut -> "未登录"
                            is AccountState.LoggedIn -> account.user.username
                        },
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = when (account) {
                            AccountState.Unknown -> "正在读取账号状态…"
                            AccountState.LoggedOut -> "登录后使用 AI 翻译、上色与直连加速"
                            // 标题已经是用户名，这里补上 id —— 比一句「点按管理账号」有用。
                            is AccountState.LoggedIn -> account.user.uid
                                .takeIf { it > 0 }
                                ?.let { "ID：$it" }
                                ?: account.user.account
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                when (account) {
                    AccountState.Unknown -> Unit
                    AccountState.LoggedOut -> PillButton(
                        text = "登录",
                        onClick = { showLogin = true },
                    )
                    is AccountState.LoggedIn -> PillButton(
                        text = "退出",
                        onClick = { confirmLogout = true },
                    )
                }
            }

            if (account is AccountState.LoggedIn) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = Spacing.lg),
                    thickness = Spacing.divider,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
                AccountQuotaStrip(aiQuota, cnDirect)
            }
        }
    }

    if (showLogin) {
        AccountLoginDialog(
            viewModel = viewModel,
            onDismiss = { showLogin = false },
        )
    }

    if (confirmLogout) {
        AppDialog(
            onDismissRequest = { confirmLogout = false },
            title = "退出登录？",
            confirmText = "退出",
            destructive = true,
            onConfirm = {
                confirmLogout = false
                viewModel.logoutAccount()
            },
            dismissText = "取消",
            onDismiss = { confirmLogout = false },
        ) {
            Text(
                text = "退出后 AI 翻译、上色与直连加速需重新登录，本机收藏与进度不受影响。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 登录后在账号卡底部竖排展示 AI 翻译、AI 上色与直连加速可用额度及进度条。 */
@Composable
private fun AccountQuotaStrip(
    quota: AiQuotaUiState,
    cnDirect: CnDirectState,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        QuotaSummaryCell(
            icon = AiTranslateIcon,
            label = "AI 翻译",
            value = quota.mtrSummaryText(),
            progress = quota.mtrProgress(),
            modifier = Modifier.fillMaxWidth(),
        )
        QuotaSummaryCell(
            icon = AiColorIcon,
            label = "AI 上色",
            value = quota.colorSummaryText(),
            progress = quota.colorProgress(),
            modifier = Modifier.fillMaxWidth(),
        )
        QuotaSummaryCell(
            icon = Icons.Outlined.Bolt,
            label = "直连加速",
            value = cnDirect.quotaSummaryText(::formatBytes, compact = true),
            progress = cnDirect.remainingProgress(),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun QuotaSummaryCell(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    progress: Float?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(Sizes.IconInline),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        AiQuotaProgressBar(progress = progress)
    }
}

/** 弹簧进度条：胶囊圆角、`Sizes.ProgressSlot` 高，`Motion.Spatial` 弹簧过渡，无数据时显示空轨道。 */
@Composable
internal fun AiQuotaProgressBar(
    progress: Float?,
    modifier: Modifier = Modifier,
    color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.primary,
) {
    val animated by animateFloatAsState(
        targetValue = (progress ?: 0f).coerceIn(0f, 1f),
        animationSpec = Motion.Spatial,
        label = "ai-quota-progress",
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(Sizes.ProgressSlot)
            .clip(AppShapes.Button)
            .background(MaterialTheme.colorScheme.outlineVariant),
    ) {
        if (animated > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(animated)
                    .fillMaxHeight()
                    .clip(AppShapes.Button)
                    .background(color),
            )
        }
    }
}

/**
 * 主题行的当前值。
 *
 * 跟随系统取色时**不报深浅档**：那时颜色由壁纸决定，报「跟随系统」更贴近用户认知；
 * 自定义配色时报深浅档，因为那是用户在这一页唯一能直接看到结果的选择。
 */
private fun themeSummary(source: ThemeSource, mode: ThemeMode): String = when (source) {
    ThemeSource.SYSTEM -> "跟随系统"
    ThemeSource.CUSTOM -> mode.summary()
}

private fun ThemeMode.summary(): String = when (this) {
    ThemeMode.SYSTEM -> "跟随系统"
    ThemeMode.DARK -> "暗色"
    ThemeMode.LIGHT -> "亮色"
}

/**
 * 阅读方式在入口行上的档位文案。**与阅读页里那三段同一套词** ——
 * 同一件事在两处不能有两个名字。
 */
@Composable
private fun readerModeLabel(mode: ReaderMode): String = when (mode) {
    ReaderMode.VERTICAL -> "滑动"
    ReaderMode.SINGLE -> if (tabletLayout) "自动" else "单页"
    ReaderMode.FIXED_SINGLE -> "单页"
    ReaderMode.DOUBLE -> "双页"
}

private fun privacySummary(
    workMode: WorkMode,
    lockState: AppLockState,
    proxyGuard: Boolean,
): String? = when {
    workMode != WorkMode.OFF -> workMode.label
    lockState is AppLockState.On -> "已加锁"
    proxyGuard -> "代理检测"
    else -> null
}

internal fun AppLockState.summary(): String = when (this) {
    AppLockState.Unknown -> "…"
    AppLockState.Off -> "未设置"
    is AppLockState.On -> when (credential.lockMethod) {
        LockMethod.PATTERN -> "手势密码"
        LockMethod.PIN -> "数字密码"
    }
}

/** 从 `PackageManager` 获取 `versionName`。取不到时返回空串，对应区块不绘制。 */
@Composable
internal fun rememberAppVersion(): String {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
        }.getOrDefault("")
    }
}

/** 监听系统通知权限/开关状态，返回应用时于 `ON_RESUME` 重算。 */
@Composable
internal fun rememberNotificationsAllowed(): Boolean {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var allowed by remember { mutableStateOf(notificationsAllowed(context)) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) allowed = notificationsAllowed(context)
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return allowed
}
