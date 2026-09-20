package com.wnacgreader.app.ui.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.wnacgreader.app.data.prefs.ImageAdjust
import com.wnacgreader.app.ui.theme.Spacing
import kotlin.math.roundToInt

/**
 * 画面调节面板：灰度 / 饱和度 / 亮度 / 对比度，四项实时预览。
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
 * ⚠️ 面板高度必须**收敛**（这里就是几个滑杆），不能铺满整屏 —— 铺满了就没画面可调了。
 * 也不用 `LazyColumn`：本 App 的 `ModalBottomSheet` 给 `LazyColumn` 的是无限高约束，会崩。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageAdjustSheet(
    adjust: ImageAdjust,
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "画面调节",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f).padding(vertical = Spacing.md),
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

/** 0.4 → 「40%」。饱和度 / 对比度的 1.0 于是显示成「100%」，是用户熟悉的口径。 */
private fun percent(value: Float): String = "${(value * 100f).roundToInt()}%"

/**
 * 一行滑杆：左边标签、右边当前值。
 *
 * 拖动中只回调 [onPreview]（实时看效果），**松手才 [onCommit]** ——
 * 见 `ImageAdjustSheet` 顶部关于落盘时机的说明。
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
