package com.nekotoon.app.ui.settings

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** 预览与裁剪用的解码长边上限（px），兼顾清晰度与内存占用。 */
private const val PREVIEW_MAX_EDGE_PX = 1600

/** 上传头像的输出边长上限（px）与 JPEG 压缩质量（对齐官方 0.8）。 */
private const val AVATAR_MAX_PX = 512
private const val AVATAR_JPEG_QUALITY = 80

/** 原图像素坐标系下的正方形裁剪区域。 */
internal data class CropRect(
    val left: Int,
    val top: Int,
    val size: Int,
)

/** 图片在 scale=1 时刚好铺满裁剪框所需的基础缩放比。 */
internal fun baseCropScale(imgWidth: Int, imgHeight: Int, cropSizePx: Float): Float {
    if (imgWidth <= 0 || imgHeight <= 0 || cropSizePx <= 0f) return 1f
    return max(cropSizePx / imgWidth.toFloat(), cropSizePx / imgHeight.toFloat())
}

/** 将图片中心位移限制在裁剪框不露黑边的最大范围内。 */
internal fun clampCropOffset(
    offsetX: Float,
    offsetY: Float,
    imgWidth: Int,
    imgHeight: Int,
    cropSizePx: Float,
    scale: Float,
): Pair<Float, Float> {
    if (imgWidth <= 0 || imgHeight <= 0 || cropSizePx <= 0f) return 0f to 0f
    val totalScale = baseCropScale(imgWidth, imgHeight, cropSizePx) * scale.coerceAtLeast(1f)
    val drawW = imgWidth * totalScale
    val drawH = imgHeight * totalScale
    val maxX = max(0f, (drawW - cropSizePx) / 2f)
    val maxY = max(0f, (drawH - cropSizePx) / 2f)
    return offsetX.coerceIn(-maxX, maxX) to offsetY.coerceIn(-maxY, maxY)
}

/** 将当前缩放与中心位移反推为原图像素坐标系下的正方形裁剪区域。 */
internal fun computeSourceCropRect(
    imgWidth: Int,
    imgHeight: Int,
    cropSizePx: Float,
    scale: Float,
    offsetX: Float,
    offsetY: Float,
): CropRect {
    val safeW = imgWidth.coerceAtLeast(1)
    val safeH = imgHeight.coerceAtLeast(1)
    val minEdge = min(safeW, safeH)
    if (cropSizePx <= 0f) {
        return CropRect(
            left = (safeW - minEdge) / 2,
            top = (safeH - minEdge) / 2,
            size = minEdge,
        )
    }

    val safeScale = scale.coerceAtLeast(1f)
    val (clampedX, clampedY) = clampCropOffset(offsetX, offsetY, safeW, safeH, cropSizePx, safeScale)
    val totalScale = baseCropScale(safeW, safeH, cropSizePx) * safeScale
    val drawW = safeW * totalScale
    val drawH = safeH * totalScale

    val leftInDraw = (drawW - cropSizePx) / 2f - clampedX
    val topInDraw = (drawH - cropSizePx) / 2f - clampedY

    val srcSize = (cropSizePx / totalScale).roundToInt().coerceIn(1, minEdge)
    val srcLeft = (leftInDraw / totalScale).roundToInt().coerceIn(0, safeW - srcSize)
    val srcTop = (topInDraw / totalScale).roundToInt().coerceIn(0, safeH - srcSize)
    return CropRect(left = srcLeft, top = srcTop, size = srcSize)
}

/** 解码相册图片供裁剪页展示，长边压至 1600px 以内并自动应用 EXIF 方向（API 28+）。 */
internal suspend fun decodeAvatarPreviewBitmap(context: Context, uri: Uri): Bitmap? =
    withContext(Dispatchers.IO) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val maxSide = max(info.size.width, info.size.height)
                    if (maxSide > PREVIEW_MAX_EDGE_PX) {
                        val ratio = PREVIEW_MAX_EDGE_PX.toFloat() / maxSide.toFloat()
                        val targetW = (info.size.width * ratio).roundToInt().coerceAtLeast(1)
                        val targetH = (info.size.height * ratio).roundToInt().coerceAtLeast(1)
                        decoder.setTargetSize(targetW, targetH)
                    }
                }
            } else {
                decodeSampledPreviewBitmap(context, uri)
            }
        } catch (_: Throwable) {
            null
        }
    }

/** 按指定裁剪区域裁出正方形头像、缩放到不超过 512px、压为 JPEG 并编为纯 Base64。 */
internal suspend fun cropAndEncodeAvatarToBase64(source: Bitmap, rect: CropRect): String? =
    withContext(Dispatchers.IO) {
        var cropped: Bitmap? = null
        var scaled: Bitmap? = null
        try {
            if (source.width <= 0 || source.height <= 0) return@withContext null
            val minEdge = min(source.width, source.height)
            val size = rect.size.coerceIn(1, minEdge)
            val left = rect.left.coerceIn(0, source.width - size)
            val top = rect.top.coerceIn(0, source.height - size)
            cropped = Bitmap.createBitmap(source, left, top, size, size)
            scaled = if (size > AVATAR_MAX_PX) {
                Bitmap.createScaledBitmap(cropped, AVATAR_MAX_PX, AVATAR_MAX_PX, true)
            } else {
                cropped
            }
            val out = ByteArrayOutputStream()
            if (!scaled.compress(Bitmap.CompressFormat.JPEG, AVATAR_JPEG_QUALITY, out)) {
                return@withContext null
            }
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } catch (_: Throwable) {
            null
        } finally {
            if (scaled != null && scaled !== cropped) scaled.recycle()
            if (cropped != null && cropped !== source) cropped.recycle()
        }
    }

private fun decodeSampledPreviewBitmap(context: Context, uri: Uri): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, bounds)
    }
    val maxSide = max(bounds.outWidth, bounds.outHeight)
    if (maxSide <= 0) return null
    var sample = 1
    while (maxSide / (sample * 2) >= PREVIEW_MAX_EDGE_PX) {
        sample *= 2
    }
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    return context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, opts)
    }
}
