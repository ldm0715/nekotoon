package com.nekotoon.app.ui.settings

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ChromeReaderMode
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nekotoon.app.data.net.CnDirectState
import com.nekotoon.app.data.net.DohProvider
import com.nekotoon.app.data.download.needsNotificationAsk
import com.nekotoon.app.data.download.notificationsAllowed
import com.nekotoon.app.data.download.openNotificationSettings
import com.nekotoon.app.data.prefs.AppLockState
import com.nekotoon.app.data.prefs.LockMethod
import com.nekotoon.app.data.prefs.ReaderMode
import com.nekotoon.app.data.prefs.SearchHistoryLimit
import com.nekotoon.app.data.prefs.ThemeMode
import com.nekotoon.app.data.prefs.ThemeSource
import com.nekotoon.app.data.prefs.WorkMode
import com.nekotoon.app.data.repo.AccountState
import com.nekotoon.app.ui.common.AccountLoginDialog
import com.nekotoon.app.ui.common.AiColorIcon
import com.nekotoon.app.ui.common.AiTranslateIcon
import com.nekotoon.app.ui.common.AppDialog
import com.nekotoon.app.ui.common.AppTopBar
import com.nekotoon.app.ui.common.LocalBottomBarOverlap
import com.nekotoon.app.ui.common.LocalNotifier
import com.nekotoon.app.ui.common.PillButton
import com.nekotoon.app.ui.common.formatBytes
import com.nekotoon.app.ui.common.SettingsCard
import com.nekotoon.app.ui.common.SettingsCardPosition
import com.nekotoon.app.ui.common.SettingsDropdownRow
import com.nekotoon.app.ui.common.SettingsGroup
import com.nekotoon.app.ui.common.SettingsOption
import com.nekotoon.app.ui.common.SettingsRow
import com.nekotoon.app.ui.common.SettingsSwitchRow
import com.nekotoon.app.ui.common.UserAvatar
import com.nekotoon.app.ui.common.label
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.cardContainer
import com.nekotoon.app.ui.update.UpdateViewModel

/**
 * 设置主页。**可原地完成的设置不再开设二级页**：布尔项用内联开关，互斥选项用抽屉，
 * 页面内另有控件（色板、向导、输入框）时才开设二级页。
 *
 * ⚠️ 不绘制组标题，分组仅由「组间 [Spacing.xxl] 28dp 与组内 2dp」这一对间距表达，
 * 两者均不得修改；卡片的 `FIRST` / `MIDDLE` / `LAST` 由调用方指定，插入或删除行时
 * 必须同步调整相邻行，遗漏一处会导致该组圆角异常。
 *
 * ⚠️ `LazyColumn` 必须带 `Modifier.weight(1f)`，否则 `fillMaxSize` 的列表会溢出到屏幕外。
 */
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    updateViewModel: UpdateViewModel,
    onOpenSection: (SettingsSection) -> Unit,
    modifier: Modifier = Modifier,
) {
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val themeSource by viewModel.themeSource.collectAsStateWithLifecycle()
    val workMode by viewModel.workMode.collectAsStateWithLifecycle()
    val bundledFont by viewModel.bundledFont.collectAsStateWithLifecycle()
    val readerMode by viewModel.readerMode.collectAsStateWithLifecycle()
    val searchHistoryLimit by viewModel.searchHistoryLimit.collectAsStateWithLifecycle()
    val lockState by viewModel.lockState.collectAsStateWithLifecycle()
    val proxyGuard by viewModel.proxyGuard.collectAsStateWithLifecycle()
    val cacheLimitMb by viewModel.cacheLimitMb.collectAsStateWithLifecycle()
    val dohProvider by viewModel.dohProvider.collectAsStateWithLifecycle()
    val downloadLocation by viewModel.downloadLocation.collectAsStateWithLifecycle()
    val webdavSettings by viewModel.webdavSettings.collectAsStateWithLifecycle()
    val account by viewModel.account.collectAsStateWithLifecycle()
    val aiQuota by viewModel.aiQuota.collectAsStateWithLifecycle()
    val cnDirect by viewModel.cnDirect.collectAsStateWithLifecycle()

    LaunchedEffect(account) {
        if (account is AccountState.LoggedIn) {
            viewModel.loadAiQuotaIfNeeded()
            viewModel.loadCnDirectIfNeeded()
        }
    }

    // 「下载进度通知」那一行。状态的真源在系统里（权限 + 应用级开关 + 渠道开关），
    // 所以**从系统设置回来必须重算** —— 见 `rememberNotificationsAllowed`。
    val context = LocalContext.current
    val notifAllowed = rememberNotificationsAllowed()
    val notifPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* 状态由 `rememberNotificationsAllowed` 在 ON_RESUME 重算，这里不用管 */ }

    // 检查更新。VM 由 `AppNavHost` 建一次（弹层渲染也在那边），这里只读提示文案。
    val updateMessage by updateViewModel.message.collectAsStateWithLifecycle()

    // 「已是最新版本」「检查更新失败」走全局提示条。⚠️ 更新弹层是独立 window，
    // **会盖住提示条**（见 `AppNotifier` 的 KDoc）—— 所以这些文案只在没弹层时才有，
    // `check()` 那边保证了两者不会同时发生。
    val notify = LocalNotifier.current
    LaunchedEffect(updateMessage?.id) {
        val text = updateMessage?.text ?: return@LaunchedEffect
        notify(text)
        updateViewModel.consumeMessage()
    }

    // 「显示级别」抽屉的显示状态
    var workModeSheet by remember { mutableStateOf(false) }
    var dohSheet by remember { mutableStateOf(false) }
    var historyLimitSheet by remember { mutableStateOf(false) }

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
            item("title") {
                Text(
                    text = "设置",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = Spacing.sm, bottom = Spacing.xs),
                )
            }

            item("account") {
                AccountHeaderCard(
                    account = account,
                    aiQuota = aiQuota,
                    cnDirect = cnDirect,
                    viewModel = viewModel,
                    onOpenAccount = { onOpenSection(SettingsSection.ACCOUNT) },
                )
            }

            item("appearance") {
                SettingsGroup {
                    SettingsCard(SettingsCardPosition.FIRST) {
                        SettingsRow(
                            title = "主题",
                            icon = Icons.Outlined.Palette,
                            valueText = themeSummary(themeSource, themeMode),
                            onClick = { onOpenSection(SettingsSection.THEME) },
                        )
                    }
                    SettingsCard(SettingsCardPosition.MIDDLE) {
                        SettingsDropdownRow(
                            title = "显示级别",
                            icon = Icons.Outlined.Visibility,
                            options = WorkMode.entries.map { SettingsOption(label = it.label) },
                            selectedIndex = WorkMode.entries.indexOf(workMode),
                            onSelect = { viewModel.setWorkMode(WorkMode.entries[it]) },
                            expanded = workModeSheet,
                            onExpandedChange = { workModeSheet = it },
                        )
                    }
                    SettingsCard(SettingsCardPosition.LAST) {
                        SettingsSwitchRow(
                            title = "应用内置字体",
                            icon = Icons.Outlined.TextFields,
                            checked = bundledFont,
                            onCheckedChange = viewModel::setBundledFont,
                        )
                    }
                }
            }

            item("reader") {
                SettingsGroup {
                    SettingsCard(SettingsCardPosition.FIRST) {
                        SettingsRow(
                            title = "阅读设置",
                            icon = Icons.AutoMirrored.Outlined.ChromeReaderMode,
                            valueText = readerModeLabel(readerMode),
                            onClick = { onOpenSection(SettingsSection.READER) },
                        )
                    }
                    SettingsCard(SettingsCardPosition.LAST) {
                        SettingsDropdownRow(
                            title = "搜索历史",
                            icon = Icons.Outlined.History,
                            options = SearchHistoryLimit.entries.map { SettingsOption(label = it.label) },
                            selectedIndex = SearchHistoryLimit.entries.indexOf(searchHistoryLimit),
                            onSelect = { viewModel.setSearchHistoryLimit(SearchHistoryLimit.entries[it]) },
                            expanded = historyLimitSheet,
                            onExpandedChange = { historyLimitSheet = it },
                        )
                    }
                }
            }

            item("privacy") {
                SettingsGroup {
                    SettingsCard(SettingsCardPosition.FIRST) {
                        SettingsRow(
                            title = "启动密码",
                            icon = Icons.Outlined.Password,
                            valueText = lockState.summary(),
                            onClick = { onOpenSection(SettingsSection.APP_LOCK) },
                        )
                    }
                    SettingsCard(SettingsCardPosition.MIDDLE) {
                        SettingsRow(
                            title = "代理检测",
                            icon = Icons.Outlined.Shield,
                            valueText = if (proxyGuard) "已开启" else "已关闭",
                            onClick = { onOpenSection(SettingsSection.PROXY_GUARD) },
                        )
                    }
                    SettingsCard(SettingsCardPosition.LAST) {
                        SettingsRow(
                            title = "隐私保护",
                            icon = Icons.Outlined.Lock,
                            onClick = { onOpenSection(SettingsSection.PRIVACY) },
                        )
                    }
                }
            }

            item("network") {
                SettingsGroup {
                    SettingsCard(SettingsCardPosition.FIRST) {
                        SettingsRow(
                            title = "切换线路",
                            icon = Icons.Outlined.Dns,
                            onClick = { onOpenSection(SettingsSection.LINES) },
                        )
                    }
                    SettingsCard(SettingsCardPosition.LAST) {
                        SettingsDropdownRow(
                            title = "DoH",
                            icon = Icons.Outlined.Security,
                            options = DohProvider.entries.map { SettingsOption(label = it.label) },
                            selectedIndex = DohProvider.entries.indexOf(dohProvider),
                            onSelect = { viewModel.setDohProvider(DohProvider.entries[it]) },
                            expanded = dohSheet,
                            onExpandedChange = { dohSheet = it },
                        )
                    }
                }
            }

            item("storage") {
                SettingsGroup {
                    SettingsCard(SettingsCardPosition.FIRST) {
                        SettingsRow(
                            title = "下载位置",
                            icon = Icons.Outlined.FolderOpen,
                            valueText = if (downloadLocation.migration != null) {
                                "迁移中…"
                            } else {
                                downloadKindLabel(downloadLocation.treeUri)
                            },
                            onClick = { onOpenSection(SettingsSection.DOWNLOAD_LOCATION) },
                        )
                    }
                    SettingsCard(SettingsCardPosition.MIDDLE) {
                        SettingsRow(
                            title = "存储管理",
                            icon = Icons.Outlined.Storage,
                            valueText = if (cacheLimitMb >= 1024) {
                                "上限 ${cacheLimitMb / 1024} GB"
                            } else {
                                "上限 $cacheLimitMb MB"
                            },
                            onClick = { onOpenSection(SettingsSection.STORAGE) },
                        )
                    }
                    SettingsCard(SettingsCardPosition.LAST) {
                        SettingsRow(
                            title = "下载进度通知",
                            icon = Icons.Outlined.Notifications,
                            valueText = if (notifAllowed) "已开启" else "未开启",
                            onClick = {
                                if (needsNotificationAsk(context)) {
                                    notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    openNotificationSettings(context)
                                }
                            },
                        )
                    }
                }
            }

            item("backup") {
                SettingsGroup {
                    SettingsCard(SettingsCardPosition.SINGLE) {
                        SettingsRow(
                            title = "WebDAV 备份",
                            icon = Icons.Outlined.CloudSync,
                            valueText = if (webdavSettings.enabled) "已开启" else "已关闭",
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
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
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (account is AccountState.LoggedIn) {
                            VipBadge(active = isAccountVip(aiQuota, cnDirect))
                        }
                    }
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

/** 账号 VIP 徽章：开通亮起主色，未开通呈中性灰态。 */
@Composable
internal fun VipBadge(
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val bg by animateColorAsState(
        targetValue = if (active) scheme.primary.copy(alpha = 0.14f) else scheme.outlineVariant.copy(alpha = 0.45f),
        animationSpec = Motion.fade(),
        label = "vip-badge-bg",
    )
    val border by animateColorAsState(
        targetValue = if (active) scheme.primary.copy(alpha = 0.36f) else scheme.outlineVariant,
        animationSpec = Motion.fade(),
        label = "vip-badge-border",
    )
    val fg by animateColorAsState(
        targetValue = if (active) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.6f),
        animationSpec = Motion.fade(),
        label = "vip-badge-fg",
    )
    Surface(
        modifier = modifier,
        shape = AppShapes.Button,
        color = bg,
        border = BorderStroke(Spacing.divider, border),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.hairline),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.hairline),
        ) {
            Icon(
                imageVector = Icons.Filled.WorkspacePremium,
                contentDescription = if (active) "已开通 VIP" else "未开通 VIP",
                tint = fg,
                modifier = Modifier.size(Sizes.IconInline),
            )
            Text(
                text = "VIP",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = fg,
            )
        }
    }
}

/** 额度进度条：胶囊圆角、`Sizes.ProgressSlot` 高，无数据时显示空轨道。 */
@Composable
internal fun AiQuotaProgressBar(
    progress: Float?,
    modifier: Modifier = Modifier,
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
                    .background(MaterialTheme.colorScheme.primary),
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
private fun readerModeLabel(mode: ReaderMode): String = when (mode) {
    ReaderMode.VERTICAL -> "滑动"
    ReaderMode.SINGLE -> "单页"
    ReaderMode.DOUBLE -> "双页"
}

/**
 * ⚠️ [AppLockState.Unknown]（DataStore 尚未读取完成）不得写作「未设置」：
 * 会先显示错误值再跳变，应使用不会误读的占位符。
 */
private fun AppLockState.summary(): String = when (this) {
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

/**
 * 「下载进度通知」当前开没开。
 *
 * ⚠️ **不能只 `remember` 一次**：这个值住在系统设置里（权限 / 应用级开关 / `download`
 * 渠道开关三样），用户去设置页拨一下再回来，`remember` 是看不到的。所以挂 `ON_RESUME`
 * 重算 —— 手法同 `AppLockGate` 的 `DisposableEffect` + `LifecycleEventObserver`。
 */
@Composable
private fun rememberNotificationsAllowed(): Boolean {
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
