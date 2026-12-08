package com.nekotoon.app.ui.settings

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nekotoon.app.ui.common.PrimaryButton
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import kotlin.math.min
import kotlin.math.roundToInt

private const val MAX_CROP_SCALE = 5f

/**
 * 全屏 1:1 圆形头像裁剪浮层：支持双指缩放与单指拖动，所见即所得。
 */
@Composable
internal fun AvatarCropDialog(
    bitmap: Bitmap,
    onDismiss: () -> Unit,
    onConfirm: (CropRect) -> Unit,
) {
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    val density = LocalDensity.current
    val cropInsetPx = with(density) { (Spacing.xl * 2).toPx() }
    val ringStrokePx = with(density) { Sizes.Stroke.toPx() }

    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var scale by remember(bitmap) { mutableFloatStateOf(1f) }
    var offsetX by remember(bitmap) { mutableFloatStateOf(0f) }
    var offsetY by remember(bitmap) { mutableFloatStateOf(0f) }

    val cropSizePx = remember(viewportSize, cropInsetPx) {
        if (viewportSize.width <= 0 || viewportSize.height <= 0) {
            0f
        } else {
            (min(viewportSize.width, viewportSize.height).toFloat() - cropInsetPx).coerceAtLeast(1f)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = Sizes.TouchTarget)
                    .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "取消裁剪",
                        tint = Color.White,
                        modifier = Modifier.size(Sizes.IconBar),
                    )
                }
                Text(
                    text = "裁剪头像",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    modifier = Modifier.weight(1f),
                )
                PrimaryButton(
                    onClick = {
                        val rect = computeSourceCropRect(
                            imgWidth = bitmap.width,
                            imgHeight = bitmap.height,
                            cropSizePx = cropSizePx,
                            scale = scale,
                            offsetX = offsetX,
                            offsetY = offsetY,
                        )
                        onConfirm(rect)
                    },
                    enabled = cropSizePx > 0f,
                ) {
                    Text("完成")
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .onSizeChanged { newSize ->
                        viewportSize = newSize
                        val newCrop = (min(newSize.width, newSize.height).toFloat() - cropInsetPx)
                            .coerceAtLeast(1f)
                        val (cx, cy) = clampCropOffset(
                            offsetX = offsetX,
                            offsetY = offsetY,
                            imgWidth = bitmap.width,
                            imgHeight = bitmap.height,
                            cropSizePx = newCrop,
                            scale = scale,
                        )
                        offsetX = cx
                        offsetY = cy
                    }
                    .pointerInput(bitmap, cropSizePx) {
                        if (cropSizePx <= 0f) return@pointerInput
                        detectTransformGestures { centroid, pan, zoom, _ ->
                            val oldScale = scale
                            val newScale = (oldScale * zoom).coerceIn(1f, MAX_CROP_SCALE)
                            val zoomFactor = newScale / oldScale
                            val centerX = size.width / 2f
                            val centerY = size.height / 2f
                            val focalX = centroid.x - centerX
                            val focalY = centroid.y - centerY
                            val rawX = (offsetX - focalX) * zoomFactor + focalX + pan.x
                            val rawY = (offsetY - focalY) * zoomFactor + focalY + pan.y
                            val (cx, cy) = clampCropOffset(
                                offsetX = rawX,
                                offsetY = rawY,
                                imgWidth = bitmap.width,
                                imgHeight = bitmap.height,
                                cropSizePx = cropSizePx,
                                scale = newScale,
                            )
                            scale = newScale
                            offsetX = cx
                            offsetY = cy
                        }
                    },
            ) {
                // 底层只画原图，不进离屏合成
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (cropSizePx <= 0f) return@Canvas
                    val totalScale = baseCropScale(bitmap.width, bitmap.height, cropSizePx) * scale
                    val drawW = (bitmap.width * totalScale).roundToInt().coerceAtLeast(1)
                    val drawH = (bitmap.height * totalScale).roundToInt().coerceAtLeast(1)
                    val dstLeft = ((size.width - drawW) / 2f + offsetX).roundToInt()
                    val dstTop = ((size.height - drawH) / 2f + offsetY).roundToInt()
                    drawImage(
                        image = imageBitmap,
                        dstOffset = IntOffset(dstLeft, dstTop),
                        dstSize = IntSize(drawW, drawH),
                    )
                }

                // 上层暗色遮罩 + 圆形挖空 + 白色描边环
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
                ) {
                    if (cropSizePx <= 0f) return@Canvas
                    val radius = cropSizePx / 2f
                    val center = Offset(size.width / 2f, size.height / 2f)
                    drawRect(color = Color.Black.copy(alpha = 0.62f))
                    drawCircle(
                        color = Color.Black,
                        radius = radius,
                        center = center,
                        blendMode = BlendMode.Clear,
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.85f),
                        radius = radius,
                        center = center,
                        style = Stroke(width = ringStrokePx),
                    )
                }
            }

            Text(
                text = "双指缩放，拖动调整头像区域",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.72f),
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lg, vertical = Spacing.lg),
            )
        }
    }
}
