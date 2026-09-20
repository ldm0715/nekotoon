package com.wnacgreader.app.ui.settings

import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wnacgreader.app.data.prefs.AppLockState
import com.wnacgreader.app.data.prefs.LockMethod
import com.wnacgreader.app.data.prefs.ThemeMode
import com.wnacgreader.app.data.prefs.WorkMode
import com.wnacgreader.app.ui.common.AppTopBar
import com.wnacgreader.app.ui.common.SettingsCard
import com.wnacgreader.app.ui.lock.LockSetupScreen
import com.wnacgreader.app.ui.lock.rememberBiometricUnlock
import com.wnacgreader.app.ui.theme.Spacing

/**
 * 设置二级页的分发。每一项对应一个独立页面，各自带顶栏（返回 + 标题 + 自己的动作）。
 *
 * 顶栏由**各页自己**画而不是这里统一画 —— 网络那几页的右上角要放 ⓘ 和 ↻，
 * 外观那两页不需要，动作项本来就不同。
 */
@Composable
fun SettingsDetailScreen(
    section: SettingsSection,
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    /** 存储页那个「去下载页管理」。跳转意图由宿主传进来，同 `AppNavHost` 的惯例。 */
    onOpenDownloads: () -> Unit,
    /** 备份页那个「从备份恢复」。同上 —— 它是一条独立的二级页。 */
    onOpenRestore: () -> Unit,
    /** 备份页那个「选择文件夹」。 */
    onOpenFolderPicker: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize()) {
        when (section) {
            SettingsSection.THEME -> ThemeSection(viewModel, onBack)
            SettingsSection.WORK_MODE -> WorkModeSection(viewModel, onBack)
            SettingsSection.PRIVACY -> PrivacySection(viewModel, onBack)
            SettingsSection.APP_LOCK -> AppLockSection(viewModel, onBack)
            SettingsSection.PROXY_GUARD -> ProxyGuardSection(viewModel, onBack)
            SettingsSection.LINES -> LinesSection(viewModel, onBack)
            SettingsSection.DOH -> DohSection(viewModel, onBack)
            SettingsSection.STORAGE -> StorageScreen(viewModel, onBack, onOpenDownloads)
            SettingsSection.DOWNLOAD_LOCATION -> DownloadLocationScreen(viewModel, onBack)
            SettingsSection.WEBDAV ->
                WebdavBackupScreen(viewModel, onBack, onOpenRestore, onOpenFolderPicker)
            SettingsSection.WEBDAV_RESTORE -> WebdavRestoreScreen(viewModel, onBack)
            SettingsSection.WEBDAV_FOLDER -> WebdavFolderScreen(viewModel, onBack)
        }
    }
}

// ---------------- 外观 ----------------

@Composable
private fun ThemeSection(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        AppTopBar(onBack = onBack, title = SettingsSection.THEME.title)
        // ⚠️ 单选行必须装在卡片里 —— 直接铺在页面灰底上就是一堆悬空的文字，
        // 和主页面 / 网络那几个二级页不是一个东西。见 SettingsCard 的说明。
        SettingsCard(modifier = Modifier.padding(top = Spacing.sm)) {
            ThemeMode.entries.forEachIndexed { index, mode ->
                ChoiceRow(
                    title = mode.label(),
                    description = when (mode) {
                        ThemeMode.SYSTEM -> "跟随系统的深色设置。"
                        ThemeMode.DARK -> "始终暗色。"
                        ThemeMode.LIGHT -> "始终亮色。"
                    },
                    selected = themeMode == mode,
                    onClick = { viewModel.setThemeMode(mode) },
                    showDivider = index < ThemeMode.entries.lastIndex,
                )
            }
        }
    }
}

@Composable
private fun WorkModeSection(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val workMode by viewModel.workMode.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        AppTopBar(onBack = onBack, title = SettingsSection.WORK_MODE.title)
        SettingsCard(modifier = Modifier.padding(top = Spacing.sm)) {
            // 每个选项自己带说明，比在底下挂一段公共提示清楚 ——
            // 三个档的差别本来就不在「是什么」而在「代价是什么」
            WorkMode.entries.forEachIndexed { index, mode ->
                ChoiceRow(
                    title = mode.label(),
                    description = when (mode) {
                        WorkMode.OFF -> "直接显示原图与原文标题。"
                        WorkMode.MOSAIC ->
                            "图片糊到认不出，标题显示为「作品 #id」。" +
                                "注意：原图仍会下载并缓存到本机。"
                        WorkMode.NO_IMAGES ->
                            "完全不发图片请求，只显示页码。本机不会留下任何图片内容。"
                    },
                    selected = workMode == mode,
                    onClick = { viewModel.setWorkMode(mode) },
                    showDivider = index < WorkMode.entries.lastIndex,
                )
            }
        }
    }
}

// ---------------- 隐私 ----------------

/**
 * 隐私。目前只有一项：在「最近任务」里隐藏内容。
 *
 * ⚠️ **Android 13（API 33）以下这一页不生效**，唯一的实现手段
 * `Activity.setRecentsScreenshotEnabled` 是 13 才加的。
 * 这里**不隐藏**这一项而是把它置灰 + 写明原因 —— 直接藏掉的话，
 * 低版本用户不知道有这回事，也没法判断是自己没找到还是系统不支持。
 *
 * 不用 `FLAG_SECURE` 兜底：它会连**用户主动截屏**一起禁掉，副作用远大于收益。
 *
 * > 「启动密码」**不在这里** —— 它是「隐私」组里的另一个一级入口
 * > （`SettingsSection.APP_LOCK`）。设置主页那一组是按**主题**分的，
 * > 不是「一个二级页只能有一个成员」。
 */
@Composable
private fun PrivacySection(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val hideRecents by viewModel.hideRecents.collectAsStateWithLifecycle()
    val supported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    Column(Modifier.fillMaxSize()) {
        AppTopBar(onBack = onBack, title = SettingsSection.PRIVACY.title)

        SettingsCard(modifier = Modifier.padding(top = Spacing.sm)) {
            SwitchRow(
                title = "隐藏内容于最近任务",
                description = if (supported) {
                    "切到后台后，任务切换器里只显示一块空白，而不是这个应用的画面。" +
                        "只影响那一处 —— 自己按截屏键、投屏、录屏都不受影响。"
                } else {
                    "需要 Android 13 或更高版本，本机不生效。"
                },
                checked = hideRecents,
                enabled = supported,
                onCheckedChange = viewModel::setHideRecents,
            )
        }
    }
}

// ---------------- 启动密码 ----------------

/**
 * 启动密码。整页就是 `LockSetupScreen` —— 它自带顶栏，所以这里不再套一层。
 *
 * 凭据还没读回来时只画一个空顶栏：`LockSetupScreen` 要拿 `current` 决定
 * 「先验旧的」还是「直接设新的」，拿不准就先别进去。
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
            onSave = { method, secret ->
                viewModel.setAppLock(method, secret)
                // 设完就退回设置主页 —— 留在这一页没有下一步可做
                onBack()
            },
            onDisable = {
                viewModel.clearAppLock()
                onBack()
            },
            onBiometricChange = viewModel::setLockBiometric,
            onBack = onBack,
        )
    }
}

// ---------------- 共用件 ----------------

/**
 * 单选行。整行可点（`RadioButton` 的 `onClick` 传 `null`，
 * 让点击落在外层 `Surface` 上，否则会有两套涟漪叠在一起）。
 */
@Composable
internal fun ChoiceRow(
    title: String,
    description: String?,
    selected: Boolean,
    onClick: () -> Unit,
    showDivider: Boolean = false,
) {
    Column(Modifier.fillMaxWidth()) {
        Surface(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth(),
            color = Color.Transparent,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = Spacing.sm,
                        end = Spacing.lg,
                        top = Spacing.md,
                        bottom = Spacing.md,
                    ),
                verticalAlignment = Alignment.Top,
            ) {
                RadioButton(selected = selected, onClick = null)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = Spacing.xs),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                    if (!description.isNullOrBlank()) {
                        Text(
                            text = description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        if (showDivider) {
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.padding(start = Spacing.lg),
            )
        }
    }
}

/**
 * 开关行。几何照抄 [ChoiceRow]，只把右边的单选圈换成开关。
 *
 * 整行可点（`Switch` 的 `onCheckedChange` 传 `null`），否则行和开关会各有一层涟漪。
 */
@Composable
internal fun SwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    description: String? = null,
    enabled: Boolean = true,
) {
    Surface(
        onClick = { onCheckedChange(!checked) },
        modifier = Modifier.fillMaxWidth(),
        color = Color.Transparent,
        enabled = enabled,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = Spacing.lg,
                    end = Spacing.lg,
                    top = Spacing.md,
                    bottom = Spacing.md,
                ),
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (!description.isNullOrBlank()) {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Switch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
                modifier = Modifier.padding(start = Spacing.md),
            )
        }
    }
}

/**
 * 顶栏上的 ⓘ 按钮。点开是个对话框，装那些**只对排障有用、对日常使用是噪声**的说明。
 * 之前它们是常驻正文，把真正的设置项挤到屏幕外。
 */
@Composable
internal fun HelpDialogButton(text: String) {
    var open by remember { mutableStateOf(false) }

    IconButton(onClick = { open = true }) {
        Icon(
            imageVector = Icons.Filled.Info,
            contentDescription = "说明",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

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

/** 二级页正文顶部的状态说明。信息密度比正文低一档。 */
@Composable
internal fun SectionStatusText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(
            start = Spacing.lg,
            end = Spacing.lg,
            top = Spacing.sm,
            bottom = Spacing.md,
        ),
    )
}

private fun ThemeMode.label(): String = when (this) {
    ThemeMode.SYSTEM -> "跟随系统"
    ThemeMode.DARK -> "暗色"
    ThemeMode.LIGHT -> "亮色"
}

private fun WorkMode.label(): String = when (this) {
    WorkMode.OFF -> "正常"
    WorkMode.MOSAIC -> "马赛克"
    WorkMode.NO_IMAGES -> "不出图"
}
