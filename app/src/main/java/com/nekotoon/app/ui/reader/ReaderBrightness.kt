package com.nekotoon.app.ui.reader

import android.content.ContentResolver
import android.provider.Settings
import android.view.Window
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.progressSemantics
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrightnessHigh
import androidx.compose.material.icons.outlined.BrightnessLow
import androidx.compose.material.icons.outlined.BrightnessMedium
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import com.kyant.backdrop.Backdrop
import com.nekotoon.app.ui.common.AppSlider
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import kotlin.math.roundToInt

/** `window.attributes.screenBrightness` 里「跟随系统」的那一档。 */
internal const val FOLLOW_SYSTEM = -1f

/**
 * 亮度状态与窗口写入。
 *
 * ## 为什么值不放在 `ReaderUiState` 里
 *
 * 拖动时它**每帧都变**。`ReaderContent` 里 `when (state.mode)` 分派的那三个 reader
 * 收到的 inline lambda 参数不稳定、跳过不了，进 UiState 等于每帧重组整个页列表。
 * 只有亮度控件读它。
 *
 * ## 写入是命令式的
 *
 * 窗口写入在 [preview] 里直接做，**不经状态**。真正落盘（[onCommit]）只在松手时一次。
 */
@Stable
class BrightnessController(
    private val window: Window?,
    /** 系统当前背光（0..1）。「跟随系统」时滑块从这个值起步。 */
    private val systemBrightness: () -> Float,
) {
    /** 松手时把最终值交出去。由调用方每次组合同步进来。 */
    var onCommit: (Float) -> Unit = {}

    /**
     * 本次阅读器里最近一次设过的值。
     *
     * 与「会话记忆值」回流有一两帧的时间差，没有它的话松手那一刻滑块会先弹回旧值再跳回来。
     * 进入另一本时控制器是新的，不会把上一本的 [pending] 带过去。
     */
    private var pending: Float? = null

    /** 滑块当前显示的値：本次设过的 > 会话记忆值 > 系统当前。 */
    fun current(remembered: Float?): Float = pending ?: remembered ?: systemBrightness()

    /** 拖动中直接写窗口（每帧调用，不落盘）。 */
    fun preview(value: Float) {
        pending = value
        window?.attributes = window.attributes.apply { screenBrightness = value }
    }

    /** 松手落盘一次。 */
    fun commit(value: Float) {
        pending = value
        onCommit(value)
    }
}

/** 平板亮度条和进度条并排，拖动时只更新窗口背光。 */
@Composable
internal fun TabletBrightnessSlider(
    controller: BrightnessController,
    remembered: Float?,
    modifier: Modifier = Modifier,
) {
    var scrub by remember { mutableStateOf<Float?>(null) }
    val value = scrub ?: controller.current(remembered)
    Row(
        modifier = modifier.padding(horizontal = Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = brightnessIcon(value),
            contentDescription = null,
            tint = readerChromeTint(),
            modifier = Modifier.size(Sizes.IconRow),
        )
        AppSlider(
            value = value,
            onValueChange = {
                scrub = it
                controller.preview(it)
            },
            onValueChangeFinished = {
                scrub?.let(controller::commit)
                scrub = null
            },
            activeTrackColor = Color.White.copy(alpha = 0.92f),
            inactiveTrackColor = Color.White.copy(alpha = 0.22f),
            modifier = Modifier
                .padding(start = Spacing.sm)
                .progressSemantics(value)
                .semantics {
                    contentDescription = "屏幕亮度"
                    setProgress {
                        val target = it.coerceIn(0f, 1f)
                        controller.preview(target)
                        controller.commit(target)
                        true
                    }
                },
        )
    }
}

/**
 * 阅读器左侧的亮度滑轨：**与上下两条控制栏同进同出**。
 *
 * 里面是「太阳图标 / 竖直轨道 / 百分比」三段，整体是一枚玻璃胶囊，形态与两条控制栏同源。
 * 上下各让出控制栏的高度，所以在任何屏高下都不会和栏叠在一起；矮屏（横屏）按剩余空间收窄。
 *
 * 换掉了原来「沿左侧 1/4 屏宽竖直拖动」的手势：那套不管控制栏在不在一律生效，
 * 起手区又正好压在左侧点击翻页区上，很容易误触。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BrightnessRail(
    controller: BrightnessController,
    /** 本次会话记住的值（`state.brightness`）。`null` = 跟随系统。 */
    remembered: Float?,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
) {
    var scrub by remember { mutableStateOf<Float?>(null) }
    val value = scrub ?: controller.current(remembered)

    Box(
        modifier = modifier
            .fillMaxHeight()
            // 与两条控制栏同一套 inset：系统栏藏着，*IgnoringVisibility 才报得出本该占的高度。
            .windowInsetsPadding(
                WindowInsets.statusBarsIgnoringVisibility.union(WindowInsets.displayCutout),
            )
            .windowInsetsPadding(
                WindowInsets.navigationBarsIgnoringVisibility
                    .union(WindowInsets.mandatorySystemGestures)
                    .only(WindowInsetsSides.Bottom),
            )
            .padding(
                start = Spacing.lg,
                // 顶栏 = 上留白 + 栏高；底部那摞浮起面见 `ReaderChromeOverlap`。
                top = Spacing.md + Sizes.ToolbarHeight,
                bottom = Sizes.ReaderChromeOverlap,
            ),
        contentAlignment = Alignment.Center,
    ) {
        // 控制中心式竖直亮度胶囊：暗色玻璃底 + 内部柔白水位填充 + 底部太阳图标
        Box(
            modifier = Modifier
                .heightIn(max = Sizes.BrightnessRailMaxHeight)
                .fillMaxHeight()
                .width(Sizes.IconButtonSlot)
                .readerDarkGlass(
                    shape = AppShapes.Button,
                    backdrop = backdrop,
                    minDimension = Sizes.IconButtonSlot,
                )
                .clip(AppShapes.Button),
            contentAlignment = Alignment.BottomCenter,
        ) {
            VerticalBrightnessFillSlider(
                value = value,
                onPreview = { scrub = it; controller.preview(it) },
                onCommit = { scrub = null; controller.commit(it) },
                modifier = Modifier.fillMaxSize(),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = Spacing.md),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    imageVector = brightnessIcon(value),
                    contentDescription = "亮度 ${(value * 100f).roundToInt()}%",
                    tint = if (value > 0.28f) ReaderGlassBody else readerChromeTint(),
                    modifier = Modifier.size(Sizes.IconRow),
                )
            }
        }
    }
}

/**
 * 滑轨顶上的太阳跟着当前亮度换档，读数之外再给一个一眼可辨的标记。
 * 分界取三等分附近，低档的太阳只有内核、高档的芒线更长。
 */
private fun brightnessIcon(value: Float): ImageVector = when {
    value < BRIGHTNESS_MEDIUM_MIN -> Icons.Outlined.BrightnessLow
    value < BRIGHTNESS_HIGH_MIN -> Icons.Outlined.BrightnessMedium
    else -> Icons.Outlined.BrightnessHigh
}

/** 三档图标的分界（0..1）。 */
private const val BRIGHTNESS_MEDIUM_MIN = 0.34f
private const val BRIGHTNESS_HIGH_MIN = 0.67f

/**
 * 控制中心式全填充亮度滑块：整枚胶囊可点可拖，从底部向上填充柔和纯白水位。
 */
@Composable
private fun VerticalBrightnessFillSlider(
    value: Float,
    onPreview: (Float) -> Unit,
    onCommit: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val fillColor = Color.White.copy(alpha = 0.88f)
    val preview = rememberUpdatedState(onPreview)
    val commit = rememberUpdatedState(onCommit)

    Box(
        modifier = modifier
            .progressSemantics(value)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    var fraction = fractionAt(down.position.y, size.height.toFloat())
                    preview.value(fraction)
                    down.consume()
                    drag(down.id) { change ->
                        fraction = fractionAt(change.position.y, size.height.toFloat())
                        preview.value(fraction)
                        change.consume()
                    }
                    commit.value(fraction)
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val fillHeight = size.height * value.coerceIn(0f, 1f)
            if (fillHeight > 0f) {
                drawRect(
                    color = fillColor,
                    topLeft = Offset(0f, size.height - fillHeight),
                    size = Size(size.width, fillHeight),
                )
            }
        }
    }
}

private fun fractionAt(y: Float, height: Float): Float {
    val span = height.coerceAtLeast(1f)
    return 1f - (y / span).coerceIn(0f, 1f)
}

/**
 * 窗口背光的**进出计数**。
 *
 * 合集切话时新旧两个阅读器会重叠：新的一话先组合、旧的转场结束才销毁。
 * 如果旧实例在自己的 `onDispose` 里无条件把窗口还原成跟随系统，就会把新一话
 * 刚设好的亮度抹掉（表现为「切话后亮度弹回系统」）。与 `ReaderImmersive` 同一个问题，
 * 用同一套计数解决：最后一个阅读器离开时才还原。
 *
 * 窗口背光只有阅读器会写（`applyScreenBrightness` 的唯一调用方在这里），
 * 所以「退出」就是无条件回到跟随系统，不需要记进门前那个值。
 */
internal object ReaderBrightnessScope {
    private var depth = 0

    @Synchronized
    fun enter() {
        depth++
    }

    @Synchronized
    fun exit(window: Window?) {
        if (depth > 0) depth--
        if (depth == 0) window?.applyScreenBrightness(null)
    }
}

/**
 * 读系统当前背光（0..1）。**读**系统设置不需要权限，只有写才要 `WRITE_SETTINGS`。
 *
 * 读不到时回落到约 50% —— 绝不返回 0，那会让滑块的起点变成「全黑」。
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
