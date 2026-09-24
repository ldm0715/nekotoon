package com.nekotoon.app.ui.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.nekotoon.app.data.prefs.AutoSpeed
import com.nekotoon.app.data.prefs.ImageAdjust
import com.nekotoon.app.data.prefs.ReaderDirection
import com.nekotoon.app.data.prefs.ReaderMode
import com.nekotoon.app.ui.common.CapsuleSegmentedButton
import com.nekotoon.app.ui.common.PillButton
import com.nekotoon.app.ui.common.SegmentOption
import com.nekotoon.app.ui.common.disabledAware
import com.nekotoon.app.ui.theme.Spacing
import kotlin.math.roundToInt

/** 三种阅读方式的分段控件文案。顺序即展示顺序。 */
private val MODE_LABELS = listOf(
    SegmentOption("滑动", ReaderMode.VERTICAL),
    SegmentOption("单页", ReaderMode.SINGLE),
    SegmentOption("双页", ReaderMode.DOUBLE),
)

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
 * 阅读设置面板：阅读方式 / 阅读质量 / 翻页方向 / 双指缩放 / 自动滚动速度 / 画面调节。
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
 * 不能铺满整屏 —— 铺满了就没画面可调了。也**不用 `LazyColumn`**：本 App 的
 * `ModalBottomSheet` 给 `LazyColumn` 的是无限高约束，会崩。这里就是个普通 `Column`。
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
    onModeChange: (ReaderMode) -> Unit,
    onHighSpeedChange: (Boolean) -> Unit,
    onDirectionChange: (ReaderDirection) -> Unit,
    onToggleZoom: () -> Unit,
    onAutoSpeedChange: (AutoSpeed) -> Unit,
    onPreview: (ImageAdjust) -> Unit,
    onCommit: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = {
            onCommit()
            onDismiss()
        },
        sheetState = sheetState,
        // 见上：透明遮罩，否则用户是「隔着黑纱」在调色
        scrimColor = Color.Transparent,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            Text(
                text = "阅读设置",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(vertical = Spacing.md),
            )

            SegmentedRow(
                label = "阅读方式",
                options = MODE_LABELS,
                selected = mode,
                onSelect = onModeChange,
            )
            SegmentedRow(
                label = "阅读质量",
                options = QUALITY_LABELS,
                selected = highSpeed,
                onSelect = onHighSpeedChange,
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
            // ⚠️ 与上面三项相反：这一项**要落盘**，不然每次进阅读器又自己开回来。
            ToggleRow(label = "双指缩放", checked = zoomEnabled, onToggle = onToggleZoom)

            // 自动模式的刻度。开关不在这里（顶栏那一枚），这里只定速度 ——
            // 开关是「这次要自动看」的动作，速度是改一次管很久的口径。
            SegmentedRow(
                label = "自动滚动速度",
                options = AUTO_SPEED_LABELS,
                selected = autoSpeed,
                onSelect = onAutoSpeedChange,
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
        Switch(checked = checked, onCheckedChange = { onToggle() })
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
        Slider(
            value = value,
            onValueChange = onPreview,
            onValueChangeFinished = onCommit,
            valueRange = range,
        )
    }
}
