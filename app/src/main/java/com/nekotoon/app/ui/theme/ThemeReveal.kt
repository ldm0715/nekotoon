package com.nekotoon.app.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.math.sqrt

/**
 * 深浅色切换的圆形展开。机制取自 NeriPlayer 的 `ThemeRevealOverlay` / `AppThemeRevealCapture`：
 * 换色前先抓一张窗口快照，换色后把快照作为「旧画面」画在新配色之上，按圆裁剪。
 *
 * - **切深色**：快照画成**圆外的环**，新配色从触点散开。
 * - **切浅色**：快照画成**收缩到触点的圆盘**，暗色收回触点。
 *
 * ⚠️ 快照是 `PixelCopy` 或 `View.draw(Canvas)` 得到的位图，经 `BitmapShader` 直接绘制 ——
 * 不用 `GraphicsLayer` 录制整棵树，也不做二次组合（组合两棵树会让 ViewModel / 请求跑两遍）。
 */

/** 快照最长边的上限。超过就等比缩小，避免大窗口一次分配几十 MB。 */
private const val SNAPSHOT_MAX_DIMENSION_PX = 4096

/** 快照本身的内存上限（堆的 1/16，且不超过 18 MiB）。 */
private const val SNAPSHOT_MAX_BYTES = 18L * 1024 * 1024
private const val SNAPSHOT_HEAP_DIVISOR = 16
private const val SNAPSHOT_BYTES_PER_PIXEL = 4

/** 收回方向的最后一段淡出占比：停在开关半径会留下一小片圆盘一帧内消失。 */
private const val REVERSE_FADE_SPAN = 0.12f

/** 掉帧时暂停圆圈而不是让它一次跳很远（NeriPlayer 同值）。 */
private const val MAX_FRAME_STEP_NANOS = 40_000_000L

/** 主题写入失败 / 没触发换色时的兜底，超时后撤掉快照，避免一直挡住新的切换。 */
private const val WATCHDOG_MILLIS = 4_000L

internal data class ThemeRevealSnapshotDimensions(val width: Int, val height: Int)

/** 快照的内存预算：堆的 1/16，下限一个像素，上限 [SNAPSHOT_MAX_BYTES]。 */
internal fun resolveThemeRevealSnapshotByteBudget(maxMemoryBytes: Long): Long =
    minOf(
        SNAPSHOT_MAX_BYTES,
        (maxMemoryBytes / SNAPSHOT_HEAP_DIVISOR)
            .coerceAtLeast(SNAPSHOT_BYTES_PER_PIXEL.toLong()),
    )

/** 快照尺寸：保持比例，同时满足最长边与总字节两个上限。 */
internal fun resolveThemeRevealSnapshotDimensions(
    width: Int,
    height: Int,
    maxDimensionPx: Int = SNAPSHOT_MAX_DIMENSION_PX,
    maxBitmapBytes: Long = SNAPSHOT_MAX_BYTES,
): ThemeRevealSnapshotDimensions {
    val safeWidth = width.coerceAtLeast(1)
    val safeHeight = height.coerceAtLeast(1)
    val maxPixels = (maxBitmapBytes / SNAPSHOT_BYTES_PER_PIXEL).coerceAtLeast(1)
    val dimensionLimit = minOf(maxDimensionPx.coerceAtLeast(1).toLong(), maxPixels).toDouble()
    val downsampleRatio = maxOf(
        1.0,
        maxOf(safeWidth, safeHeight) / dimensionLimit,
        sqrt(safeWidth.toDouble() * safeHeight / maxPixels),
    )
    return ThemeRevealSnapshotDimensions(
        width = (safeWidth / downsampleRatio).toInt().coerceAtLeast(1),
        height = (safeHeight / downsampleRatio).toInt().coerceAtLeast(1),
    )
}

/** 分段控件的第 [index] 段中心（窗口坐标）。与 NeriPlayer 的手动切换同一算法。 */
internal fun themeRevealOrigin(topLeft: Offset, size: IntSize, index: Int, count: Int): Offset {
    if (size.width <= 0 || size.height <= 0 || count <= 0) return Offset.Zero
    val segmentWidth = size.width.toFloat() / count
    return topLeft + Offset(
        x = segmentWidth * (index + 0.5f),
        y = size.height / 2f,
    )
}

/** 视图链里找宿主 Activity；找不到返回 null（快照退回 `View.draw`）。 */
internal fun Context.findHostActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

/** 一次切换的呈现参数。快照在写入主题**之前**抓，[fromDark] 用来等换色真的发生。 */
internal class ThemeRevealPresentation(
    val snapshot: ImageBitmap?,
    val fallbackColor: Color,
    val originInWindow: Offset,
    val startRadiusPx: Float,
    val reverse: Boolean,
    val fromDark: Boolean,
    val token: Int,
)

/**
 * 主题切换的请求与快照状态。
 *
 * 流程：抓快照 → 摆好覆盖层 → 调 [request] 的 `apply` 写设置 → 等换色后覆盖层开始跑。
 * 抓快照与动画期间**忽略新的切换**（NeriPlayer 的 `shouldBlockThemeModeChange` 同语义）。
 */
@Stable
class ThemeRevealState internal constructor(
    private val scope: CoroutineScope,
    private val activity: Activity?,
    private val fallbackView: View,
) {
    internal var presentation by mutableStateOf<ThemeRevealPresentation?>(null)
        private set

    private var requestToken = 0
    private var captureInFlight = false

    val busy: Boolean get() = captureInFlight || presentation != null

    fun request(
        targetDark: Boolean,
        currentDark: Boolean,
        fallbackColor: Color,
        originInWindow: Offset,
        startRadiusPx: Float,
        apply: () -> Unit,
    ) {
        if (busy) return
        // 深浅没变（比如「自动」与「浅色」之间切）就没有可展开的东西，直接写
        if (targetDark == currentDark) {
            apply()
            return
        }
        val token = ++requestToken
        captureInFlight = true
        scope.launch {
            val snapshot = runCatching {
                captureThemeRevealSnapshot(activity, fallbackView)
            }.getOrNull()
            if (token != requestToken) {
                captureInFlight = false
                return@launch
            }
            captureInFlight = false
            presentation = ThemeRevealPresentation(
                snapshot = snapshot,
                fallbackColor = fallbackColor,
                originInWindow = originInWindow,
                startRadiusPx = startRadiusPx.coerceAtLeast(1f),
                reverse = !targetDark,
                fromDark = currentDark,
                token = token,
            )
            apply()
        }
    }

    internal fun finish(token: Int) {
        if (presentation?.token == token) presentation = null
    }

    companion object {
        /** 工厂：拿到宿主 Activity 与兜底视图（都取自组合期）。 */
        @Composable
        fun remember(): ThemeRevealState {
            val context = LocalContext.current
            val view = LocalView.current
            val scope = rememberCoroutineScope()
            return remember(context, view, scope) {
                ThemeRevealState(
                    scope = scope,
                    activity = context.findHostActivity(),
                    fallbackView = view.rootView,
                )
            }
        }
    }
}

/** 页面从这里拿到当前的主题切换状态；不在 `NekoToonTheme` 之下时是 null（预览等）。 */
val LocalThemeReveal = staticCompositionLocalOf<ThemeRevealState?> { null }

/**
 * 覆盖层宿主：等 [darkTheme] 真的翻转后才开始画。
 *
 * ⚠️ 不能一摆上就播 —— 写设置是异步的，那一刻底下的界面还是旧配色，圆边看不出来，
 * 等换色那一帧开始时动画已经跑掉一截。
 */
@Composable
internal fun ThemeRevealHost(state: ThemeRevealState, darkTheme: Boolean) {
    val presentation = state.presentation ?: return
    val token = presentation.token
    LaunchedEffect(token) {
        delay(WATCHDOG_MILLIS)
        state.finish(token)
    }
    if (darkTheme == presentation.fromDark) return
    ThemeRevealOverlay(
        snapshot = presentation.snapshot,
        fallbackColor = presentation.fallbackColor,
        originInWindow = presentation.originInWindow,
        startRadiusPx = presentation.startRadiusPx,
        reverse = presentation.reverse,
        onFinished = { state.finish(token) },
    )
}

/**
 * 快照覆盖层。快照经 `BitmapShader` 当画刷：
 * 展开时画成圆外的**环**，收回时画成向触点收缩的**圆盘**（最后一段淡出）。
 */
@Composable
private fun ThemeRevealOverlay(
    snapshot: ImageBitmap?,
    fallbackColor: Color,
    originInWindow: Offset,
    startRadiusPx: Float,
    reverse: Boolean,
    onFinished: () -> Unit,
) {
    var containerOffset by remember { mutableStateOf(Offset.Zero) }
    var finished by remember { mutableStateOf(false) }
    val currentOnFinished by rememberUpdatedState(onFinished)
    val progress = remember { mutableFloatStateOf(0f) }
    val finish = {
        if (!finished) {
            finished = true
            currentOnFinished()
        }
    }
    DisposableEffect(Unit) {
        onDispose(finish)
    }

    val durationMillis = if (reverse) Motion.Duration.RevealCollapse else Motion.Duration.RevealExpand
    val easing = if (reverse) Motion.Easing.RevealCollapse else Motion.Easing.RevealExpand
    LaunchedEffect(Unit) {
        try {
            progress.floatValue = 0f
            val durationNanos = durationMillis * 1_000_000L
            var elapsed = 0L
            var last = withFrameNanos { it }
            while (elapsed < durationNanos) {
                val now = withFrameNanos { it }
                elapsed += (now - last).coerceIn(0L, MAX_FRAME_STEP_NANOS)
                last = now
                progress.floatValue = easing.transform(
                    (elapsed.toFloat() / durationNanos).coerceIn(0f, 1f),
                )
            }
        } finally {
            finish()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { containerOffset = it.positionInWindow() }
            .drawWithCache {
                val brush: Brush = snapshot?.let { image ->
                    val bitmap = image.asAndroidBitmap()
                    val shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                    shader.setLocalMatrix(
                        Matrix().apply {
                            setScale(size.width / bitmap.width, size.height / bitmap.height)
                        },
                    )
                    ShaderBrush(shader)
                } ?: SolidColor(fallbackColor)
                val origin = originInWindow - containerOffset
                val maxRadius = maxRevealRadius(origin, size).coerceAtLeast(1f)
                val initialRadius = startRadiusPx.coerceIn(1f, maxRadius)
                onDrawBehind {
                    val fraction = progress.floatValue
                    if (reverse) {
                        // 暗色收回：快照缩到触点，最后一段压 alpha，别留一个突然消失的小圆
                        val radius = maxRadius * (1f - fraction)
                        val alpha = ((1f - fraction) / REVERSE_FADE_SPAN).coerceIn(0f, 1f)
                        if (fraction < 1f && radius > 0.5f && alpha > 0f) {
                            drawCircle(brush = brush, radius = radius, center = origin, alpha = alpha)
                        }
                    } else {
                        // 深色散开：把快照画成圆外的环，圆内露出底下已经换好的新配色
                        val radius = initialRadius + (maxRadius - initialRadius) * fraction
                        val ringWidth = maxRadius - radius
                        if (ringWidth > 0.5f) {
                            drawCircle(
                                brush = brush,
                                radius = radius + ringWidth / 2f,
                                center = origin,
                                style = Stroke(width = ringWidth + 1f),
                            )
                        }
                    }
                }
            },
    )
}

private fun maxRevealRadius(origin: Offset, size: Size): Float {
    val corners = listOf(
        Offset.Zero,
        Offset(size.width, 0f),
        Offset(0f, size.height),
        Offset(size.width, size.height),
    )
    return corners.maxOf { corner -> (corner - origin).getDistance() }
}

/** 抓窗口快照；PixelCopy 不可用（如禁止截图）时退回把 `View` 画进位图。 */
internal suspend fun captureThemeRevealSnapshot(
    activity: Activity?,
    fallbackView: View,
): ImageBitmap? {
    val windowBitmap = activity?.let { runCatching { captureWindowSnapshot(it) }.getOrNull() }
    return windowBitmap?.asImageBitmap() ?: captureFallbackSnapshot(fallbackView)
}

private suspend fun captureWindowSnapshot(activity: Activity): Bitmap? =
    suspendCancellableCoroutine { continuation ->
        val decorView = activity.window.decorView
        if (minOf(decorView.width, decorView.height) <= 0) {
            continuation.resume(null)
            return@suspendCancellableCoroutine
        }
        val dimensions = resolveThemeRevealSnapshotDimensions(
            width = decorView.width,
            height = decorView.height,
            maxBitmapBytes = resolveThemeRevealSnapshotByteBudget(Runtime.getRuntime().maxMemory()),
        )
        val bitmap = Bitmap.createBitmap(
            dimensions.width,
            dimensions.height,
            Bitmap.Config.ARGB_8888,
        )
        PixelCopy.request(
            activity.window,
            bitmap,
            { result ->
                continuation.resume(if (result == PixelCopy.SUCCESS) bitmap else null)
            },
            Handler(Looper.getMainLooper()),
        )
    }

private suspend fun captureFallbackSnapshot(view: View): ImageBitmap? =
    withContext(Dispatchers.Main.immediate) {
        runCatching {
            if (minOf(view.width, view.height) <= 0) return@runCatching null
            val dimensions = resolveThemeRevealSnapshotDimensions(
                width = view.width,
                height = view.height,
                maxBitmapBytes = resolveThemeRevealSnapshotByteBudget(
                    Runtime.getRuntime().maxMemory(),
                ),
            )
            Bitmap.createBitmap(
                dimensions.width,
                dimensions.height,
                Bitmap.Config.ARGB_8888,
            ).also { bitmap ->
                val canvas = Canvas(bitmap)
                canvas.scale(
                    dimensions.width.toFloat() / view.width.toFloat(),
                    dimensions.height.toFloat() / view.height.toFloat(),
                )
                view.draw(canvas)
            }.asImageBitmap()
        }.getOrNull()
    }
