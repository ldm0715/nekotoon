package com.wnacgreader.app.ui.settings

import android.os.Build
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.mutableFloatStateOf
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
import com.wnacgreader.app.data.prefs.GLASS_BLUR_RANGE
import com.wnacgreader.app.data.prefs.GLASS_DISTORTION_RANGE
import com.wnacgreader.app.data.prefs.LockMethod
import com.wnacgreader.app.data.prefs.ThemeMode
import com.wnacgreader.app.data.prefs.ThemeSource
import com.wnacgreader.app.ui.common.AppTextButton
import com.wnacgreader.app.ui.common.AppTopBar
import com.wnacgreader.app.ui.common.CapsuleSegmentedButton
import com.wnacgreader.app.ui.common.SegmentOption
import com.wnacgreader.app.ui.common.SettingsCard
import com.wnacgreader.app.ui.common.SettingsCardPosition
import com.wnacgreader.app.ui.common.SettingsContentCard
import com.wnacgreader.app.ui.common.SettingsGroup
import com.wnacgreader.app.ui.common.SettingsHeaderCard
import com.wnacgreader.app.ui.common.SettingsSliderRow
import com.wnacgreader.app.ui.common.SettingsSwitchRow
import com.wnacgreader.app.ui.lock.LockSetupScreen
import com.wnacgreader.app.ui.lock.rememberBiometricUnlock
import com.wnacgreader.app.ui.theme.AppShapes
import com.wnacgreader.app.ui.theme.PaletteStyles
import com.wnacgreader.app.ui.theme.PresetSeeds
import com.wnacgreader.app.ui.theme.Sizes
import com.wnacgreader.app.ui.theme.Spacing
import com.wnacgreader.app.ui.theme.paletteStyleOf
import com.wnacgreader.app.ui.theme.rawColorSchemeFor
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

            GlassBlock(viewModel = viewModel)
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
 * 几何取自 AVBox `ThemeSettingsPage.ThemeCard`：最小 64dp、垂直居中 ——
 * 与相邻的行卡片等高。等同于 [SettingsContentCard] 加一个 AVBox 的禁用档，
 * 外加**更松的上下内边距**（16dp，见下）。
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

    // Android 12 以下没有 `RenderEffect`，玻璃整块退成实心，开关拨了也没有任何变化。
    val supported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    // 滑杆拖动期间用草稿值，松手才落盘（同 [StorageScreen] 的缓存上限）。
    var blurDraft by remember(blur) { mutableFloatStateOf(blur) }
    var distortionDraft by remember(distortion) { mutableFloatStateOf(distortion) }
    val slidersEnabled = supported && enabled

    SettingsGroup {
        SettingsHeaderCard(
            position = SettingsCardPosition.FIRST,
            title = "液态玻璃",
            subtitle = "模糊底下的内容。Android 12 及以上支持模糊，13 起才有折射。",
            action = {
                AppTextButton(onClick = viewModel::resetGlassStrength) {
                    Text("恢复默认")
                }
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
        SettingsCard(SettingsCardPosition.LAST) {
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
    }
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
        // 标题与下方控件之间 4dp，同 `RowSubtitle` 与标题的间距（全 App 只有一个「说明间距」）
        Spacer(Modifier.height(Spacing.xs))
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
 * ⚠️ 底色取 [rawColorSchemeFor] 的 `surfaceContainer`（原始配色，未被 remap 钉成白/灰），
 * 理由见该函数的 KDoc。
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

    val shape = RoundedCornerShape(PRESET_CARD_RADIUS)
    Surface(
        modifier = modifier
            .aspectRatio(1f)
            .clip(shape)
            .clickable(enabled = enabled, onClick = onClick),
        shape = shape,
        color = preview.surfaceContainer,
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
