package com.nekotoon.app.ui.reader

import android.content.ContentResolver
import android.provider.Settings
import android.view.Window
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Brightness6
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import kotlin.math.roundToInt

/** `window.attributes.screenBrightness` 里「跟随系统」的那一档。 */
internal const val FOLLOW_SYSTEM = -1f

/**
 * 亮度手势的起手区：屏幕左侧这一比例内的竖拖才算调亮度。
 *
 * 取 1/4 而不是 1/2：竖屏手机上 1/2 会把「左侧点击翻页」挤掉一半，
 * 而调亮度是偶发动作、翻页是高频动作。这里是**比例**不是 dp —— 与屏幕尺寸无关。
 */
internal const val BRIGHTNESS_STRIP_FRACTION = 0.25f

/** 亮度提示的填充透明度。只压填充，描边不动（见 `ReaderOverlayText.kt`）。 */
private const val HUD_FILL_ALPHA = 0.6f

/**
 * 亮度手势的状态与窗口写入。
 *
 * ## 为什么值不放在 `ReaderUiState` 里
 *
 * 它**每帧都变**（拖动跟随）。`ReaderContent` 里 `when (state.mode)` 分派的那三个 reader
 * 收到的 inline lambda 参数不稳定、跳过不了，进 UiState 等于每帧重组整个页列表。
 * 这里只有 [BrightnessHud] 读它，重组面就只有那一个小胶囊。
 *
 * ## 写入是命令式的
 *
 * 窗口写入在 [drag] 里直接做，**不经状态**。真正落盘（[onCommit]）只在松手时一次 ——
 * 每帧走一遍 DataStore 会积压写入。
 */
@Stable
class BrightnessController(
    private val window: Window?,
    /** 系统当前背光（0..1）。「跟随系统」时用它当起手基线。 */
    private val systemBrightness: () -> Float,
) {
    /** 拖动中。HUD 的显隐读它。 */
    var dragging by mutableStateOf(false)
        private set

    /** 当前值（0..1）。拖动结束后**保持**最后的值 —— 淡出动画期间内容还会再画一次。 */
    var value by mutableStateOf(0f)
        private set

    /** 本次组合里读到的记忆值。`null` = 跟随系统。由调用方每次组合同步进来。 */
    var remembered: Float? = null

    /** 松手时把最终值交出去。由调用方每次组合同步进来。 */
    var onCommit: (Float) -> Unit = {}

    private var base = 0f

    /**
     * 起手。基线取「记忆值 ?: 系统当前值」——
     * ⚠️ 不能从 0 起算：`screenBrightness` 是 `-1f`（跟随系统）时，从 0 起会让屏幕先黑一下。
     */
    fun begin() {
        base = remembered ?: systemBrightness()
    }

    /**
     * 拖动。[dy] 是从按下点算起的累计纵向位移（向上为负）。
     *
     * 灵敏度是**一屏高 = 100% 行程** —— 竖屏上拇指移动约 1/3 屏走完 1/3 亮度。
     */
    fun drag(dy: Float, viewportHeight: Float) {
        if (viewportHeight <= 0f) return
        val next = (base - dy / viewportHeight).coerceIn(0f, 1f)
        value = next
        dragging = true
        window?.attributes = window.attributes.apply { screenBrightness = next }
    }

    /** 松手。落盘一次，HUD 走淡出。 */
    fun end() {
        if (!dragging) return
        dragging = false
        onCommit(value)
    }
}

/**
 * 拖动时才出现的亮度提示：太阳图标 + 百分比。
 *
 * **无底**，填充压到 60% 保持「淡」，但**描边照常**（[OutlinedText] / [OutlinedIcon]）——
 * 「淡」是压低填充，不能靠去掉描边，否则白字糊在白页上就没了。见 `ReaderOverlayText.kt`。
 *
 * 位置由调用方给（左侧、垂直居中）—— 贴着拇指正在拖的那条，手指不会盖住读数。
 */
@Composable
fun BrightnessHud(controller: BrightnessController, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = controller.dragging,
        enter = fadeIn(Motion.fade()),
        exit = fadeOut(Motion.fade()),
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            OutlinedIcon(
                icon = Icons.Outlined.Brightness6,
                modifier = Modifier.size(Sizes.IconRow),
            )
            OutlinedText(
                text = "${(controller.value * 100f).roundToInt()}%",
                style = MaterialTheme.typography.labelMedium,
                fillAlpha = HUD_FILL_ALPHA,
            )
        }
    }
}

/**
 * 读系统当前背光（0..1）。**读**系统设置不需要权限，只有写才要 `WRITE_SETTINGS`。
 *
 * 读不到时回落到约 50% —— 绝不返回 0，那会让手势的起手基线变成「全黑」。
 */
internal fun systemScreenBrightness(resolver: ContentResolver?): Float {
    val raw = resolver
        ?.let { runCatching { Settings.System.getInt(it, Settings.System.SCREEN_BRIGHTNESS) }.getOrNull() }
        ?: 128
    return (raw / 255f).coerceIn(0f, 1f)
}

/** 把 [value] 写进窗口；`null` = 还原成跟随系统。 */
internal fun Window.applyScreenBrightness(value: Float?) {
    attributes = attributes.apply { screenBrightness = value ?: FOLLOW_SYSTEM }
}
