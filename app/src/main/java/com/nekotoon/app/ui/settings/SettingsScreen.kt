package com.nekotoon.app.ui.settings

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import com.nekotoon.app.ui.common.AiColorIcon
import com.nekotoon.app.ui.common.AiTranslateIcon
import com.nekotoon.app.ui.common.AppTopBar
import com.nekotoon.app.ui.common.LocalBottomBarOverlap
import com.nekotoon.app.ui.common.LocalNotifier
import com.nekotoon.app.ui.common.PillButton
import com.nekotoon.app.ui.common.SettingsCard
import com.nekotoon.app.ui.common.SettingsCardPosition
import com.nekotoon.app.ui.common.sectionMorphKey
import com.nekotoon.app.ui.common.SettingsGroup
import com.nekotoon.app.ui.common.SettingsOption
import com.nekotoon.app.ui.common.SettingsOptionSheet
import com.nekotoon.app.ui.common.SettingsRow
import com.nekotoon.app.ui.common.SettingsSwitchRow
import com.nekotoon.app.ui.common.UserAvatar
import com.nekotoon.app.ui.common.label
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.LocalUiStyle
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.cardContainer
import com.nekotoon.app.ui.theme.isClean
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

    LaunchedEffect(account) {
        if (account is AccountState.LoggedIn) {
            viewModel.loadAiQuotaIfNeeded()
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

    val isClean = LocalUiStyle.current.isClean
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
            if (isClean) {
                item("title") {
                    Text(
                        text = "设置",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = Spacing.sm, bottom = Spacing.xs),
                    )
                }
            }

            item("account") {
                AccountHeaderCard(
                    account = account,
                    aiQuota = aiQuota,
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
                            subtitle = "深浅模式与配色",
                            valueText = themeSummary(themeSource, themeMode),
                            onClick = { onOpenSection(SettingsSection.THEME) },
                            morphKey = sectionMorphKey(SettingsSection.THEME.id),
                        )
                    }
                    SettingsCard(SettingsCardPosition.MIDDLE) {
                        // 三个互斥选项使用抽屉；解释性文字见 `workModeOptions`
                        SettingsRow(
                            title = "显示级别",
                            icon = Icons.Outlined.Visibility,
                            subtitle = "公共场合遮住封面",
                            valueText = workMode.label,
                            onClick = { workModeSheet = true },
                        )
                    }
                    SettingsCard(SettingsCardPosition.LAST) {
                        SettingsSwitchRow(
                            title = "应用内置字体",
                            icon = Icons.Outlined.TextFields,
                            // 开关本身已表达状态，副标题只说「开」是什么意思 ——
                            // 同下面「最近任务隐藏内容」。字体名写出来是因为
                            // 「内置的是什么字体」是这一行唯一能被质疑的点。
                            subtitle = "使用 NekoToon Serif",
                            checked = bundledFont,
                            onCheckedChange = viewModel::setBundledFont,
                        )
                    }
                }
            }

            item("reader") {
                SettingsGroup {
                    SettingsCard(SettingsCardPosition.FIRST) {
                        // 只报**阅读方式**这一档：三个默认值里它是最常改的一个，
                        // 三样一起报会把标题挤没（`valueText` 上限 120dp）。
                        SettingsRow(
                            title = "阅读设置",
                            icon = Icons.AutoMirrored.Outlined.ChromeReaderMode,
                            subtitle = "阅读方式、画质、翻页与启动页",
                            valueText = readerModeLabel(readerMode),
                            onClick = { onOpenSection(SettingsSection.READER) },
                            morphKey = sectionMorphKey(SettingsSection.READER.id),
                        )
                    }
                    SettingsCard(SettingsCardPosition.LAST) {
                        // 只有三档固定值，用抽屉而不开二级页（同下面「DoH」）。
                        SettingsRow(
                            title = "搜索历史",
                            icon = Icons.Outlined.History,
                            subtitle = "搜索页最多保留的条数",
                            valueText = searchHistoryLimit.label,
                            onClick = { historyLimitSheet = true },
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
                            subtitle = "打开应用时验证身份",
                            valueText = lockState.summary(),
                            onClick = { onOpenSection(SettingsSection.APP_LOCK) },
                            morphKey = sectionMorphKey(SettingsSection.APP_LOCK.id),
                        )
                    }
                    SettingsCard(SettingsCardPosition.MIDDLE) {
                        // ⚠️ **保留二级页，不内联为开关**：页面内还有 VPN / HTTP 代理的
                        // 实时读数与「重新检测」按钮，以及一段必须存在的说明
                        // （「路由器上做的转发此处检测不到」）—— 缺少该说明会导致用户
                        // 将「未开启」误判为「未使用代理」。
                        SettingsRow(
                            title = "代理检测",
                            icon = Icons.Outlined.Shield,
                            subtitle = "启动时检查 VPN 与代理",
                            valueText = if (proxyGuard) "已开启" else "已关闭",
                            onClick = { onOpenSection(SettingsSection.PROXY_GUARD) },
                            morphKey = sectionMorphKey(SettingsSection.PROXY_GUARD.id),
                        )
                    }
                    SettingsCard(SettingsCardPosition.LAST) {
                        // 两项（最近任务隐藏 / 禁止截图）合并进一张二级页，本行只留入口。
                        SettingsRow(
                            title = "隐私保护",
                            icon = Icons.Outlined.Lock,
                            subtitle = "最近任务隐藏与禁止截图",
                            onClick = { onOpenSection(SettingsSection.PRIVACY) },
                            morphKey = sectionMorphKey(SettingsSection.PRIVACY.id),
                        )
                    }
                }
            }

            item("network") {
                SettingsGroup {
                    SettingsCard(SettingsCardPosition.FIRST) {
                        // ⚠️ **不传 `valueText`**：`host · 裸域名` 组合过长，会使该行布局变形。
                        SettingsRow(
                            title = "切换线路",
                            icon = Icons.Outlined.Dns,
                            subtitle = "接口与图片的访问线路",
                            onClick = { onOpenSection(SettingsSection.LINES) },
                            morphKey = sectionMorphKey(SettingsSection.LINES.id),
                        )
                    }
                    SettingsCard(SettingsCardPosition.LAST) {
                        // 五项固定单选，用抽屉而不开二级页
                        SettingsRow(
                            title = "DoH",
                            icon = Icons.Outlined.Security,
                            subtitle = "加密 DNS 解析",
                            valueText = dohProvider.label,
                            onClick = { dohSheet = true },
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
                            subtitle = "作品下载到哪里",
                            // 只报**档位**，不报路径：路径是长字符串，会把标题挤没，
                            // 而它只在二级页里读得懂（那一页的副标题就是路径）。
                            // ⚠️ 「迁移中…」必须盖过档位 —— 迁移期间 store 还指着**源**，
                            // 这时报新档位是假话。
                            valueText = if (downloadLocation.migration != null) {
                                "迁移中…"
                            } else {
                                downloadKindLabel(downloadLocation.treeUri)
                            },
                            onClick = { onOpenSection(SettingsSection.DOWNLOAD_LOCATION) },
                            morphKey = sectionMorphKey(SettingsSection.DOWNLOAD_LOCATION.id),
                        )
                    }
                    SettingsCard(SettingsCardPosition.MIDDLE) {
                        SettingsRow(
                            title = "存储管理",
                            icon = Icons.Outlined.Storage,
                            subtitle = "缓存占用与清理",
                            // ⚠️ 仅报告**上限**，不报告实际占用：统计需递归扫描目录，在二级页内执行。
                            valueText = "上限 ${cacheLimitMb} MB",
                            onClick = { onOpenSection(SettingsSection.STORAGE) },
                            morphKey = sectionMorphKey(SettingsSection.STORAGE.id),
                        )
                    }
                    SettingsCard(SettingsCardPosition.LAST) {
                        // 用 `SettingsRow` 而不是开关：通知开关的真正归属在系统设置里，
                        // App 侧关不掉它 —— 做成开关就是个假控件。这里只报状态 + 给入口。
                        SettingsRow(
                            title = "下载进度通知",
                            icon = Icons.Outlined.Notifications,
                            subtitle = "在通知栏显示下载进度",
                            valueText = if (notifAllowed) "已开启" else "未开启",
                            onClick = {
                                // ⚠️ 顺序：还能问就先问（系统会弹框），问不出来才跳系统设置 ——
                                // 被永久拒绝之后 `shouldShowRequestPermissionRationale` 是 false
                                // 而权限仍未授予，`launch` 只会静默回调，那时再去设置页才有意义。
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
                            subtitle = "备份到自己的服务器",
                            // 只报「开没开」。备份成功/失败/还没填完这些只在二级页说 ——
                            // 主页这一行要一眼看完，塞进「上次备份 3 天前 · 建议备份」这种
                            // 摘要会把标题挤没，也让人以为这一行能直接备份。
                            valueText = if (webdavSettings.enabled) "已开启" else "已关闭",
                            onClick = { onOpenSection(SettingsSection.WEBDAV) },
                            morphKey = sectionMorphKey(SettingsSection.WEBDAV.id),
                        )
                    }
                }
            }

            item("about") {
                SettingsGroup {
                    // 这一组原本是四张卡（自动检查更新 / GitHub / 错误日志 / 开源许可）。
                    // 全部搬进「关于」二级页（FlClash 的 `AboutView` 那个形态），主页只留入口。
                    SettingsCard(SettingsCardPosition.SINGLE) {
                        SettingsRow(
                            title = SettingsSection.ABOUT.title,
                            icon = Icons.Outlined.Info,
                            subtitle = "版本、更新与开源许可",
                            onClick = { onOpenSection(SettingsSection.ABOUT) },
                            morphKey = sectionMorphKey(SettingsSection.ABOUT.id),
                        )
                    }
                }
            }
        }
    }

    if (workModeSheet) {
        SettingsOptionSheet(
            title = "显示级别",
            options = workModeOptions(),
            selectedIndex = WorkMode.entries.indexOf(workMode),
            onSelect = { viewModel.setWorkMode(WorkMode.entries[it]) },
            onDismiss = { workModeSheet = false },
        )
    }

    if (dohSheet) {
        SettingsOptionSheet(
            title = "DoH",
            options = DohProvider.entries.map { SettingsOption(label = it.label) },
            selectedIndex = DohProvider.entries.indexOf(dohProvider),
            onSelect = { viewModel.setDohProvider(DohProvider.entries[it]) },
            onDismiss = { dohSheet = false },
            footnote = DOH_HELP,
        )
    }

    if (historyLimitSheet) {
        SettingsOptionSheet(
            title = "搜索历史",
            options = SearchHistoryLimit.entries.map { SettingsOption(label = it.label) },
            selectedIndex = SearchHistoryLimit.entries.indexOf(searchHistoryLimit),
            onSelect = { viewModel.setSearchHistoryLimit(SearchHistoryLimit.entries[it]) },
            onDismiss = { historyLimitSheet = false },
            footnote = HISTORY_LIMIT_HELP,
        )
    }
}

/**
 * DoH 抽屉的脚注。原本挂在二级页顶栏的 ⓘ 里，那一页取消后挪到这里。
 *
 * ⚠️ 第二句不能删：图片域名不可达是**域名本身不存在**，不是 DNS 被污染，
 * 与本页的设置无关 —— 不说明的话，换了 DoH 仍加载不出封面会被当成这项没生效。
 */
private const val DOH_HELP =
    "仅当系统 DNS 解析失败时用它兜底。\n" +
        "图片域名本来就不存在于 DNS，走的是「切换线路」里的域名替换，与这里无关。"

/**
 * 搜索历史抽屉的脚注。
 *
 * ⚠️ 不能删：调小档位是**立刻删数据**的动作，不先说明的话，用户点完才发现一部分
 * 搜索历史没了 —— 同 `DownloadLocationScreen` 那几条数据后果的写法。
 */
private const val HISTORY_LIMIT_HELP =
    "调小档位会立刻删掉超出的记录，删的是最早搜过的那些。"

/**
 * 设置页顶部的**账号卡**：头像 + 用户名 + 登录 / 退出。
 *
 * 替换了原来那张「应用名 + 版本号 + 插画」信息卡 —— 版本号与检查更新都在「关于」页，
 * 这一格留给身份。
 *
 * ⚠️ 未登录时头像走 [UserAvatar] 的默认「人」图标（它同时是加载失败态），
 * 不要自己再画一个占位圆，否则与投稿者页的头像长相不一致。
 *
 * ⚠️ 整张卡可点（进账号页）；「登录 / 退出」是独立的胶囊，点它不会冒泡到卡片。
 */
@Composable
private fun AccountHeaderCard(
    account: AccountState,
    aiQuota: AiQuotaUiState,
    viewModel: SettingsViewModel,
    onOpenAccount: () -> Unit,
) {
    var confirmLogout by remember { mutableStateOf(false) }
    val cardShape = AppShapes.GroupCard

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape),
        shape = cardShape,
        color = MaterialTheme.colorScheme.cardContainer,
        border = BorderStroke(Sizes.Stroke, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenAccount),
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
                            AccountState.LoggedOut -> "登录后使用 AI 翻译与 AI 上色"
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
                        onClick = onOpenAccount,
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
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
                AccountQuotaStrip(aiQuota)
            }
        }
    }

    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text("退出登录") },
            text = {
                Text(
                    "退出后 AI 翻译与 AI 上色需要重新登录才能使用。" +
                        "本机的收藏、分组和阅读进度不受影响。",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmLogout = false
                        viewModel.logoutAccount()
                    },
                ) { Text("退出") }
            },
            dismissButton = {
                TextButton(onClick = { confirmLogout = false }) { Text("取消") }
            },
        )
    }
}

/** 登录后在账号卡底部竖排展示 AI 翻译与 AI 上色可用额度及进度条。 */
@Composable
private fun AccountQuotaStrip(quota: AiQuotaUiState) {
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
 * 「显示级别」的选项。
 *
 * ⚠️ 「马赛克」那条**不再提原图仍会缓存**（用户 2026-09-20 明确要求删掉）。
 * 「马赛克」与「不出图」的差别现在只由后者自己那句话（「不下载任何图片」）承担 ——
 * 首次启动那个向导（`WorkModeDialog`）里还留着完整说明，顾虑「本机不能留东西」的人
 * 在那里仍看得见。
 */
private fun workModeOptions(): List<SettingsOption> = listOf(
    SettingsOption(label = WorkMode.OFF.label, description = "正常加载图片"),
    SettingsOption(
        label = WorkMode.MOSAIC.label,
        description = "封面打码、标题脱敏。",
    ),
    SettingsOption(
        label = WorkMode.NO_IMAGES.label,
        description = "不下载任何图片。",
    ),
)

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
