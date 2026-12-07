package com.nekotoon.app.ui.settings

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.outlined.BrightnessAuto
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.materialkolor.PaletteStyle
import com.nekotoon.app.R
import com.nekotoon.app.data.prefs.AppLockState
import com.nekotoon.app.data.prefs.AutoSpeed
import com.nekotoon.app.data.prefs.GLASS_BLUR_RANGE
import com.nekotoon.app.data.prefs.GLASS_DISTORTION_RANGE
import com.nekotoon.app.data.prefs.GLASS_TRANSLUCENCY_RANGE
import com.nekotoon.app.data.prefs.GlassHighlight
import com.nekotoon.app.data.prefs.LockMethod
import com.nekotoon.app.data.prefs.ReaderDirection
import com.nekotoon.app.data.prefs.ReaderMode
import com.nekotoon.app.data.prefs.StartTab
import com.nekotoon.app.data.prefs.ThemeMode
import com.nekotoon.app.data.prefs.ThemeSource
import com.nekotoon.app.data.prefs.UiStyle
import com.nekotoon.app.data.repo.AccountState
import com.nekotoon.app.data.repo.AccountUser
import com.nekotoon.app.ui.common.AiColorIcon
import com.nekotoon.app.ui.common.AiTranslateIcon
import com.nekotoon.app.ui.common.AppTextButton
import com.nekotoon.app.ui.common.AppTopBar
import com.nekotoon.app.ui.common.CapsuleSegmentedButton
import com.nekotoon.app.ui.common.FilterChipButton
import com.nekotoon.app.ui.common.IconButtonSurface
import com.nekotoon.app.ui.common.PageActionButton
import com.nekotoon.app.ui.common.PrimaryButton
import com.nekotoon.app.ui.common.RowSubtitle
import com.nekotoon.app.ui.common.SecondaryButton
import com.nekotoon.app.ui.common.SegmentOption
import com.nekotoon.app.ui.common.PillButton
import com.nekotoon.app.ui.common.SettingsCard
import com.nekotoon.app.ui.common.SettingsCardPosition
import com.nekotoon.app.ui.common.SettingsContentCard
import com.nekotoon.app.ui.common.SettingsGroup
import com.nekotoon.app.ui.common.SettingsHeaderCard
import com.nekotoon.app.ui.common.SettingsOption
import com.nekotoon.app.ui.common.SettingsOptionSheet
import com.nekotoon.app.ui.common.SettingsRow
import com.nekotoon.app.ui.common.SettingsSliderRow
import com.nekotoon.app.ui.common.SettingsSwitchRow
import com.nekotoon.app.ui.lock.LockSetupScreen
import com.nekotoon.app.ui.lock.rememberBiometricUnlock
import com.nekotoon.app.ui.update.UpdateViewModel
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.LocalThemeReveal
import com.nekotoon.app.ui.theme.PaletteStyles
import com.nekotoon.app.ui.theme.appColorScheme
import com.nekotoon.app.ui.theme.LocalUiStyle
import com.nekotoon.app.ui.theme.cardContainer
import com.nekotoon.app.ui.theme.forUiStyle
import com.nekotoon.app.ui.theme.isClean
import com.nekotoon.app.ui.theme.isLightScheme
import com.nekotoon.app.ui.theme.PresetSeeds
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.paletteStyleOf
import com.nekotoon.app.ui.theme.rawColorSchemeFor
import com.nekotoon.app.ui.theme.styleRoundedShape
import com.nekotoon.app.ui.theme.themeRevealOrigin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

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
    /** 二级页之间互跳（「关于」里的错误日志 / 开源许可）。 */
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
            SettingsSection.ACCOUNT -> AccountSection(viewModel, onBack)
            SettingsSection.READER -> ReaderSection(viewModel, onBack)
            SettingsSection.APP_LOCK -> AppLockSection(viewModel, onBack)
            SettingsSection.PROXY_GUARD -> ProxyGuardSection(viewModel, onBack)
            SettingsSection.PRIVACY -> PrivacySection(viewModel, onBack)
            SettingsSection.ABOUT -> AboutSection(viewModel, updateViewModel, onOpenSection, onBack)
            SettingsSection.LINES -> LinesSection(viewModel, onBack)
            SettingsSection.STORAGE -> StorageScreen(viewModel, onBack, onOpenDownloads)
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
 * 账号页。
 *
 * ⚠️ **登录只服务于需要账号的能力**（AI 翻译 / AI 上色）。本地书架（收藏 / 分组 /
 * 阅读进度）完全独立 —— 页面第一句就要写清楚，否则用户会以为登录会接管书架。
 *
 * ⚠️ 账号密码存在单独的 `AccountStore`（独立 DataStore），只用于冷启动静默重登，
 * 已从云备份 / 换机迁移里排除。
 */
@Composable
private fun AccountSection(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val state by viewModel.account.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        AppTopBar(
            onBack = onBack,
            // 未登录时这一页就是登录页，标题直说；登录后回到「账号」。
            title = if (state is AccountState.LoggedIn) {
                SettingsSection.ACCOUNT.title
            } else {
                "登录"
            },
        )

        when (val current = state) {
            AccountState.Unknown -> AccountLoading()
            AccountState.LoggedOut -> LoginPanel(viewModel)
            is AccountState.LoggedIn -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.lg)
                    .padding(bottom = Spacing.xl),
                verticalArrangement = Arrangement.spacedBy(Spacing.xxl),
            ) {
                LoggedInPanel(current.user, viewModel)
            }
        }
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
private fun LoginPanel(viewModel: SettingsViewModel) {
    val busy by viewModel.accountBusy.collectAsStateWithLifecycle()
    val error by viewModel.accountError.collectAsStateWithLifecycle()
    var account by rememberSaveable { mutableStateOf("") }
    // ⚠️ 密码**不 saveable**：`rememberSaveable` 会进 saved instance state，
    // 进程被回收时可能落进系统保存的 Bundle。旋转丢一次输入可以接受。
    var password by remember { mutableStateOf("") }
    var revealed by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val logo = painterResource(
        if (isLightScheme()) R.drawable.ic_app_logo_light else R.drawable.ic_app_logo_dark
    )

    fun submit() {
        if (busy || account.isBlank() || password.isBlank()) return
        focus.clearFocus()
        viewModel.loginAccount(account, password)
    }

    // 登录卡**居中**，宽度收在 [Sizes.LoginCardWidth]：整页宽的表单在小屏上会把
    // 输入框拉得过长，宽屏上更空。外层可滚，键盘弹起时卡片能跟着缩。
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = Spacing.lg),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = Sizes.LoginCardWidth)
                .verticalScroll(rememberScrollState()),
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = AppShapes.GroupCard,
                color = MaterialTheme.colorScheme.cardContainer,
                border = BorderStroke(Sizes.Stroke, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(
                    modifier = Modifier.padding(Spacing.xl),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Image(
                        painter = logo,
                        contentDescription = null,
                        modifier = Modifier.size(Sizes.InfoCardArtwork),
                    )
                    Spacer(Modifier.height(Spacing.xl))

                    OutlinedTextField(
                        value = account,
                        onValueChange = {
                            account = it
                            viewModel.dismissAccountError()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        enabled = !busy,
                        label = { Text("用户名") },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Text,
                            imeAction = ImeAction.Next,
                        ),
                    )
                    Spacer(Modifier.height(Spacing.md))

                    OutlinedTextField(
                        value = password,
                        onValueChange = {
                            password = it
                            viewModel.dismissAccountError()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        enabled = !busy,
                        label = { Text("密码") },
                        visualTransformation = if (revealed) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = { submit() }),
                        trailingIcon = {
                            IconButton(onClick = { revealed = !revealed }) {
                                Icon(
                                    imageVector = if (revealed) {
                                        Icons.Outlined.VisibilityOff
                                    } else {
                                        Icons.Outlined.Visibility
                                    },
                                    contentDescription = if (revealed) "隐藏密码" else "显示密码",
                                )
                            }
                        },
                    )

                    // 登录失败**内联**显示在表单里；提示条在键盘弹起时容易被盖住。
                    error?.let {
                        Spacer(Modifier.height(Spacing.md))
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    Spacer(Modifier.height(Spacing.xl))
                    PrimaryButton(
                        onClick = { submit() },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy && account.isNotBlank() && password.isNotBlank(),
                    ) {
                        Text(if (busy) "登录中…" else "登录")
                    }
                }
            }
        }
    }
}

@Composable
private fun LoggedInPanel(user: AccountUser, viewModel: SettingsViewModel) {
    val quota by viewModel.aiQuota.collectAsStateWithLifecycle()
    var confirmLogout by remember { mutableStateOf(false) }
    var pendingExchangeDays by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(user.uid) {
        viewModel.loadAiQuotaIfNeeded()
    }

    SettingsGroup {
        SettingsHeaderCard(
            position = SettingsCardPosition.FIRST,
            title = "已登录",
            subtitle = "AI 翻译与 AI 上色使用这个账号的额度。",
        )
        SettingsCard(SettingsCardPosition.MIDDLE) {
            SettingsRow(title = "用户名", valueText = user.username)
        }
        SettingsCard(SettingsCardPosition.LAST) {
            SettingsRow(
                title = "账号 ID",
                valueText = user.uid.takeIf { it > 0 }?.toString(),
            )
        }
    }

    AiQuotaGroup(
        quota = quota,
        onRefresh = viewModel::refreshAiQuota,
        onAskExchange = { days -> pendingExchangeDays = days },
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
        AlertDialog(
            onDismissRequest = { pendingExchangeDays = null },
            title = { Text("确认兑换上色额度") },
            text = {
                Text(
                    "将消耗 $days 天翻译月卡时长，兑换 $gain 页 AI 上色额度" +
                        "（有效期 $validDays 天）。兑换后不可撤销。",
                )
            },
            confirmButton = {
                PrimaryButton(
                    onClick = {
                        pendingExchangeDays = null
                        viewModel.exchangeMcolorQuota(days)
                    },
                ) { Text("确认兑换") }
            },
            dismissButton = {
                AppTextButton(onClick = { pendingExchangeDays = null }) { Text("取消") }
            },
        )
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
                quota.loading && !quota.loaded -> "正在读取额度…"
                else -> "翻译与上色共用当前账号的每日与兑换额度"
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
                quota.mtrMaint != 0 -> "AI 翻译服务维护中"
                mtr?.refill != null && mtr.refill > 0 -> "每天恢复 ${mtr.refill} 页 · 已翻译作品不限次数阅读"
                else -> "已翻译作品不限次数阅读"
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
            val colorSubtitle = buildString {
                if (quota.colorMaint != 0) {
                    append("AI 上色服务维护中")
                } else if (color != null) {
                    val free = color.free ?: 0
                    val paid = color.paid ?: 0
                    val daily = color.daily_gift ?: 2
                    append("今日免费 $free 页 + 兑换 $paid 页")
                    if ((color.new_account_wait ?: 0) > 0) {
                        append(" · 新注册次日起每日获赠 $daily 页")
                    } else {
                        append(" · 每日 00:00 重置 $daily 页免费")
                    }
                    if (paid > 0) {
                        val expireDate = color.paid_expire_date.orEmpty()
                        val daysLeft = color.paid_days_left ?: 0
                        when {
                            expireDate.isNotBlank() && daysLeft > 0 ->
                                append(" · 兑换有效期至 $expireDate（剩 $daysLeft 天）")
                            expireDate.isNotBlank() ->
                                append(" · 兑换有效期至 $expireDate")
                            color.paid_expire == 0L ->
                                append(" · 额外额度永久有效")
                        }
                    }
                } else {
                    append("原彩 / 纯字页自动保留原图不退额")
                }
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
                        text = "翻译月卡剩余 $vipDays 天 · 1 天可换 $rate 页上色额度（$validDays 天有效）",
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

/** 账号页单条额度进度块：图标 + 标题 + 右侧数值、进度条、底部说明。 */
@Composable
private fun AiQuotaMetricBlock(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    valueText: String,
    progress: Float?,
    subtitle: String,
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
        RowSubtitle(text = subtitle, enabled = true)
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
    val uiStyle by viewModel.uiStyle.collectAsStateWithLifecycle()
    val chromeAutoHide by viewModel.chromeAutoHide.collectAsStateWithLifecycle()

    val isCustom = source == ThemeSource.CUSTOM
    var pickerOpen by remember { mutableStateOf(false) }

    // 色卡预览必须按**实际生效**的深浅色绘制，而非系统深浅色：用户在应用内选择
    // 「始终暗色」而系统为浅色时，预览必须是暗色一套，否则预览与切换后的界面不一致。
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    // 两张风格缩略图**各自按自己的风格**取色，不能跟着当前选中项走：
    // 否则切回 Material 3 后，简洁那张会拿到 Material 的种子色中性族，两张图长得一样。
    val context = LocalContext.current
    val materialScheme = remember(source, seedArgb, style, dark) {
        appColorScheme(context, source, seedArgb, style, dark)
    }
    val cleanScheme = remember(materialScheme, dark) {
        materialScheme.forUiStyle(UiStyle.CLEAN, dark)
    }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(onBack = onBack, title = SettingsSection.THEME.title)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                // 左右 16dp 由**页面**提供，卡片不自带。
                .padding(horizontal = Spacing.lg)
                .padding(bottom = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.xxl),
        ) {
            // 界面风格。两块选项各带一张手机缩略图，选中项描边 + 勾选。
            SettingsGroup {
                ThemeCard(SettingsCardPosition.SINGLE) {
                    StyleSelectorBlock(
                        materialScheme = materialScheme,
                        cleanScheme = cleanScheme,
                        current = uiStyle,
                        onSelect = viewModel::setUiStyle,
                    )
                }
            }

            SettingsGroup {
                ThemeCard(SettingsCardPosition.FIRST) {
                    ThemeModeRow(
                        current = themeMode,
                        currentDark = dark,
                        onSelect = viewModel::setThemeMode,
                    )
                }
                SettingsCard(SettingsCardPosition.MIDDLE) {
                    SettingsSwitchRow(
                        title = "自定义主题",
                        subtitle = if (isCustom) "用下面选的颜色" else "跟随系统壁纸取色",
                        checked = isCustom,
                        onCheckedChange = { checked ->
                            viewModel.setThemeSource(
                                if (checked) ThemeSource.CUSTOM else ThemeSource.SYSTEM,
                            )
                        },
                    )
                }
                ThemeCard(SettingsCardPosition.MIDDLE, enabled = isCustom) {
                    PresetSeedsBlock(
                        currentSeed = seedArgb,
                        style = style,
                        dark = dark,
                        enabled = isCustom,
                        onSelect = viewModel::setThemeSeed,
                    )
                }
                ThemeCard(SettingsCardPosition.MIDDLE, enabled = isCustom) {
                    CustomSeedRow(
                        seedArgb = seedArgb,
                        enabled = isCustom,
                        onClick = { pickerOpen = true },
                    )
                }
                ThemeCard(SettingsCardPosition.LAST, enabled = isCustom) {
                    StyleSelectorBlock(
                        current = style,
                        enabled = isCustom,
                        onSelect = { viewModel.setThemeStyle(it.name) },
                    )
                }
            }

            GlassBlock(viewModel = viewModel)

            // 底部导航。与配色、玻璃都无关，独立一组。
            SettingsGroup {
                SettingsHeaderCard(
                    position = SettingsCardPosition.FIRST,
                    title = "底部导航",
                    subtitle = "往下读的时候把底栏收起来，往回拉再带出来。",
                )
                SettingsCard(SettingsCardPosition.LAST) {
                    SettingsSwitchRow(
                        title = "随滚动收起底栏",
                        checked = chromeAutoHide,
                        // ⚠️ 代价必须写出来：底栏是切页签的唯一入口，它藏起来时
                        // 用户会一时找不到怎么切 —— 得先往回拉一下。
                        subtitle = "底栏是切页签的唯一入口，收起来时要往回拉一下才能切。",
                        onCheckedChange = viewModel::setChromeAutoHide,
                    )
                }
            }
        }
    }

    if (pickerOpen) {
        ThemeColorPickerSheet(
            initialColor = seedArgb,
            onConfirm = viewModel::setThemeSeed,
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

    var startSheet by remember { mutableStateOf(false) }

    // 上下滚动没有左右之分 —— 方向这一档没意义，整卡置灰。
    val directionApplies = mode != ReaderMode.VERTICAL

    Column(Modifier.fillMaxSize()) {
        AppTopBar(onBack = onBack, title = SettingsSection.READER.title)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                // 左右 16dp 由**页面**提供，卡片不自带。
                .padding(horizontal = Spacing.lg)
                .padding(bottom = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.xxl),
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
                        options = listOf(
                            SegmentOption("滑动", ReaderMode.VERTICAL),
                            SegmentOption("单页", ReaderMode.SINGLE),
                            SegmentOption("双页", ReaderMode.DOUBLE),
                        ),
                        selected = mode,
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
                SettingsHeaderCard(
                    position = SettingsCardPosition.FIRST,
                    title = "翻页",
                    subtitle = "音量键在阅读器里做什么",
                )
                SettingsCard(SettingsCardPosition.LAST) {
                    SettingsSwitchRow(
                        title = "音量键翻页",
                        // 「不再调音量」必须写出来 —— 那是这个开关的代价，藏起来用户会以为坏了
                        subtitle = "按音量键翻一屏。开启后阅读器内音量键不再调音量。",
                        checked = volumeKey,
                        onCheckedChange = viewModel::setReaderVolumeKey,
                    )
                }
            }

            SettingsGroup {
                SettingsHeaderCard(
                    position = SettingsCardPosition.FIRST,
                    title = "启动",
                    // ⚠️ 「下次启动生效」只写这一次，不要再往下面那行搬。
                    subtitle = "下次启动生效",
                )
                SettingsCard(SettingsCardPosition.LAST) {
                    SettingsRow(
                        title = "默认打开的页面",
                        valueText = startTab.label,
                        onClick = { startSheet = true },
                    )
                }
            }
        }
    }

    if (startSheet) {
        SettingsOptionSheet(
            title = "默认打开的页面",
            options = StartTab.entries.map { SettingsOption(label = it.label) },
            selectedIndex = StartTab.entries.indexOf(startTab),
            onSelect = { viewModel.setStartTab(StartTab.entries[it]) },
            onDismiss = { startSheet = false },
        )
    }
}

/** 界面风格：两块带手机缩略图的选项，选中项描边 + 右上角勾选。 */
@Composable
private fun StyleSelectorBlock(
    materialScheme: ColorScheme,
    cleanScheme: ColorScheme,
    current: UiStyle,
    onSelect: (UiStyle) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            text = "界面风格",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        RowSubtitle(text = "在 Material 3 与简洁风格之间切换", enabled = true)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            UiStyle.entries.forEach { style ->
                StyleTile(
                    style = style,
                    scheme = if (style == UiStyle.CLEAN) cleanScheme else materialScheme,
                    selected = style == current,
                    onClick = { onSelect(style) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun StyleTile(
    style: UiStyle,
    scheme: ColorScheme,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = styleRoundedShape(
        topStart = Sizes.StyleTileRadius,
        topEnd = Sizes.StyleTileRadius,
        bottomEnd = Sizes.StyleTileRadius,
        bottomStart = Sizes.StyleTileRadius,
    )
    Surface(
        modifier = modifier
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = MaterialTheme.colorScheme.cardContainer,
        border = BorderStroke(
            if (selected) 2.dp else Sizes.Stroke,
            if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
    ) {
        Column(Modifier.padding(Spacing.sm)) {
            Box {
                StyleThumbnail(
                    scheme = scheme,
                    uiStyle = style,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(Sizes.StyleThumbAspect),
                )
                if (selected) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(Spacing.xs)
                            .size(Sizes.BadgeGrid),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(Spacing.hairline),
                        )
                    }
                }
            }
            Row(
                // 标题（和「预览」小胶囊）在缩略图下方居中；说明文字仍左对齐。
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Spacing.sm),
                horizontalArrangement = Arrangement.spacedBy(
                    Spacing.xs,
                    Alignment.CenterHorizontally,
                ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = style.label,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (style == UiStyle.CLEAN) StylePreviewBadge()
            }
            Text(
                text = when (style) {
                    UiStyle.MATERIAL -> "水波纹按压、圆弧圆角；可跟随壁纸取色。"
                    UiStyle.CLEAN -> "按下下沉、连续曲率圆角；大面积保持中性。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Spacing.xs),
            )
        }
    }
}

@Composable
private fun StylePreviewBadge() {
    Surface(
        shape = AppShapes.Button,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Text(
            text = "预览",
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.hairline),
        )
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
@Composable
private fun GlassBlock(viewModel: SettingsViewModel) {
    val enabled by viewModel.liquidGlass.collectAsStateWithLifecycle()
    val blur by viewModel.glassBlur.collectAsStateWithLifecycle()
    val distortion by viewModel.glassDistortion.collectAsStateWithLifecycle()
    val translucency by viewModel.glassTranslucency.collectAsStateWithLifecycle()
    val highlight by viewModel.glassHighlight.collectAsStateWithLifecycle()
    val dispersion by viewModel.glassDispersion.collectAsStateWithLifecycle()

    // Android 12 以下没有 `RenderEffect`，玻璃整块退成实心，开关拨了也没有任何变化。
    val supported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    // 滑杆拖动期间用草稿值，松手才落盘（同 [StorageScreen] 的缓存上限）。
    var blurDraft by remember(blur) { mutableFloatStateOf(blur) }
    var distortionDraft by remember(distortion) { mutableFloatStateOf(distortion) }
    var translucencyDraft by remember(translucency) { mutableFloatStateOf(translucency) }
    val slidersEnabled = supported && enabled

    SettingsGroup {
        SettingsHeaderCard(
            position = SettingsCardPosition.FIRST,
            title = "液态玻璃",
            subtitle = "模糊底下的内容。Android 12 及以上支持模糊，13 起才有折射。",
            action = {
                PillButton(
                    text = "恢复默认",
                    onClick = viewModel::resetGlassStrength,
                    height = Sizes.ChipSmall,
                )
            },
        )
        SettingsCard(SettingsCardPosition.MIDDLE) {
            SettingsSwitchRow(
                title = "液态玻璃效果",
                checked = enabled,
                enabled = supported,
                onCheckedChange = viewModel::setLiquidGlass,
            )
        }
        SettingsCard(SettingsCardPosition.MIDDLE) {
            SettingsSliderRow(
                title = "模糊",
                value = blurDraft,
                valueText = "${blurDraft.roundToInt()}dp",
                valueRange = GLASS_BLUR_RANGE,
                enabled = slidersEnabled,
                onValueChange = { blurDraft = it },
                onValueChangeFinished = { viewModel.setGlassBlur(blurDraft) },
            )
        }
        SettingsCard(SettingsCardPosition.MIDDLE) {
            SettingsSliderRow(
                title = "扭曲",
                value = distortionDraft,
                valueText = "${distortionDraft.roundToInt()}dp",
                valueRange = GLASS_DISTORTION_RANGE,
                enabled = slidersEnabled,
                onValueChange = { distortionDraft = it },
                onValueChangeFinished = { viewModel.setGlassDistortion(distortionDraft) },
            )
        }
        SettingsCard(SettingsCardPosition.MIDDLE) {
            SettingsSliderRow(
                title = "通透度",
                value = translucencyDraft,
                // 照 AVBox 的显示口径：滑杆值本身就是 0~1，读数按百分比给。
                valueText = "${(translucencyDraft * 100f).roundToInt()}%",
                valueRange = GLASS_TRANSLUCENCY_RANGE,
                enabled = slidersEnabled,
                onValueChange = { translucencyDraft = it },
                onValueChangeFinished = { viewModel.setGlassTranslucency(translucencyDraft) },
            )
        }
        SettingsContentCard(SettingsCardPosition.MIDDLE) {
            ChoiceBlock(
                title = "方向性高光",
                options = GlassHighlight.entries.map { SegmentOption(it.label, it) },
                selected = highlight,
                enabled = slidersEnabled,
                // 说明跟着**当前选中**的那一档走，见 `GlassHighlight.hint`。
                subtitle = highlight.hint,
                onSelect = viewModel::setGlassHighlight,
            )
        }
        SettingsCard(SettingsCardPosition.LAST) {
            SettingsSwitchRow(
                title = "边缘色散",
                checked = dispersion,
                enabled = slidersEnabled,
                subtitle = "边缘上一道很淡的彩色描边，只有底栏与阅读器两条栏会用到。",
                onCheckedChange = viewModel::setGlassDispersion,
            )
        }
    }
}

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

/** 自定义颜色：右侧色块即当前种子色，点击开取色器。 */
@Composable
private fun CustomSeedRow(seedArgb: Int, enabled: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "自定义颜色",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(Spacing.lg))
        val shape = MaterialTheme.shapes.small
        Surface(
            modifier = Modifier
                .size(Sizes.Swatch)
                .clip(shape)
                .clickable(enabled = enabled, onClick = onClick),
            shape = shape,
            color = Color(seedArgb),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {}
    }
}

/** 配色风格。九种，一行横向滚动。 */
@Composable
private fun StyleSelectorBlock(
    current: PaletteStyle,
    enabled: Boolean,
    onSelect: (PaletteStyle) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            text = "配色风格",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(Spacing.xs))
        // 一行横滚，取自 AVBox `VariantSelectorRow`。折行会把这张卡撑得比上下两张加起来还高，
        // 而配色风格是「挑一个」的动作，横滑比折行更顺手。
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            PaletteStyles.forEach { (style, label) ->
                // 走工具条那条取值胶囊的唯一路径（玻璃壳、48dp 槽、12sp 全都在里面），
                // 只是不画下拉箭头 —— 这里是**值直接生效**，不弹层。
                FilterChipButton(
                    label = label,
                    selected = current == style,
                    onClick = { onSelect(style) },
                    enabled = enabled,
                    arrow = null,
                )
            }
        }
    }
}

/**
 * 预设色卡：一行四张，每张是该种子色派生出的**真实配色**的缩略图。
 *
 * ⚠️ 预览方案在 `Dispatchers.Default` 上算（[produceState]）：一屏 8 张，
 * 在组合线程上同步生成会丢帧。算好之前先用当前主题的配色占位。
 */
@Composable
private fun PresetSeedsBlock(
    currentSeed: Int,
    style: PaletteStyle,
    dark: Boolean,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            text = "预设色卡",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(Spacing.xs))
        PresetSeeds.chunked(PRESET_COLUMNS).forEachIndexed { rowIndex, rowItems ->
            if (rowIndex > 0) Spacer(Modifier.height(Spacing.md))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                rowItems.forEach { (name, argb) ->
                    key(argb, style, dark) {
                        PresetSeedCard(
                            name = name,
                            seedArgb = argb,
                            selected = currentSeed == argb,
                            style = style,
                            dark = dark,
                            enabled = enabled,
                            onClick = { onSelect(argb) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

/** 每行几张色卡。**四张**是 AVBox 的值，也是这一页的宽度分得最匀的档。 */
private const val PRESET_COLUMNS = 4

/**
 * 色卡自身的圆角。**取自 AVBox**（`ThemeSettingsPage` 的 `RoundedCornerShape(16.dp)`）。
 *
 * ⚠️ 别用 [AppShapes.GroupCard]（28dp）：那是**设置分组卡**的尺度，一行一张、一屏七八行时
 * 才松弛得好看；色卡一屏十来个，同样的 28dp 会把四个角啃掉一大块，看起来像圆形按钮。
 */
private val PRESET_CARD_RADIUS = 16.dp


/**
 * 一张预设色卡：方形缩略图，里面用该配色的 primary / secondary / tertiary 画三条色带。
 *
 * ⚠️ **Material 档**底色取 [rawColorSchemeFor] 的 `surfaceContainer`（原始配色，
 * 未被 remap 钉成白/灰），理由见该函数的 KDoc。
 * **简洁档**底色改回中性 `cardContainer`，颜色只留在三条色带上 —— 八张整色卡就是
 * 「背景被大幅渲染」的来源，简洁档不这么做。
 *
 * ⚠️ 选中态用**主色描边 + 右上角勾**，不靠色块本身的深浅：色卡本来就五颜六色，
 * 明度方案在这里必然失效。
 */
@Composable
private fun PresetSeedCard(
    name: String,
    seedArgb: Int,
    selected: Boolean,
    style: PaletteStyle,
    dark: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fallback = MaterialTheme.colorScheme
    val preview by produceState(initialValue = fallback, seedArgb, style, dark) {
        value = withContext(Dispatchers.Default) { rawColorSchemeFor(seedArgb, style, dark) }
    }
    val clean = LocalUiStyle.current.isClean

    val shape = styleRoundedShape(
        topStart = PRESET_CARD_RADIUS,
        topEnd = PRESET_CARD_RADIUS,
        bottomEnd = PRESET_CARD_RADIUS,
        bottomStart = PRESET_CARD_RADIUS,
    )
    Surface(
        modifier = modifier
            .aspectRatio(1f)
            .clip(shape)
            .clickable(enabled = enabled, onClick = onClick),
        shape = shape,
        color = if (clean) MaterialTheme.colorScheme.cardContainer else preview.surfaceContainer,
        border = when {
            selected -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
            // 简洁档的卡底与外面那张主题卡同色，不描边就看不见边界。
            clean -> BorderStroke(Sizes.Stroke, MaterialTheme.colorScheme.outlineVariant)
            else -> BorderStroke(2.dp, Color.Transparent)
        },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(Spacing.sm),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth(0.6f)
                    .height(SWATCH_BAR)
                    .background(preview.primary, AppShapes.Chip),
            )
            if (selected) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(Sizes.BadgeList),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(3.dp),
                    )
                }
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth(),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(SWATCH_BAR)
                            .background(preview.secondary, AppShapes.Chip),
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(SWATCH_BAR)
                            .background(preview.tertiary, AppShapes.Chip),
                    )
                }
                Spacer(Modifier.height(Spacing.xs))
                Text(
                    text = name,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (clean) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        preview.onSurface
                    },
                    maxLines = 1,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** 色卡缩略图里色带的高度。取自 AVBox 的 10dp。 */
private val SWATCH_BAR = 10.dp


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
            AppTopBar(onBack = onBack, title = SettingsSection.APP_LOCK.title)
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
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("说明") },
            text = { Text(text, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                TextButton(onClick = { open = false }) { Text("知道了") }
            },
        )
    }
}
