package com.wnacgreader.app.ui.reader

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import coil3.compose.AsyncImage
import com.wnacgreader.app.data.repo.ReaderPage
import com.wnacgreader.app.ui.common.LocalWorkMode
import com.wnacgreader.app.ui.common.imagesSuppressed
import com.wnacgreader.app.ui.common.workSafeImageModel
import kotlin.math.max

private const val MAX_SCALE = 4f

/** 缩放状态。放大后要把外层滚动 / 翻页锁住，否则手势会打架。 */
class ZoomState {
    var scale by mutableFloatStateOf(1f)
    var offset by mutableStateOf(Offset.Zero)
    val isZoomed: Boolean get() = scale > 1.01f

    fun reset() {
        scale = 1f
        offset = Offset.Zero
    }

    /** 夹住平移范围，别让图被拖出屏幕外面。 */
    fun clampOffset(containerWidth: Float, containerHeight: Float) {
        val maxX = max(0f, (containerWidth * (scale - 1f)) / 2f)
        val maxY = max(0f, (containerHeight * (scale - 1f)) / 2f)
        offset = Offset(offset.x.coerceIn(-maxX, maxX), offset.y.coerceIn(-maxY, maxY))
    }
}

/**
 * 单页图片：按 [ReaderPage.width] / [ReaderPage.height] 预分配占位（避免加载完布局跳动），
 * 支持双指缩放、双击缩放、放大后拖动。
 *
 * [onTapLeft] / [onTapRight] / [onTapCenter] 对应三个点击区域。
 * 放大状态下**不响应点击翻页** —— 那时候用户的意图是看细节，不是翻页。
 */
@Composable
fun ZoomablePage(
    page: ReaderPage,
    imageUrl: String?,
    zoom: ZoomState,
    onClickLeft: () -> Unit,
    onClickRight: () -> Unit,
    onClickCenter: () -> Unit,
    onZoomChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    fillHeight: Boolean = false,
) {
    val aspect = if (page.width > 0 && page.height > 0) {
        page.width.toFloat() / page.height.toFloat()
    } else {
        0.72f
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .then(if (fillHeight) Modifier.fillMaxSize() else Modifier.aspectRatio(aspect))
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        val density = LocalDensity.current
        val containerWidth = with(density) { maxWidth.toPx() }
        val containerHeight = with(density) { maxHeight.toPx() }

        val animatedScale by animateFloatAsState(zoom.scale, label = "scale")

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = animatedScale
                    scaleY = animatedScale
                    translationX = zoom.offset.x
                    translationY = zoom.offset.y
                }
                .pointerInput(Unit) { pinchAndPan(zoom, containerWidth, containerHeight, onZoomChanged) }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (zoom.isZoomed) zoom.reset() else zoom.scale = 2f
                            onZoomChanged(zoom.isZoomed)
                        },
                        onTap = { position ->
                            if (zoom.isZoomed) return@detectTapGestures
                            val third = size.width / 3f
                            when {
                                position.x < third -> onClickLeft()
                                position.x > third * 2 -> onClickRight()
                                else -> onClickCenter()
                            }
                        },
                    )
                },
        ) {
            // 工作场合模式下「不出图」—— 完全不发请求，只给页码占位
            if (imagesSuppressed(LocalWorkMode.current)) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "第 ${page.displayNumber} 页",
                        color = Color.White.copy(alpha = 0.6f),
                    )
                }
            } else {
                AsyncImage(
                    model = workSafeImageModel(imageUrl),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

/**
 * 缩放 / 拖动，**只在必要时消费事件**。
 *
 * ⚠️ 这里不能直接用 `detectTransformGestures` —— 它把单指拖动也当成 pan，
 * 一过触摸阈值就 `consume()` 掉事件，外层的 `LazyColumn` / `HorizontalPager`
 * 拿到的是已消费的事件，**整本漫画就滚不动也翻不了页**。
 *
 * 所以规则是：
 * - 单指 + 未放大 → **完全不消费**，交给外层滚动 / 翻页
 * - 双指 → 缩放 + 平移，消费
 * - 已放大后的单指 → 拖动图片，消费（此时外层也被 `userScrollEnabled=false` 锁住）
 */
private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.pinchAndPan(
    zoom: ZoomState,
    containerWidth: Float,
    containerHeight: Float,
    onZoomChanged: (Boolean) -> Unit,
) {
    awaitEachGesture {
        // requireUnconsumed = false：点击手势会先 consume 掉 down，这里仍要能收到
        awaitFirstDown(requireUnconsumed = false)
        var event: PointerEvent
        do {
            event = awaitPointerEvent()

            val pressedCount = event.changes.count { it.pressed }
            val twoFingers = pressedCount >= 2
            val handling = twoFingers || zoom.scale > 1f
            if (!handling) continue        // 单指未放大 —— 让事件流过去

            val zoomChange = event.calculateZoom()
            val panChange = event.calculatePan()
            val wasZoomed = zoom.isZoomed

            zoom.scale = (zoom.scale * zoomChange).coerceIn(1f, MAX_SCALE)
            if (zoom.scale <= 1f) {
                zoom.offset = Offset.Zero
            } else {
                zoom.offset += panChange
                zoom.clampOffset(containerWidth, containerHeight)
            }
            if (wasZoomed != zoom.isZoomed) onZoomChanged(zoom.isZoomed)

            // 只消费真正动过的指针，别把静止的也吃掉
            event.changes.forEach { if (it.position != it.previousPosition) it.consume() }
        } while (event.changes.any { it.pressed })
    }
}
