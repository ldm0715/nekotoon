package com.nekotoon.app.ui.reader

import com.nekotoon.app.ui.theme.tabletLayout
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.nekotoon.app.data.prefs.AutoSpeed
import com.nekotoon.app.data.prefs.ImageAdjust
import com.nekotoon.app.data.prefs.ReaderDirection
import com.nekotoon.app.data.prefs.ReaderMode
import com.nekotoon.app.ui.common.AppSlider
import com.nekotoon.app.ui.common.AppSwitch
import com.nekotoon.app.ui.common.CapsuleSegmentedButton
import com.nekotoon.app.ui.common.GroupScroll
import com.nekotoon.app.ui.common.ImmersiveDialogWindow
import com.nekotoon.app.ui.common.PillButton
import com.nekotoon.app.ui.common.SegmentOption
import com.nekotoon.app.ui.common.disabledAware
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Spacing
import kotlin.math.roundToInt

private val TABLET_MODE_LABELS = listOf(
    SegmentOption("滑动", ReaderMode.VERTICAL),
    SegmentOption("自动", ReaderMode.SINGLE),
    SegmentOption("单页", ReaderMode.FIXED_SINGLE),
    SegmentOption("双页", ReaderMode.DOUBLE),
)

private val MODE_LABELS = listOf(
    SegmentOption("滑动", ReaderMode.VERTICAL),
    SegmentOption("单页", ReaderMode.SINGLE),
    SegmentOption("双页", ReaderMode.DOUBLE),
)

@Composable
internal fun readerModeOptions() = if (tabletLayout) TABLET_MODE_LABELS else MODE_LABELS

@Composable
internal fun readerModeSelection(mode: ReaderMode): ReaderMode =
    if (!tabletLayout && mode == ReaderMode.FIXED_SINGLE) ReaderMode.SINGLE else mode

/**
 * 画质的两段。**与设置页同一套措辞** —— 同一件事在两处不能有两个名字
 * （这里以前叫「高速模式」，是个开关）。
 */
private val QUALITY_LABELS = listOf(
    SegmentOption("原图", false),
    SegmentOption("快速", true),
)

/** 翻页方向的两段。 */
private val DIRECTION_LABELS = listOf(
    SegmentOption("从左往右", ReaderDirection.LTR),
    SegmentOption("从右往左", ReaderDirection.RTL),
)

/** 自动滚动速度的三档。措辞就是 [AutoSpeed.label] —— 设置页那一行用的是同一份。 */
private val AUTO_SPEED_LABELS: List<SegmentOption<AutoSpeed>> =
    AutoSpeed.entries.map { SegmentOption(it.label, it) }

/**
 * 阅读设置面板的两段。分段控件上那两个 `label` 就是它 —— 只有这一个语境，所以留在本文件。
 *
 * ⚠️ 图标不是装饰：下面那些设置行用的是**同一个** [CapsuleSegmentedButton]，顶上这一枚
 * 不靠图标就只剩「也是分段控件」这一条信息，用户分不清它是分节还是又一个设置项。
 */
enum class SheetSection(val label: String, val icon: ImageVector) {
    PICTURE("画面", Icons.Outlined.Image),
    OTHER("其他", Icons.Outlined.MoreHoriz),
}

/**
 * 阅读设置面板，分「画面」与「其他」两段：
 *
 * - **画面** —— 阅读质量 + 画面调节。
 * - **其他** —— 阅读方式 / 翻页方向 / 双指缩放 / 自动滚动速度。
 *
 * 用顶部那枚通栏分段控件切换（**同一个弹层、同一个入口**，不是两个面板）。分段图的是
 * **高度**：十项叠起来约 700dp、接近满屏，分段之后只取**较高的那一段**（约 430dp）。
 *
 * 那两枚分段**带图标**：下面那些设置行用的是同一个控件，不靠图标就分不出「这是分节」
 * 还是「又一个设置项」。
 *
 * ## 四项是「本次阅读」的临时选择，后两项落盘
 *
 * 阅读方式 / 阅读质量 / 翻页方向 / 自动滚动速度的**默认值**住在设置页的「阅读设置」里；
 * 这个弹层改的是**这一次**，退出阅读器即还原。所以 [ReaderViewModel.setMode] 那几个不写
 * DataStore —— 用户在阅读器里随手切一下不该把他的默认也改掉。
 *
 * 双指缩放与画面调节不同，仍然落盘：它们是「调一次管很久」的观感设置，不是这次读什么。
 *
 * ## 为什么这些东西在弹层里，不在底栏上
 *
 * 它们**全是落盘的设置**（改一次管很久），而底栏那一行留给每次翻页都要碰的东西 ——
 * 进度条。四行控件码在底栏上正是「阅读界面不透气」的来源。
 *
 * ## ⚠️ scrim 必须是透明的
 *
 * 调色是**看着画面调**的事。`ModalBottomSheet` 默认会盖一层黑色遮罩，用户按遮罩后的
 * 观感把亮度调高，松手一看实际画面是过曝的。所以这里显式 `scrimColor = Color.Transparent`
 * —— 点面板外面仍然能关掉，只是不再变暗。
 *
 * ## 实时预览与落盘分开
 *
 * 拖滑杆时每一帧都写 DataStore 是没必要的磁盘写入，所以 [onPreview] 只改内存状态，
 * [onCommit]（松手 / 关面板）才落盘。见 `ReaderViewModel.previewImageAdjust`。
 *
 * ## 面板高度必须收敛
 *
 * 不能铺满整屏 —— 铺满了就没画面可调了。分段控件的部分作用就是这个。
 *
 * 每段另外套一层 [GroupScroll] 兜住超屏（小屏 / 大字号）：限高 + 可滚动，而不是像
 * 改前那样内容直接溢出、底部的滑杆被裁掉。也**不用 `LazyColumn`**：本 App 的
 * `ModalBottomSheet` 给 `LazyColumn` 的是无限高约束，会崩。
 *
 * ## 为什么行件不用 `SettingsSwitchRow` / `SettingsCard`
 *
 * 那是一套**设置页**的语言（`cardContainer` 底 + 28dp 外圆角的分组卡）。
 * 这里是一个**面板**，和同文件里的 [AdjustSlider] 是同一个语境 —— 标签在左、控件在右，
 * 底只有弹层自己这一层。往弹层里再塞一层卡片就是「一层底套一层底」。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderSettingsSheet(
    mode: ReaderMode,
    highSpeed: Boolean,
    direction: ReaderDirection,
    zoomEnabled: Boolean,
    autoSpeed: AutoSpeed,
    adjust: ImageAdjust,
    section: SheetSection,
    onModeChange: (ReaderMode) -> Unit,
    onHighSpeedChange: (Boolean) -> Unit,
    onDirectionChange: (ReaderDirection) -> Unit,
    onToggleZoom: () -> Unit,
    onAutoSpeedChange: (AutoSpeed) -> Unit,
    onPreview: (ImageAdjust) -> Unit,
    onCommit: () -> Unit,
    onSectionChange: (SheetSection) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    ModalBottomSheet(
        onDismissRequest = {
            onCommit()
            onDismiss()
        },
        sheetState = sheetState,
        // 见上：透明遮罩，否则用户是「隔着黑纱」在调色
        scrimColor = Color.Transparent,
    ) {
        // 阅读器里系统栏是藏着的，弹层有自己的 window，得再藏一次
        ImmersiveDialogWindow()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg)
                .navigationBarsPadding()
                // 两段高度差约 200dp（画面约 470 / 其他约 260）。不补这一层的话，切段时
                // 弹层顶边是**瞬间跳**过去的 —— `ModalBottomSheet` 的高度就是内容高度。
                // 用「展开收起」那一档 spec，把高度差做成滑上去 / 滑下来。
                .animateContentSize(Motion.settleSize),
        ) {
            // 通栏两段 —— 它就是这一屏的头部。原来的「阅读设置」标题行删掉了：
            // 「左标签 + 右分段」是这个弹层每一行的版式，标题照那个摆会被读成一个设置项。
            CapsuleSegmentedButton(
                options = SheetSection.entries.map {
                    SegmentOption(it.label, it, icon = it.icon)
                },
                selectedValue = section,
                onOptionSelected = onSectionChange,
                modifier = Modifier.padding(vertical = Spacing.sm),
            )
            GroupScroll {
                // 两段各自自带 `spacedBy` —— `GroupScroll` 里那个 `Column` 不带 arrangement。
                when (section) {
                    SheetSection.PICTURE -> PictureSection(
                        highSpeed = highSpeed,
                        adjust = adjust,
                        onHighSpeedChange = onHighSpeedChange,
                        onPreview = onPreview,
                        onCommit = onCommit,
                    )

                    SheetSection.OTHER -> OtherSection(
                        mode = mode,
                        direction = direction,
                        zoomEnabled = zoomEnabled,
                        autoSpeed = autoSpeed,
                        onModeChange = onModeChange,
                        onDirectionChange = onDirectionChange,
                        onToggleZoom = onToggleZoom,
                        onAutoSpeedChange = onAutoSpeedChange,
                    )
                }
            }
        }
    }
}

/**
 * 「画面」段：阅读质量 + 画面调节。
 *
 * 画面调节归这一段是因为它**要边看图边调** —— 弹层用透明遮罩、KDoc 强调「铺满了就没
 * 画面可调」，说的都是它。
 */
@Composable
private fun PictureSection(
    highSpeed: Boolean,
    adjust: ImageAdjust,
    onHighSpeedChange: (Boolean) -> Unit,
    onPreview: (ImageAdjust) -> Unit,
    onCommit: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        SegmentedRow(
            label = "阅读质量",
            options = QUALITY_LABELS,
            selected = highSpeed,
            onSelect = onHighSpeedChange,
        )

        HorizontalDivider(
            modifier = Modifier.padding(vertical = Spacing.sm),
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "画面调节",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            PillButton(
                text = "重置",
                onClick = {
                    onPreview(ImageAdjust())
                    onCommit()
                },
                // 已经在默认值上就没什么可重置的
                enabled = !adjust.isDefault,
            )
        }

        AdjustSlider(
            label = "灰度",
            value = adjust.grayscale,
            range = ImageAdjust.GRAYSCALE_RANGE,
            display = percent(adjust.grayscale),
            onPreview = { onPreview(adjust.copy(grayscale = it)) },
            onCommit = onCommit,
        )
        AdjustSlider(
            label = "饱和度",
            value = adjust.saturation,
            range = ImageAdjust.SATURATION_MIN..ImageAdjust.SATURATION_MAX,
            display = percent(adjust.saturation),
            onPreview = { onPreview(adjust.copy(saturation = it)) },
            onCommit = onCommit,
        )
        AdjustSlider(
            label = "亮度",
            value = adjust.brightness,
            range = ImageAdjust.BRIGHTNESS_RANGE,
            // 亮度是加性偏移，正负号有意义 —— 单独用带符号的格式
            display = "%+.0f%%".format(adjust.brightness * 100f),
            onPreview = { onPreview(adjust.copy(brightness = it)) },
            onCommit = onCommit,
        )
        AdjustSlider(
            label = "对比度",
            value = adjust.contrast,
            range = ImageAdjust.CONTRAST_RANGE,
            display = percent(adjust.contrast),
            onPreview = { onPreview(adjust.copy(contrast = it)) },
            onCommit = onCommit,
        )
    }
}

/** 「其他」段：阅读方式 / 翻页方向 / 双指缩放 / 自动滚动速度。 */
@Composable
private fun OtherSection(
    mode: ReaderMode,
    direction: ReaderDirection,
    zoomEnabled: Boolean,
    autoSpeed: AutoSpeed,
    onModeChange: (ReaderMode) -> Unit,
    onDirectionChange: (ReaderDirection) -> Unit,
    onToggleZoom: () -> Unit,
    onAutoSpeedChange: (AutoSpeed) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        SegmentedRow(
            label = "阅读方式",
            options = readerModeOptions(),
            selected = readerModeSelection(mode),
            onSelect = onModeChange,
        )
        // 上下滚动没有左右之分 —— 这一档的方向没有意义，整行禁用。
        // 默认值在设置页的「阅读设置」里，那里同样按这一条置灰。
        SegmentedRow(
            label = "翻页方向",
            options = DIRECTION_LABELS,
            selected = direction,
            enabled = mode != ReaderMode.VERTICAL,
            onSelect = onDirectionChange,
        )
        // 关掉之后这一页只剩滚动 / 翻页 —— 给「总是双指误触放大」的人一个出口。
        // ⚠️ 与上面两项相反：这一项**要落盘**，不然每次进阅读器又自己开回来。
        ToggleRow(label = "双指缩放", checked = zoomEnabled, onToggle = onToggleZoom)

        // 自动模式的刻度。开关不在这里（顶栏那一枚），这里只定速度 ——
        // 开关是「这次要自动看」的动作，速度是改一次管很久的口径。
        SegmentedRow(
            label = "自动滚动速度",
            options = AUTO_SPEED_LABELS,
            selected = autoSpeed,
            onSelect = onAutoSpeedChange,
        )
    }
}

/**
 * 一行分段控件：标签在左、分段在右。
 *
 * 走全 App 那个 [CapsuleSegmentedButton]，**与设置页「阅读设置」那三行是同一个控件**
 * （那边叫 `ChoiceBlock`）—— 同一件事在弹层和设置页里不该长得不一样。
 *
 * ⚠️ **不要换回 M3 原生的 `SegmentedButton`**：它 `icon` 槽位默认画一个选中对勾，而那个
 * 槽位的宽度是**无条件保留**的（M3 布局里 `IconSize + IconSpacing`），传 `icon = {}` 去掉
 * 对勾之后文字**不会回到正中** —— 「从左往右」这种长一点的标签会明显偏左。
 *
 * ⚠️ **`fillWidth = false` 必须传** —— 段是 `weight(1f)`，不关掉会把左边的标签挤成零宽。
 * 同理这里**不传 `weight(1f)` 给整行**：三段等宽撑满整屏是「密」的一大来源。
 *
 * ⚠️ `enabled` 要真的传下去：面板这一层没有「整卡降透明度」那种兜底，
 * 不传的话禁用态只是不响应点击、观感上毫无变化。
 */
@Composable
private fun <T> SegmentedRow(
    label: String,
    options: List<SegmentOption<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
            // 分段自己会灰，标签不会 —— 用设置页同一档（行内文字 0.38）
            color = disabledAware(MaterialTheme.colorScheme.onSurface, enabled),
        )
        CapsuleSegmentedButton(
            options = options,
            selectedValue = selected,
            onOptionSelected = onSelect,
            enabled = enabled,
            fillWidth = false,
            modifier = Modifier.padding(start = Spacing.sm),
        )
    }
}

/** 一行开关：标签在左、开关在右。 */
@Composable
private fun ToggleRow(label: String, checked: Boolean, onToggle: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        AppSwitch(checked = checked, onCheckedChange = { onToggle() })
    }
}

/** 0.4 → 「40%」。饱和度 / 对比度的 1.0 于是显示成「100%」，是用户熟悉的口径。 */
private fun percent(value: Float): String = "${(value * 100f).roundToInt()}%"

/**
 * 一行滑杆：左边标签、右边当前值。
 *
 * 拖动中只回调 [onPreview]（实时看效果），**松手才 [onCommit]** ——
 * 见 `ReaderSettingsSheet` 顶部关于落盘时机的说明。
 *
 * 滑杆值直接取 [value]（即 ViewModel 的实时状态，已经被 [onPreview] 更新过），
 * 不再另存一份本地值 —— 两份状态在「重置」那种外部改动下会打架。
 */
@Composable
private fun AdjustSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    display: String,
    onPreview: (Float) -> Unit,
    onCommit: () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = display,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        AppSlider(
            value = value,
            onValueChange = onPreview,
            onValueChangeFinished = onCommit,
            valueRange = range,
        )
    }
}
