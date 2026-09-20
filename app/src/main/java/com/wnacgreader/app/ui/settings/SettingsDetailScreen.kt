package com.wnacgreader.app.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.outlined.BrightnessAuto
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.materialkolor.PaletteStyle
import com.wnacgreader.app.data.prefs.AppLockState
import com.wnacgreader.app.data.prefs.LockMethod
import com.wnacgreader.app.data.prefs.ThemeMode
import com.wnacgreader.app.data.prefs.ThemeSource
import com.wnacgreader.app.ui.common.AppTopBar
import com.wnacgreader.app.ui.common.CapsuleSegmentedButton
import com.wnacgreader.app.ui.common.SegmentOption
import com.wnacgreader.app.ui.common.SettingsCard
import com.wnacgreader.app.ui.common.SettingsCardPosition
import com.wnacgreader.app.ui.common.SettingsContentCard
import com.wnacgreader.app.ui.common.SettingsGroup
import com.wnacgreader.app.ui.common.SettingsSwitchRow
import com.wnacgreader.app.ui.lock.LockSetupScreen
import com.wnacgreader.app.ui.lock.rememberBiometricUnlock
import com.wnacgreader.app.ui.theme.AppShapes
import com.wnacgreader.app.ui.theme.PaletteStyles
import com.wnacgreader.app.ui.theme.PresetSeeds
import com.wnacgreader.app.ui.theme.Sizes
import com.wnacgreader.app.ui.theme.Spacing
import com.wnacgreader.app.ui.theme.appColorSchemeFor
import com.wnacgreader.app.ui.theme.paletteStyleOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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

/**
 * 主题页。取自 AVBox `ThemeSettingsPage`，**去掉液态玻璃那一组**（本项目没有对应依赖）。
 *
 * 五件套自上而下：主题模式 → 自定义主题开关 → 预设色卡 → 自定义颜色 → 配色风格。
 * 后三项在「自定义主题」关闭（= 跟随系统取色）时整卡置灰，见 [ThemeCard] 的 `enabled`。
 */
@Composable
private fun ThemeSection(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val source by viewModel.themeSource.collectAsStateWithLifecycle()
    val seedArgb by viewModel.themeSeed.collectAsStateWithLifecycle()
    val styleName by viewModel.themeStyle.collectAsStateWithLifecycle()
    val style = paletteStyleOf(styleName)

    val isCustom = source == ThemeSource.CUSTOM
    var pickerOpen by remember { mutableStateOf(false) }

    // 色卡预览必须按**实际生效**的深浅色绘制，而非系统深浅色：用户在应用内选择
    // 「始终暗色」而系统为浅色时，预览必须是暗色一套，否则预览与切换后的界面不一致。
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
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
            SettingsGroup {
                ThemeCard(SettingsCardPosition.FIRST) {
                    ThemeModeRow(
                        current = themeMode,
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

/**
 * 主题页里承载**非行内容**的卡片（分段控件、色卡网格、风格胶囊）。
 *
 * 几何取自 AVBox `ThemeSettingsPage.ThemeCard`：最小 64dp、内边距 16/12、垂直居中 ——
 * 与相邻的行卡片等高。等同于 [SettingsContentCard]，只是多了 AVBox 的禁用档。
 *
 * ⚠️ 禁用时降的是**整卡** 0.45（[com.wnacgreader.app.ui.common.SettingsCardPosition] 一节
 * 记过的两档禁用态中的整卡档），不是行内文字的 0.38。
 */
@Composable
private fun ThemeCard(
    position: SettingsCardPosition,
    enabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    SettingsContentCard(position = position, enabled = enabled, content = content)
}

/** 深浅模式。三段互斥、需一眼看全，用分段控件而非抽屉。 */
@Composable
private fun ThemeModeRow(current: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            text = "主题模式",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(Spacing.sm))
        CapsuleSegmentedButton(
            options = listOf(
                SegmentOption("自动", ThemeMode.SYSTEM, Icons.Outlined.BrightnessAuto),
                SegmentOption("浅色", ThemeMode.LIGHT, Icons.Outlined.LightMode),
                SegmentOption("深色", ThemeMode.DARK, Icons.Outlined.DarkMode),
            ),
            selectedValue = current,
            onOptionSelected = onSelect,
            modifier = Modifier.fillMaxWidth(),
        )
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

/** 配色风格。九种，横向滚动的胶囊。 */
@OptIn(ExperimentalLayoutApi::class)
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
        Spacer(Modifier.height(Spacing.sm))
        // 用 FlowRow 而非 AVBox 的横向滚动：九个胶囊横滚时后半截没有可见提示，
        // 折行能一次看全。
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            PaletteStyles.forEach { (style, label) ->
                FilterChip(
                    selected = current == style,
                    onClick = { onSelect(style) },
                    enabled = enabled,
                    label = { Text(label) },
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
        Spacer(Modifier.height(Spacing.md))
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

/** 每行几张色卡。四张时每张约 64dp 见方，缩略图里的三条色带仍分得清。 */
private const val PRESET_COLUMNS = 4

/**
 * 一张预设色卡：方形缩略图，里面用该配色的 primary / secondary / tertiary 画三条色带。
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
        value = withContext(Dispatchers.Default) { appColorSchemeFor(seedArgb, style, dark) }
    }

    val shape = AppShapes.GroupCard
    Surface(
        modifier = modifier
            .aspectRatio(1f)
            .clip(shape)
            .clickable(enabled = enabled, onClick = onClick),
        shape = shape,
        color = preview.surfaceBright,
        border = BorderStroke(
            2.dp,
            if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        ),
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
                    color = preview.onSurface,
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
            onSave = { method, secret ->
                viewModel.setAppLock(method, secret)
                // 保存后退回设置主页：停留在该页无后续步骤。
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
 * 顶栏的 ⓘ 按钮，点击打开对话框，承载**仅对排障有用、日常使用构成噪声**的说明。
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
