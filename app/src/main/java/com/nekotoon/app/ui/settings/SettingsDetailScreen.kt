package com.nekotoon.app.ui.settings

import com.nekotoon.app.ui.reader.readerModeOptions
import com.nekotoon.app.ui.reader.readerModeSelection
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.BrightnessAuto
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nekotoon.app.data.net.CnDirectPrefs
import com.nekotoon.app.data.net.CnDirectState
import com.nekotoon.app.data.prefs.AppLockState
import com.nekotoon.app.data.prefs.AutoSpeed
import com.nekotoon.app.data.prefs.ReaderDirection
import com.nekotoon.app.data.prefs.ReaderMode
import com.nekotoon.app.data.prefs.SearchHistoryLimit
import com.nekotoon.app.data.prefs.StartTab
import com.nekotoon.app.data.prefs.ThemeColorSpec
import com.nekotoon.app.data.prefs.ThemeMode
import com.nekotoon.app.data.prefs.ThemeSource
import com.nekotoon.app.data.repo.AccountState
import com.nekotoon.app.data.repo.AccountUser
import com.nekotoon.app.ui.common.AccountLoginDialog
import com.nekotoon.app.ui.common.AiColorIcon
import com.nekotoon.app.ui.common.AiTranslateIcon
import com.nekotoon.app.ui.common.AppDialog
import com.nekotoon.app.ui.common.SettingsTopBar
import com.nekotoon.app.ui.common.CapsuleSegmentedButton
import com.nekotoon.app.ui.common.EmptyBox
import com.nekotoon.app.ui.common.IconButtonSurface
import com.nekotoon.app.ui.common.PageActionButton
import com.nekotoon.app.ui.common.PrimaryButton
import com.nekotoon.app.ui.common.RowSubtitle
import com.nekotoon.app.ui.common.SecondaryButton
import com.nekotoon.app.ui.common.SegmentOption
import com.nekotoon.app.ui.common.PillButton
import com.nekotoon.app.ui.common.SettingsActionRow
import com.nekotoon.app.ui.common.SettingsCard
import com.nekotoon.app.ui.common.SettingsCardPosition
import com.nekotoon.app.ui.common.SettingsContentCard
import com.nekotoon.app.ui.common.SettingsDropdownRow
import com.nekotoon.app.ui.common.SettingsGroup
import com.nekotoon.app.ui.common.SettingsHeaderCard
import com.nekotoon.app.ui.common.SettingsOption
import com.nekotoon.app.ui.common.SettingsRow
import com.nekotoon.app.ui.common.SettingsSubPageScaffold
import com.nekotoon.app.ui.common.SettingsSwitchRow
import com.nekotoon.app.ui.common.SettingsValueBadge
import com.nekotoon.app.ui.common.UserAvatar
import com.nekotoon.app.ui.common.formatBytes
import com.nekotoon.app.ui.common.toUiError
import com.nekotoon.app.ui.lock.LockSetupScreen
import com.nekotoon.app.ui.lock.rememberBiometricUnlock
import com.nekotoon.app.ui.update.UpdateViewModel
import com.nekotoon.app.ui.theme.LocalThemeReveal
import com.nekotoon.app.ui.theme.PaletteStyles
import com.nekotoon.app.ui.theme.PresetSeeds
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.paletteStyleOf
import com.nekotoon.app.ui.theme.tabletLayout
import com.nekotoon.app.ui.theme.themeRevealOrigin

/**
 * 设置二级页的分发。每个分支对应一个独立页面，各页自带头栏（返回 + 标题 + 自身动作）。
 *
 * 顶栏由**各页自行绘制**，不在此统一绘制：网络类页面右上角需放置 ⓘ 与 ↻，
 * 外观类页面不需要，动作项本身不同。
 */
@Composable
fun SettingsDetailScreen(
    section: SettingsSection,
    viewModel: SettingsViewModel,
    /** 更新页 / 关于页要用（检查更新、自动检查开关），与 pager 第 4 页共用同一个实例。 */
    updateViewModel: UpdateViewModel,
    /** 二级页之间互跳（「关于」里的错误日志 / 开源与字体许可）。 */
    onOpenSection: (SettingsSection) -> Unit,
    onBack: () -> Unit,
    /** 存储页的「去下载页管理」，跳转意图由宿主传入，同 `AppNavHost` 惯例。 */
    onOpenDownloads: () -> Unit,
    /** 备份页的「从备份恢复」，同上 —— 它是一条独立的二级页。 */
    onOpenRestore: () -> Unit,
    /** 备份页的「选择文件夹」。 */
    onOpenFolderPicker: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize()) {
        when (section) {
            SettingsSection.THEME -> ThemeSection(viewModel, onBack)
            SettingsSection.ACCOUNT -> AccountSection(viewModel, onOpenSection, onBack)
            SettingsSection.CONTENT_BLOCKS -> ContentBlockScreen(viewModel, onBack)
            SettingsSection.EDIT_PROFILE -> EditProfileScreen(viewModel, onBack)
            SettingsSection.READER -> ReaderSection(viewModel, onBack)
            SettingsSection.APP_LOCK -> AppLockSection(viewModel, onBack)
            SettingsSection.PROXY_GUARD -> ProxyGuardSection(viewModel, onBack)
            SettingsSection.PRIVACY -> PrivacySection(viewModel, onOpenSection, onBack)
            SettingsSection.ABOUT -> AboutSection(viewModel, updateViewModel, onOpenSection, onBack)
            SettingsSection.LINES -> LinesSection(viewModel, onBack)
            SettingsSection.STORAGE -> StorageScreen(
                viewModel = viewModel,
                onBack = onBack,
                onOpenDownloads = onOpenDownloads,
                onOpenDownloadLocation = { onOpenSection(SettingsSection.DOWNLOAD_LOCATION) },
            )
            SettingsSection.DOWNLOAD_LOCATION -> DownloadLocationScreen(viewModel, onBack)
            SettingsSection.WEBDAV ->
                WebdavBackupScreen(viewModel, onBack, onOpenRestore, onOpenFolderPicker)
            SettingsSection.WEBDAV_RESTORE -> WebdavRestoreScreen(viewModel, onBack)
            SettingsSection.WEBDAV_FOLDER -> WebdavFolderScreen(viewModel, onBack)
            SettingsSection.LICENSE -> LicenseSection(onBack)
        SettingsSection.ERROR_LOG -> ErrorLogScreen(viewModel, onBack)
        }
    }
}

// ---------------- 账号 ----------------

/**
 * 账号详情页（已登录态展示账号信息与 AI 额度，未登录兜底经登录弹窗完成登录）。
 */
@Composable
private fun AccountSection(
    viewModel: SettingsViewModel,
    onOpenSection: (SettingsSection) -> Unit,
    onBack: () -> Unit,
) {
    val state by viewModel.account.collectAsStateWithLifecycle()
    var showLogin by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        SettingsTopBar(
            onBack = onBack,
            title = SettingsSection.ACCOUNT.title,
        )

        when (val current = state) {
            AccountState.Unknown -> AccountLoading()
            AccountState.LoggedOut -> EmptyBox(
                icon = Icons.Outlined.PersonOutline,
                title = "未登录",
                description = "登录后使用 AI 翻译与 AI 上色",
                action = {
                    PrimaryButton(onClick = { showLogin = true }) {
                        Text("登录")
                    }
                },
            )
            is AccountState.LoggedIn -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.lg)
                    .padding(bottom = Spacing.xl),
                verticalArrangement = Arrangement.spacedBy(Spacing.xxl),
            ) {
                LoggedInPanel(
                    user = current.user,
                    viewModel = viewModel,
                    onEditProfile = { onOpenSection(SettingsSection.EDIT_PROFILE) },
                    onLoggedOut = onBack,
                )
            }
        }
    }

    if (showLogin) {
        AccountLoginDialog(
            viewModel = viewModel,
            onDismiss = { showLogin = false },
        )
    }
}

/** 冷启动静默重登还在读本地凭据的那一瞬。 */
@Composable
private fun AccountLoading() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = Spacing.lg),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "正在读取账号状态…",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LoggedInPanel(
    user: AccountUser,
    viewModel: SettingsViewModel,
    onEditProfile: () -> Unit,
    onLoggedOut: () -> Unit,
) {
    val quota by viewModel.aiQuota.collectAsStateWithLifecycle()
    val cnDirect by viewModel.cnDirect.collectAsStateWithLifecycle()
    val cnDirectPrefs by viewModel.cnDirectPrefs.collectAsStateWithLifecycle()
    var confirmLogout by remember { mutableStateOf(false) }
    var pendingExchangeDays by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(user.uid) {
        viewModel.refreshAccountProfileIfNeeded()
        viewModel.loadAiQuotaIfNeeded()
        viewModel.loadCnDirectIfNeeded()
    }

    SettingsGroup {
        SettingsHeaderCard(
            position = SettingsCardPosition.FIRST,
            title = "个人资料",
            action = {
                PillButton(
                    text = "编辑",
                    onClick = onEditProfile,
                    height = Sizes.ChipSmall,
                )
            },
        )
        SettingsContentCard(
            position = SettingsCardPosition.MIDDLE,
            verticalPadding = Spacing.lg,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                UserAvatar(
                    url = user.avatar,
                    modifier = Modifier.size(Sizes.Avatar),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    Text(
                        text = user.username,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = user.psign.ifBlank { "未填写个人签名" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        SettingsCard(SettingsCardPosition.MIDDLE) {
            SettingsRow(title = "性别", valueText = user.sex.label)
        }
        if (user.account.isNotBlank()) {
            SettingsCard(SettingsCardPosition.MIDDLE) {
                SettingsRow(title = "账号", valueText = user.account)
            }
        }
        SettingsCard(SettingsCardPosition.LAST) {
            SettingsRow(
                title = "账号 ID",
                valueText = user.uid.takeIf { it > 0 }?.toString(),
            )
        }
    }

    SettingsGroup {
        SettingsHeaderCard(
            position = SettingsCardPosition.FIRST,
            title = "增值服务",
        )
        SettingsCard(SettingsCardPosition.MIDDLE) {
            SettingsRow(
                title = "AI 翻译月卡",
                subtitle = quota.translationPassSubtitle(),
                valueText = quota.translationPassStatusText(),
                valueEmphasis = quota.hasTranslationPass,
            )
        }
        SettingsCard(SettingsCardPosition.LAST) {
            SettingsRow(
                title = "直连加速月包",
                subtitle = cnDirect.packageSubtitle(),
                valueText = cnDirect.packageStatusText(),
                valueEmphasis = cnDirect.hasPkg && !cnDirect.expired,
            )
        }
    }

    AiQuotaGroup(
        quota = quota,
        onRefresh = viewModel::refreshAiQuota,
        onAskExchange = { days -> pendingExchangeDays = days },
    )

    CnDirectGroup(
        state = cnDirect,
        prefs = cnDirectPrefs,
        onRefresh = viewModel::refreshCnDirect,
        onProbe = viewModel::probeCnDirect,
        onSetEnabled = viewModel::setCnDirectEnabled,
        onSetThumb = viewModel::setCnDirectThumb,
        onSetWebp = viewModel::setCnDirectWebp,
        onSetOrig = viewModel::setCnDirectOrig,
        onSetDl = viewModel::setCnDirectDl,
    )

    PageActionButton(
        text = "退出登录",
        // 破坏性 / 中途取消走 tonal 实心，不用描边（设置页上空心会被读成不可点）。
        primary = false,
        onClick = { confirmLogout = true },
    )

    pendingExchangeDays?.let { days ->
        val rate = quota.color?.vip_day_rate ?: 10
        val validDays = quota.color?.exchange_valid_days ?: 7
        val gain = days * rate
        AppDialog(
            onDismissRequest = { pendingExchangeDays = null },
            title = "确认兑换上色额度",
            confirmText = "确认兑换",
            onConfirm = {
                pendingExchangeDays = null
                viewModel.exchangeMcolorQuota(days)
            },
            dismissText = "取消",
            onDismiss = { pendingExchangeDays = null },
        ) {
            Text(
                text = "消耗 $days 天翻译月卡，兑换 $gain 页上色额度（有效期 $validDays 天），不可撤销。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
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
                onLoggedOut()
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

/** 账号页的 AI 翻译 / AI 上色额度分组。 */
@Composable
private fun AiQuotaGroup(
    quota: AiQuotaUiState,
    onRefresh: () -> Unit,
    onAskExchange: (Int) -> Unit,
) {
    val color = quota.color
    val mtr = quota.mtr
    val canExchange = quota.loaded && quota.colorMaint == 0 && (color?.vip_days ?: 0) >= 1

    SettingsGroup {
        SettingsHeaderCard(
            position = SettingsCardPosition.FIRST,
            title = "AI 额度",
            subtitle = when {
                quota.error != null -> quota.error
                quota.loading && !quota.loaded -> "读取中…"
                else -> null
            },
            action = {
                PillButton(
                    text = if (quota.loading) "刷新中" else "刷新",
                    onClick = onRefresh,
                    enabled = !quota.loading,
                    height = Sizes.ChipSmall,
                )
            },
        )
        SettingsContentCard(SettingsCardPosition.MIDDLE) {
            val mtrSubtitle = when {
                quota.mtrMaint != 0 -> "维护中"
                mtr?.refill != null && mtr.refill > 0 -> "每日恢复 ${mtr.refill} 页"
                else -> null
            }
            AiQuotaMetricBlock(
                icon = AiTranslateIcon,
                title = "AI 翻译",
                valueText = quota.mtrSummaryText(),
                progress = quota.mtrProgress(),
                subtitle = mtrSubtitle,
            )
        }
        SettingsContentCard(
            position = if (canExchange) SettingsCardPosition.MIDDLE else SettingsCardPosition.LAST,
        ) {
            val colorSubtitle = when {
                quota.colorMaint != 0 -> "维护中"
                color != null -> buildString {
                    val free = color.free ?: 0
                    val paid = color.paid ?: 0
                    append("免费 $free · 兑换 $paid")
                    if (paid > 0) {
                        val expireDate = color.paid_expire_date.orEmpty()
                        val daysLeft = color.paid_days_left ?: 0
                        when {
                            daysLeft > 0 -> append(" · 剩 $daysLeft 天")
                            expireDate.isNotBlank() -> append(" · 至 $expireDate")
                        }
                    }
                }
                else -> null
            }
            AiQuotaMetricBlock(
                icon = AiColorIcon,
                title = "AI 上色",
                valueText = quota.colorSummaryText(),
                progress = quota.colorProgress(),
                subtitle = colorSubtitle,
            )
        }
        if (canExchange && color != null) {
            val vipDays = color.vip_days ?: 0
            val rate = color.vip_day_rate ?: 10
            val validDays = color.exchange_valid_days ?: 7
            SettingsContentCard(SettingsCardPosition.LAST) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    RowSubtitle(
                        text = "月卡剩 $vipDays 天 · 1 天换 $rate 页（$validDays 天）",
                        enabled = true,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        SecondaryButton(
                            onClick = { onAskExchange(1) },
                            enabled = !quota.exchanging,
                        ) { Text("换 1 天 (+$rate)") }
                        if (vipDays >= 3) {
                            SecondaryButton(
                                onClick = { onAskExchange(3) },
                                enabled = !quota.exchanging,
                            ) { Text("换 3 天 (+${rate * 3})") }
                        }
                    }
                }
            }
        }
    }
}

/** 账号页单条额度进度块：图标 + 标题 + 右侧数值、进度条、底部简短说明。 */
@Composable
private fun AiQuotaMetricBlock(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    valueText: String,
    progress: Float?,
    subtitle: String?,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = Spacing.xs),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(Sizes.IconRow),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        AiQuotaProgressBar(progress = progress)
        if (!subtitle.isNullOrBlank()) {
            RowSubtitle(text = subtitle, enabled = true)
        }
    }
}

/** 账号页的中国直连加速（VIP 图片通道）额度与分场景开关分组。 */
@Composable
private fun CnDirectGroup(
    state: CnDirectState,
    prefs: CnDirectPrefs,
    onRefresh: () -> Unit,
    onProbe: () -> Unit,
    onSetEnabled: (Boolean) -> Unit,
    onSetThumb: (Boolean) -> Unit,
    onSetWebp: (Boolean) -> Unit,
    onSetOrig: (Boolean) -> Unit,
    onSetDl: (Boolean) -> Unit,
) {
    val showControls = state.hasPkg && !state.expired
    val statusHint = when {
        state.error != null -> state.error.toUiError().message
        state.loading && !state.loaded -> "读取中…"
        !state.loaded -> null
        !state.serviceOn -> "维护中，已回落普通线路"
        state.expired && !state.hasPkg -> "已过期，当前走普通线路"
        !state.hasPkg -> "未开通，当前走普通线路"
        state.exhausted -> "流量已用尽，已回落普通线路"
        !prefs.enabled -> "已关闭，当前走普通线路"
        state.routeDirect -> "已生效 · 异常时自动回落普通线路"
        else -> "非大陆直连环境，已回落普通线路"
    }
    val metricSubtitle = if (state.hasPkg && state.quotaBytes > 0L) {
        buildString {
            append("已用 ${formatBytes(state.usedBytes)}")
            if (state.expireDate.isNotBlank()) append(" · 至 ${state.expireDate}")
        }
    } else {
        null
    }

    SettingsGroup {
        SettingsHeaderCard(
            position = SettingsCardPosition.FIRST,
            title = "直连加速",
            subtitle = statusHint,
            action = {
                PillButton(
                    text = if (state.loading) "刷新中" else "刷新",
                    onClick = onRefresh,
                    enabled = !state.loading,
                    height = Sizes.ChipSmall,
                )
            },
        )
        SettingsContentCard(
            position = if (showControls) SettingsCardPosition.MIDDLE else SettingsCardPosition.LAST,
        ) {
            AiQuotaMetricBlock(
                icon = Icons.Outlined.Bolt,
                title = "直连流量",
                valueText = state.quotaSummaryText(::formatBytes),
                progress = state.remainingProgress(),
                subtitle = metricSubtitle,
            )
        }
        if (showControls) {
            SettingsCard(SettingsCardPosition.MIDDLE) {
                SettingsSwitchRow(
                    title = "启用直连加速",
                    subtitle = "仅大陆直连且有额度时生效",
                    checked = prefs.enabled,
                    onCheckedChange = onSetEnabled,
                )
            }
            val canProbe = !state.probing &&
                (state.probeHost.isNotBlank() || state.host.isNotBlank())
            val probeBadge = when {
                state.probing -> "测速中…"
                state.probeRttMs == null -> "未测速"
                state.probeRttMs < 0L -> "非直连"
                else -> "${state.probeRttMs} ms"
            }
            SettingsCard(SettingsCardPosition.MIDDLE) {
                SettingsActionRow(
                    title = "节点测速",
                    icon = Icons.Outlined.Speed,
                    titleTrailing = { SettingsValueBadge(probeBadge) },
                    enabled = canProbe,
                    onClick = onProbe,
                )
            }
            SettingsCard(SettingsCardPosition.MIDDLE) {
                SettingsSwitchRow(
                    title = "封面缩略图",
                    subtitle = "1× 流量",
                    checked = prefs.thumb,
                    enabled = prefs.enabled,
                    onCheckedChange = onSetThumb,
                )
            }
            SettingsCard(SettingsCardPosition.MIDDLE) {
                SettingsSwitchRow(
                    title = "低画质阅读",
                    subtitle = "1× 流量",
                    checked = prefs.webp,
                    enabled = prefs.enabled,
                    onCheckedChange = onSetWebp,
                )
            }
            SettingsCard(SettingsCardPosition.MIDDLE) {
                SettingsSwitchRow(
                    title = "原图阅读",
                    subtitle = "2× 流量",
                    checked = prefs.orig,
                    enabled = prefs.enabled,
                    onCheckedChange = onSetOrig,
                )
            }
            SettingsCard(SettingsCardPosition.LAST) {
                SettingsSwitchRow(
                    title = "离线下载",
                    subtitle = "2× 流量",
                    checked = prefs.dl,
                    enabled = prefs.enabled,
                    onCheckedChange = onSetDl,
                )
            }
        }
    }
}

// ---------------- 外观 ----------------

/**
 * 主题页。取自 AVBox `ThemeSettingsPage`。
 *
 * 两组自上而下：
 * 1. 五件套 —— 主题模式 → 自定义主题开关 → 预设色卡 → 自定义颜色 → 配色风格。
 *    后三项在「自定义主题」关闭（= 跟随系统取色）时整卡置灰，见 [ThemeCard] 的 `enabled`。
 * 2. 液态玻璃（[GlassBlock]）—— 与配色来源无关，所以**不受**上面那个开关门禁。
 */
@Composable
private fun ThemeSection(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val source by viewModel.themeSource.collectAsStateWithLifecycle()
    val seedArgb by viewModel.themeSeed.collectAsStateWithLifecycle()
    val styleName by viewModel.themeStyle.collectAsStateWithLifecycle()
    val style = paletteStyleOf(styleName)
    val colorSpec by viewModel.themeColorSpec.collectAsStateWithLifecycle()
    val customSeeds by viewModel.customThemeSeeds.collectAsStateWithLifecycle()
    val bundledFont by viewModel.bundledFont.collectAsStateWithLifecycle()
    val chromeAutoHide by viewModel.chromeAutoHide.collectAsStateWithLifecycle()
    val immersiveView by viewModel.immersiveView.collectAsStateWithLifecycle()

    val isMonet = source == ThemeSource.SYSTEM
    val isCustom = !isMonet
    val monetAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    var pickerOpen by remember { mutableStateOf(false) }
    var styleDropdownOpen by remember { mutableStateOf(false) }
    var specDropdownOpen by remember { mutableStateOf(false) }

    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    SettingsSubPageScaffold(
        title = SettingsSection.THEME.title,
        onBack = onBack,
    ) {
            SettingsGroup {
                SettingsCard(SettingsCardPosition.FIRST) {
                    ThemePreviewBlock(immersive = immersiveView)
                }
                SettingsCard(SettingsCardPosition.LAST) {
                    SettingsSwitchRow(
                        title = "沉浸式视图",
                        subtitle = "首页顶部精选轮播与详情页全幅头图",
                        checked = immersiveView,
                        onCheckedChange = viewModel::setImmersiveView,
                    )
                }
            }

            SettingsGroup {
                SettingsCard(SettingsCardPosition.FIRST) {
                    SettingsSwitchRow(
                        title = "莫奈取色",
                        subtitle = if (monetAvailable) null else "需要 Android 12",
                        checked = isMonet && monetAvailable,
                        enabled = monetAvailable,
                        onCheckedChange = { checked ->
                            viewModel.setThemeSource(
                                if (checked) ThemeSource.SYSTEM else ThemeSource.CUSTOM,
                            )
                        },
                    )
                }
                ThemeCard(SettingsCardPosition.MIDDLE) {
                    ThemeModeRow(
                        current = themeMode,
                        currentDark = dark,
                        onSelect = viewModel::setThemeMode,
                    )
                }
                ThemeCard(SettingsCardPosition.MIDDLE) {
                    ColorDotsBlock(
                        isMonet = isMonet,
                        currentSeed = seedArgb,
                        customSeeds = customSeeds,
                        monetAvailable = monetAvailable,
                        onSelectMonet = { viewModel.setThemeSource(ThemeSource.SYSTEM) },
                        onSelectSeed = { argb ->
                            viewModel.setThemeSource(ThemeSource.CUSTOM)
                            viewModel.setThemeSeed(argb)
                        },
                        onRemoveCustomSeed = { argb ->
                            viewModel.removeCustomThemeSeed(argb)
                            if (seedArgb == argb) {
                                viewModel.setThemeSeed(PresetSeeds.first().second)
                            }
                        },
                        onAddCustom = { pickerOpen = true },
                    )
                }
                SettingsCard(SettingsCardPosition.MIDDLE) {
                    SettingsDropdownRow(
                        title = "配色风格",
                        options = PaletteStyles.map { SettingsOption(label = it.second) },
                        selectedIndex = PaletteStyles.indexOfFirst { it.first == style }.coerceAtLeast(0),
                        onSelect = { viewModel.setThemeStyle(PaletteStyles[it].first.name) },
                        expanded = styleDropdownOpen,
                        onExpandedChange = { styleDropdownOpen = it },
                        enabled = isCustom,
                    )
                }
                SettingsCard(SettingsCardPosition.LAST) {
                    SettingsDropdownRow(
                        title = "色彩规范",
                        options = ThemeColorSpec.entries.map { SettingsOption(label = it.label) },
                        selectedIndex = ThemeColorSpec.entries.indexOf(colorSpec),
                        onSelect = { viewModel.setThemeColorSpec(ThemeColorSpec.entries[it]) },
                        expanded = specDropdownOpen,
                        onExpandedChange = { specDropdownOpen = it },
                        enabled = isCustom,
                    )
                }
            }

            SettingsGroup {
                SettingsCard(SettingsCardPosition.FIRST) {
                    SettingsSwitchRow(
                        title = "应用内置字体",
                        subtitle = "使用 NekoToon Serif，关闭后跟随系统字体",
                        checked = bundledFont,
                        onCheckedChange = viewModel::setBundledFont,
                    )
                }
                SettingsCard(SettingsCardPosition.LAST) {
                    val tablet = tabletLayout
                    SettingsSwitchRow(
                        title = "随滚动收起底栏",
                        subtitle = if (tablet) "平板模式使用侧边导航栏" else null,
                        checked = !tablet && chromeAutoHide,
                        enabled = !tablet,
                        onCheckedChange = viewModel::setChromeAutoHide,
                    )
                }
            }
    }

    if (pickerOpen) {
        ThemeColorPickerSheet(
            initialColor = seedArgb,
            onConfirm = { argb -> viewModel.addCustomThemeSeed(argb) },
            onDismiss = { pickerOpen = false },
        )
    }
}

// ---------------- 阅读 ----------------

/**
 * 阅读设置。三组：
 * 1. 四件「怎么读」的默认值 —— 阅读质量 / 阅读方式 / 翻页方向 / 自动滚动速度。
 *    不加分区头卡，页标题已经说明（同主题页）。
 * 2. 翻页 —— 音量键在阅读器里做什么。
 * 3. 启动 —— 冷启动默认打开的那一页。
 *
 * ⚠️ 这里是**默认值**。阅读器弹层（Tune 图标）里改同样四项只对**本次阅读**生效，
 * 退出即还原 —— 阅读器那四个 setter 不写 DataStore，见 `ReaderViewModel.setMode`。
 */
@Composable
private fun ReaderSection(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val mode by viewModel.readerMode.collectAsStateWithLifecycle()
    val highSpeed by viewModel.readerHighSpeed.collectAsStateWithLifecycle()
    val direction by viewModel.readerDirection.collectAsStateWithLifecycle()
    val autoSpeed by viewModel.readerAutoSpeed.collectAsStateWithLifecycle()
    val volumeKey by viewModel.readerVolumeKey.collectAsStateWithLifecycle()
    val startTab by viewModel.startTab.collectAsStateWithLifecycle()
    val searchHistoryLimit by viewModel.searchHistoryLimit.collectAsStateWithLifecycle()

    var startSheet by remember { mutableStateOf(false) }
    var historyLimitSheet by remember { mutableStateOf(false) }

    // 上下滚动没有左右之分 —— 方向这一档没意义，整卡置灰。
    val directionApplies = mode != ReaderMode.VERTICAL

    SettingsSubPageScaffold(
        title = SettingsSection.READER.title,
        onBack = onBack,
    ) {
            SettingsGroup {
                // 这三张卡装的是**一行**（标签 + 分段），所以用 `SettingsContentCard` 的
                // 默认上下 8dp —— 内容 + 16 落在 64dp，与同页的行卡等高。
                // 主题页那种「一整块控件」才用 `ThemeCard` 的 16dp。
                SettingsContentCard(SettingsCardPosition.FIRST) {
                    ChoiceBlock(
                        title = "阅读质量",
                        options = listOf(
                            SegmentOption("原图", false),
                            SegmentOption("快速", true),
                        ),
                        selected = highSpeed,
                        onSelect = viewModel::setReaderHighSpeed,
                    )
                }
                SettingsContentCard(SettingsCardPosition.MIDDLE) {
                    ChoiceBlock(
                        title = "阅读方式",
                        options = readerModeOptions(),
                        selected = readerModeSelection(mode),
                        onSelect = viewModel::setReaderMode,
                    )
                }
                SettingsContentCard(SettingsCardPosition.MIDDLE, enabled = directionApplies) {
                    ChoiceBlock(
                        title = "翻页方向",
                        options = listOf(
                            SegmentOption("从左往右", ReaderDirection.LTR),
                            SegmentOption("从右往左", ReaderDirection.RTL),
                        ),
                        selected = direction,
                        enabled = directionApplies,
                        subtitle = if (directionApplies) null else "仅单页 / 双页生效",
                        onSelect = viewModel::setReaderDirection,
                    )
                }
                SettingsContentCard(SettingsCardPosition.LAST) {
                    ChoiceBlock(
                        title = "自动滚动速度",
                        options = AutoSpeed.entries.map { SegmentOption(it.label, it) },
                        selected = autoSpeed,
                        onSelect = viewModel::setReaderAutoSpeed,
                    )
                }
            }

            SettingsGroup {
                SettingsCard(SettingsCardPosition.SINGLE) {
                    SettingsSwitchRow(
                        title = "音量键翻页",
                        checked = volumeKey,
                        onCheckedChange = viewModel::setReaderVolumeKey,
                    )
                }
            }

            SettingsGroup {
                SettingsCard(SettingsCardPosition.FIRST) {
                    SettingsDropdownRow(
                        title = "默认打开的页面",
                        subtitle = "下次启动生效",
                        options = StartTab.entries.map { SettingsOption(label = it.label) },
                        selectedIndex = StartTab.entries.indexOf(startTab),
                        onSelect = { viewModel.setStartTab(StartTab.entries[it]) },
                        expanded = startSheet,
                        onExpandedChange = { startSheet = it },
                    )
                }
                SettingsCard(SettingsCardPosition.LAST) {
                    SettingsDropdownRow(
                        title = "搜索历史",
                        options = SearchHistoryLimit.entries.map { SettingsOption(label = it.label) },
                        selectedIndex = SearchHistoryLimit.entries.indexOf(searchHistoryLimit),
                        onSelect = { viewModel.setSearchHistoryLimit(SearchHistoryLimit.entries[it]) },
                        expanded = historyLimitSheet,
                        onExpandedChange = { historyLimitSheet = it },
                    )
                }
            }
    }
}

/**
 * 一行「标签 + 分段控件」：标签在左（标题 + 可选说明），分段贴内容宽靠右。
 *
 * 与阅读器弹层里那三行同一个版式；**不竖排** —— 竖排会把一行撑成两行，
 * 三张卡叠起来比同页的行卡高一截。
 *
 * ⚠️ 禁用时**不在文字上再叠一层 alpha**：外面那张卡已经把整卡降到 0.45，
 * 再叠 0.38 会淡到看不清。`enabled` 只用来**拦输入**（传给分段控件）。
 */
@Composable
private fun <T> ChoiceBlock(
    title: String,
    options: List<SegmentOption<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    enabled: Boolean = true,
    subtitle: String? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            // ⚠️ 标题**不用 `RowTitle`**：那个把字重覆盖回 Medium，而主题页的
            // `ThemeModeRow` 用的是 `titleMedium` 的原字重（SemiBold）。两处同源，
            // 要改就两边一起改。
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (subtitle != null) {
                // `enabled` 恒传 true：这里的「禁用」由外面那张卡的 0.45 表达。
                RowSubtitle(text = subtitle, enabled = true)
            }
        }
        CapsuleSegmentedButton(
            options = options,
            selectedValue = selected,
            onOptionSelected = onSelect,
            enabled = enabled,
            // 见参数说明：段是 `weight(1f)`，这里不关掉会把左边的标签挤成零宽
            fillWidth = false,
            modifier = Modifier.padding(start = Spacing.sm),
        )
    }
}

/**
 * 主题页里承载**非行内容**的卡片（分段控件、色卡网格、风格胶囊）。
 *
 * 几何取自 AVBox `ThemeSettingsPage.ThemeCard`：最小 64dp、垂直居中 ——
 * 与相邻的行卡片等高。等同于 [SettingsContentCard] 加一个 AVBox 的禁用档，
 * 外加**更松的上下内边距**（16dp，见下）。
 *
 * ⚠️ 禁用时降的是**整卡** 0.45（[com.nekotoon.app.ui.common.SettingsCardPosition] 一节
 * 记过的两档禁用态中的整卡档），不是行内文字的 0.38。
 * ⚠️ 但那一档**只改观感、不拦输入** —— 里面的分段控件必须自己再接一次 `enabled`。
 * ⚠️ 阅读设置页那三行也装分段控件，但它们只有**一行**，走的是 `SettingsContentCard`
 * 的默认 8dp（内容 + 16 落在 64dp，与行卡等高）。16dp 是给一整块控件留余量的，
 * 一行内容套上去会高出 8dp。
 */
@Composable
private fun ThemeCard(
    position: SettingsCardPosition,
    enabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    SettingsContentCard(
        position = position,
        enabled = enabled,
        // ⚠️ 这一页装的是一整块控件（分段控件 / 色卡网格 / 风格胶囊），比一行文字高得多，
        // 用默认那档 8dp 会显得元素被卡片四边夹住。**加的是卡片，不是元素** ——
        // 里面那些控件该多大还多大。
        verticalPadding = Spacing.lg,
        content = content,
    )
}

/**
 * 液态玻璃。**默认关** —— 玻璃每帧要把源层录进离屏图层再跑一遍折射 shader，
 * 代价只应该由主动打开它的用户付。
 *
 * 取自 AVBox `ThemeSettingsPage` 的液态玻璃那一组，但**只有一个总开关**：
 * 它那边是「底部导航 / 应用控件」两个作用域开关，本项目的玻璃面是写死的几处
 * （底栏、浮动小件、顶栏、阅读器两条栏），拆开关只会多出「开了一半」的中间态。
 *
 * ⚠️ 模糊要 Android 12（API 31）、折射要 13（API 33）。低于 12 时整组禁用 ——
 * 说明只写一次，就在头卡副标题里，别再往开关或滑杆行上搬。
 */
/** 深浅模式。三段互斥、需一眼看全，用分段控件而非抽屉。 */
@Composable
private fun ThemeModeRow(
    current: ThemeMode,
    currentDark: Boolean,
    onSelect: (ThemeMode) -> Unit,
) {
    val reveal = LocalThemeReveal.current
    val systemDark = isSystemInDarkTheme()
    val fallbackColor = MaterialTheme.colorScheme.background
    var controlTopLeft by remember { mutableStateOf(Offset.Zero) }
    var controlSize by remember { mutableStateOf(IntSize.Zero) }
    val options = listOf(
        SegmentOption("自动", ThemeMode.SYSTEM, Icons.Outlined.BrightnessAuto),
        SegmentOption("浅色", ThemeMode.LIGHT, Icons.Outlined.LightMode),
        SegmentOption("深色", ThemeMode.DARK, Icons.Outlined.DarkMode),
    )
    Column(Modifier.fillMaxWidth()) {
        Text(
            text = "主题模式",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        // 标题与下方控件之间 4dp，同 `RowSubtitle` 与标题的间距（全 App 只有一个「说明间距」）
        Spacer(Modifier.height(Spacing.xs))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned {
                    controlTopLeft = it.positionInWindow()
                    controlSize = it.size
                },
        ) {
            CapsuleSegmentedButton(
                options = options,
                selectedValue = current,
                onOptionSelected = { mode ->
                    val targetDark = when (mode) {
                        ThemeMode.SYSTEM -> systemDark
                        ThemeMode.LIGHT -> false
                        ThemeMode.DARK -> true
                    }
                    if (reveal == null) {
                        onSelect(mode)
                    } else {
                        reveal.request(
                            targetDark = targetDark,
                            currentDark = currentDark,
                            fallbackColor = fallbackColor,
                            // 从点中的那一段中心散开（NeriPlayer 同算法）。
                            // `startRadiusPx` 是像素几何，不是 dp 尺度。
                            originInWindow = themeRevealOrigin(
                                topLeft = controlTopLeft,
                                size = controlSize,
                                index = options.indexOfFirst { it.value == mode }.coerceAtLeast(0),
                                count = options.size,
                            ),
                            startRadiusPx = 1f,
                            apply = { onSelect(mode) },
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * 主题颜色圆点选择块：
 * - 第一颗为「自动取色（莫奈）」彩虹色轮圆点；
 * - 中间为内置预设色圆点 + 用户自定义添加的颜色圆点（长按用户色点可移除）；
 * - 最后一颗为「+」圆钮，打开取色器添加新预设。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorDotsBlock(
    isMonet: Boolean,
    currentSeed: Int,
    customSeeds: List<Int>,
    monetAvailable: Boolean,
    onSelectMonet: () -> Unit,
    onSelectSeed: (Int) -> Unit,
    onRemoveCustomSeed: (Int) -> Unit,
    onAddCustom: () -> Unit,
) {
    val presetSet = remember { PresetSeeds.map { it.second }.toSet() }
    val userSeeds = remember(customSeeds) { customSeeds.filterNot { it in presetSet } }

    Column(Modifier.fillMaxWidth()) {
        Text(
            text = "主题颜色",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(Spacing.md))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            if (monetAvailable) {
                MonetColorDot(
                    selected = isMonet,
                    onClick = onSelectMonet,
                )
            }

            PresetSeeds.forEach { (_, argb) ->
                SolidColorDot(
                    color = Color(argb),
                    selected = !isMonet && currentSeed == argb,
                    onClick = { onSelectSeed(argb) },
                )
            }

            userSeeds.forEach { argb ->
                SolidColorDot(
                    color = Color(argb),
                    selected = !isMonet && currentSeed == argb,
                    onClick = { onSelectSeed(argb) },
                    onLongClick = { onRemoveCustomSeed(argb) },
                )
            }

            Surface(
                modifier = Modifier
                    .size(Sizes.Swatch)
                    .clip(CircleShape)
                    .clickable(onClick = onAddCustom),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = "添加颜色",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(Sizes.IconRow),
                    )
                }
            }
        }
    }
}

@Composable
private fun MonetColorDot(
    selected: Boolean,
    onClick: () -> Unit,
) {
    val ringColor = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
    val innerGap = if (selected) Spacing.xs else 0.dp
    Box(
        modifier = Modifier
            .size(Sizes.Swatch)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                shape = CircleShape,
                color = Color.Transparent,
                border = BorderStroke(2.dp, ringColor),
            ) {}
        }
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerGap)
                .clip(CircleShape),
        ) {
            drawCircle(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        Color(0xFFE53935),
                        Color(0xFFFB8C00),
                        Color(0xFFFDD835),
                        Color(0xFF43A047),
                        Color(0xFF00ACC1),
                        Color(0xFF1E88E5),
                        Color(0xFF8E24AA),
                        Color(0xFFE53935),
                    ),
                ),
            )
        }
    }
}

@Composable
private fun SolidColorDot(
    color: Color,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    val ringColor = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
    val innerGap = if (selected) Spacing.xs else 0.dp
    Box(
        modifier = Modifier
            .size(Sizes.Swatch)
            .clip(CircleShape)
            .then(
                if (onLongClick != null) {
                    Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
                } else {
                    Modifier.clickable(onClick = onClick)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                shape = CircleShape,
                color = Color.Transparent,
                border = BorderStroke(2.dp, ringColor),
            ) {}
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerGap)
                .clip(CircleShape)
                .background(color),
        )
    }
}


// ---------------- 启动密码 ----------------

/**
 * 启动密码。整页即 `LockSetupScreen`，后者自带头栏，此处不再嵌套。
 *
 * ⚠️ 凭据尚未读取完成时仅绘制空头栏：`LockSetupScreen` 需依据 `current` 决定
 * 「先验证旧凭据」或「直接设置新凭据」。
 */
@Composable
private fun AppLockSection(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val lockState by viewModel.lockState.collectAsStateWithLifecycle()
    val lockBiometric by viewModel.lockBiometric.collectAsStateWithLifecycle()
    val biometric = rememberBiometricUnlock()

    if (lockState == AppLockState.Unknown) {
        Column(Modifier.fillMaxSize()) {
            SettingsTopBar(onBack = onBack, title = SettingsSection.APP_LOCK.title)
        }
    } else {
        LockSetupScreen(
            current = (lockState as? AppLockState.On)?.credential,
            biometricEnabled = lockBiometric,
            biometric = biometric,
            // ⚠️ 保存 / 关闭后**不弹回设置首页**：本页还有可做的事（设好密码接着开生物识别、
            // 关掉之后重新开），要离开由用户按返回。落盘是异步的，画面由 `lockState` 回流刷新。
            onSave = { method, secret -> viewModel.setAppLock(method, secret) },
            onDisable = { viewModel.clearAppLock() },
            onBiometricChange = viewModel::setLockBiometric,
            onBack = onBack,
        )
    }
}

// ---------------- 共用件 ----------------

/**
 * 顶栏的 ⓘ 按钮，点击打开对话框，承载**仅对排障有用、日常使用构成噪声**的说明。
 *
 * 走 [IconButtonSurface]（同 `AppTopBar` 的约定、同详情页顶栏那三枚）——
 * 普通 `IconButton` 没有底，孤零零一枚图标浮在顶栏上。
 */
@Composable
internal fun HelpDialogButton(text: String) {
    var open by remember { mutableStateOf(false) }

    IconButtonSurface(
        icon = Icons.Filled.Info,
        contentDescription = "说明",
        onClick = { open = true },
    )

    if (open) {
        AppDialog(
            onDismissRequest = { open = false },
            title = "说明",
            confirmText = "知道了",
            onConfirm = { open = false },
            dismissText = null,
            onDismiss = null,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
