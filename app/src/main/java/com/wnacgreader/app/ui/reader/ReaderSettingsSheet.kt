package com.wnacgreader.app.ui.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.wnacgreader.app.data.prefs.ImageAdjust
import com.wnacgreader.app.data.prefs.ReaderMode
import com.wnacgreader.app.ui.theme.Spacing
import kotlin.math.roundToInt

/** 三种阅读方式的分段控件文案。顺序即展示顺序。 */
private val MODE_LABELS = listOf(
    ReaderMode.VERTICAL to "滑动",
    ReaderMode.SINGLE to "单页",
    ReaderMode.DOUBLE to "双页",
)

/**
 * 阅读设置面板：阅读方式 / 高速模式 / 双指缩放 / 画面调节。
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
    zoomEnabled: Boolean,
    adjust: ImageAdjust,
    onModeChange: (ReaderMode) -> Unit,
    onToggleHighSpeed: () -> Unit,
    onToggleZoom: () -> Unit,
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "阅读方式",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                // ⚠️ **不传 `Modifier.weight(1f)`** —— 在底栏上时三段等宽撑满整屏是
                // 「密」的一大来源；这里让它贴内容宽。
                //
                // ⚠️ 但要**传小 `contentPadding`**：默认左右各 24dp 会把三个词挤到折行。
                SingleChoiceSegmentedButtonRow {
                    MODE_LABELS.forEachIndexed { index, (value, label) ->
                        SegmentedButton(
                            selected = mode == value,
                            onClick = { onModeChange(value) },
                            shape = SegmentedButtonDefaults.itemShape(index, MODE_LABELS.size),
                            contentPadding = PaddingValues(horizontal = Spacing.md),
                        ) { Text(label, maxLines = 1) }
                    }
                }
            }

            ToggleRow(label = "高速模式", checked = highSpeed, onToggle = onToggleHighSpeed)
            // 关掉之后这一页只剩滚动 / 翻页 —— 给「总是双指误触放大」的人一个出口。
            // ⚠️ 状态要落盘，不然每次进阅读器又自己开回来。
            ToggleRow(label = "双指缩放", checked = zoomEnabled, onToggle = onToggleZoom)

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
                TextButton(
                    onClick = {
                        onPreview(ImageAdjust())
                        onCommit()
                    },
                    // 已经在默认值上就没什么可重置的
                    enabled = !adjust.isDefault,
                ) { Text("重置") }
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
