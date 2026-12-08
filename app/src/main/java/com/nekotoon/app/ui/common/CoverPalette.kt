package com.nekotoon.app.ui.common

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import coil3.Image
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * 封面主色提取与氛围色混合（供沉浸式视图顶部渐变使用）。
 *
 * 采样算法参照 AVBox `MusicPalette`：缩放到 24×24、滤掉极暗与极亮像素、
 * 按饱和度平方 × 明度加权求平均，不引入额外依赖。
 */
object CoverPalette {

    private const val SAMPLE_SIZE = 24
    private const val CACHE_CAPACITY = 64

    private val cache = object : LinkedHashMap<String, Int>(CACHE_CAPACITY, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Int>?): Boolean =
            size > CACHE_CAPACITY
    }

    fun cached(key: String?): Int? {
        if (key.isNullOrBlank()) return null
        return synchronized(cache) { cache[key] }
    }

    /** 在后台线程提取封面主色并写入内存缓存；失败或纯黑白图返回 null。 */
    suspend fun extract(key: String?, image: Image): Int? {
        if (key.isNullOrBlank()) return null
        cached(key)?.let { return it }
        val argb = withContext(Dispatchers.Default) {
            runCatching { extractFromImage(image) }.getOrNull()
        } ?: return null
        synchronized(cache) { cache[key] = argb }
        return argb
    }

    private fun extractFromImage(image: Image): Int? {
        val raw = image.toBitmap()
        if (raw.width <= 0 || raw.height <= 0) return null
        // 硬件位图不允许直接 getPixels，先拷贝一份软件位图再缩放采样
        val readable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            raw.config == Bitmap.Config.HARDWARE
        ) {
            raw.copy(Bitmap.Config.ARGB_8888, false) ?: return null
        } else {
            raw
        }
        val scaled = Bitmap.createScaledBitmap(readable, SAMPLE_SIZE, SAMPLE_SIZE, false)
        val pixels = IntArray(SAMPLE_SIZE * SAMPLE_SIZE)
        scaled.getPixels(pixels, 0, SAMPLE_SIZE, 0, 0, SAMPLE_SIZE, SAMPLE_SIZE)
        if (scaled !== readable) scaled.recycle()
        if (readable !== raw) readable.recycle()
        return extractDominantArgb(pixels)
    }
}

private const val DARK_CUT = 40
private const val LIGHT_CUT = 233

/** 从像素数组按饱和度与明度加权提取主色 ARGB；无有效彩色像素时返回 null。 */
internal fun extractDominantArgb(pixels: IntArray): Int? {
    if (pixels.isEmpty()) return null
    var sumR = 0.0
    var sumG = 0.0
    var sumB = 0.0
    var weight = 0.0
    for (pixel in pixels) {
        val r = (pixel shr 16) and 0xFF
        val g = (pixel shr 8) and 0xFF
        val b = pixel and 0xFF
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        if (max < DARK_CUT || min > LIGHT_CUT) continue
        val saturation = (max - min).toDouble() / max.toDouble()
        val w = saturation * saturation * (max / 255.0) + 0.05
        sumR += r * w
        sumG += g * w
        sumB += b * w
        weight += w
    }
    if (weight <= 0.0) return null
    val r = (sumR / weight).roundToInt().coerceIn(0, 255)
    val g = (sumG / weight).roundToInt().coerceIn(0, 255)
    val b = (sumB / weight).roundToInt().coerceIn(0, 255)
    return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
}

/**
 * 将封面主色与当前页面底色柔和混合，生成不破坏文字可读性的氛围过渡色。
 * 浅色下偏向高明度柔和粉彩，深色下偏向低明度影院底色。
 */
internal fun blendAmbientArgb(dominantArgb: Int, backgroundArgb: Int, darkTheme: Boolean): Int {
    val dr = (dominantArgb shr 16) and 0xFF
    val dg = (dominantArgb shr 8) and 0xFF
    val db = dominantArgb and 0xFF

    val br = (backgroundArgb shr 16) and 0xFF
    val bg = (backgroundArgb shr 8) and 0xFF
    val bb = backgroundArgb and 0xFF

    // 先将极端色相往浅/深目标区间轻度收敛，再按温和比例叠入页面底色
    val targetR: Float
    val targetG: Float
    val targetB: Float
    val ratio: Float
    if (darkTheme) {
        targetR = dr * 0.55f
        targetG = dg * 0.55f
        targetB = db * 0.55f
        ratio = 0.34f
    } else {
        targetR = dr * 0.68f + 255f * 0.32f
        targetG = dg * 0.68f + 255f * 0.32f
        targetB = db * 0.68f + 255f * 0.32f
        ratio = 0.28f
    }

    val r = (br + (targetR - br) * ratio).roundToInt().coerceIn(0, 255)
    val g = (bg + (targetG - bg) * ratio).roundToInt().coerceIn(0, 255)
    val b = (bb + (targetB - bb) * ratio).roundToInt().coerceIn(0, 255)
    return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
}

/** 便捷包装：将主色与页面底色混合为 Compose [Color]；主色缺失时直接退回页面底色。 */
fun ambientColorOf(dominantArgb: Int?, background: Color, darkTheme: Boolean): Color {
    if (dominantArgb == null) return background
    return Color(blendAmbientArgb(dominantArgb, background.toArgb(), darkTheme))
}
