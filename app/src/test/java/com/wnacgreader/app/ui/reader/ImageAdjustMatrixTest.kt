package com.wnacgreader.app.ui.reader

import com.wnacgreader.app.data.prefs.ImageAdjust
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 画面调节矩阵的**纯函数**测试。
 *
 * `ColorMatrix` 只是 `FloatArray` 的 value class，矩阵运算是纯算术，能在 JVM 上跑；
 * `toColorFilter()` 会碰 `android.graphics`，所以这里**只测矩阵**，不测滤镜。
 *
 * 最要紧的一条是「默认值 = 单位矩阵」：没打开过画面调节面板的用户，
 * 画面一个像素都不该变。矩阵写错通常只表现为「颜色稍微偏了一点」，
 * 肉眼很难发现，只有断言能钉住。
 */
class ImageAdjustMatrixTest {

    /** 把矩阵作用到一个 RGB 颜色上，返回 (r, g, b)。偏移列按 0..255 口径。 */
    private fun applyMatrix(adjust: ImageAdjust, r: Float, g: Float, b: Float): Triple<Float, Float, Float> {
        val m = adjust.toColorMatrix()
        return Triple(
            m[0, 0] * r + m[0, 1] * g + m[0, 2] * b + m[0, 4],
            m[1, 0] * r + m[1, 1] * g + m[1, 2] * b + m[1, 4],
            m[2, 0] * r + m[2, 1] * g + m[2, 2] * b + m[2, 4],
        )
    }

    @Test
    fun `默认值是严格单位矩阵`() {
        val m = ImageAdjust().toColorMatrix()

        val expected = listOf(
            1f, 0f, 0f, 0f, 0f,
            0f, 1f, 0f, 0f, 0f,
            0f, 0f, 1f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        )
        assertEquals(expected, m.values.toList())
    }

    @Test
    fun `默认值不改变任何颜色`() {
        val (r, g, b) = applyMatrix(ImageAdjust(), 17f, 130f, 240f)
        assertEquals(17f, r, EPS)
        assertEquals(130f, g, EPS)
        assertEquals(240f, b, EPS)
    }

    @Test
    fun `灰度为 1 时三个通道相等`() {
        // 亮度权重是 0.213 / 0.715 / 0.072，红绿感知亮度差很大 —— 用纯色才测得出来
        val adjust = ImageAdjust(grayscale = 1f)
        for ((r, g, b) in listOf(Triple(255f, 0f, 0f), Triple(0f, 255f, 0f), Triple(0f, 0f, 255f))) {
            val (outR, outG, outB) = applyMatrix(adjust, r, g, b)
            assertEquals("R 与 G 不等，灰度没生效", outR, outG, EPS)
            assertEquals("G 与 B 不等，灰度没生效", outG, outB, EPS)
        }
    }

    @Test
    fun `灰度是饱和度的缩放，两者相乘`() {
        // 灰度 50% ⟹ 等效饱和度 0.5，去色程度应当落在「不灰」与「全灰」之间
        val none = applyMatrix(ImageAdjust(), 255f, 0f, 0f).second
        val half = applyMatrix(ImageAdjust(grayscale = 0.5f), 255f, 0f, 0f).second
        val full = applyMatrix(ImageAdjust(grayscale = 1f), 255f, 0f, 0f).second

        val low = minOf(none, full)
        val high = maxOf(none, full)
        assertTrue("灰度 50% 应落在不灰与全灰之间（got $half, range $low..$high）", half in low..high)
        assertTrue("灰度 50% 不该等于两端", half > low && half < high)
    }

    @Test
    fun `饱和度 0 与灰度 1 等价`() {
        val a = applyMatrix(ImageAdjust(saturation = 0f), 200f, 40f, 90f)
        val b = applyMatrix(ImageAdjust(grayscale = 1f), 200f, 40f, 90f)
        assertEquals(a.first, b.first, EPS)
        assertEquals(a.second, b.second, EPS)
        assertEquals(a.third, b.third, EPS)
    }

    @Test
    fun `对比度绕中灰 128 缩放，128 是不动点`() {
        val m = ImageAdjust(contrast = 2f).toColorMatrix()
        // r=g=b=128 时输出应仍是 128：2 × 128 + 128 × (1 - 2) = 128
        val out = m[0, 0] * 128f + m[0, 1] * 128f + m[0, 2] * 128f + m[0, 4]
        assertEquals(128f, out, EPS)
    }

    @Test
    fun `对比度拉高会把亮部推得更亮、暗部压得更暗`() {
        val m = ImageAdjust(contrast = 2f).toColorMatrix()
        val bright = m[0, 0] * 200f + m[0, 4]
        val dark = m[0, 0] * 50f + m[0, 4]
        assertTrue(bright > 200f)
        assertTrue(dark < 50f)
    }

    @Test
    fun `亮度是加性偏移，0_1 相当于 25_5`() {
        val m = ImageAdjust(brightness = 0.1f).toColorMatrix()
        assertEquals(25.5f, m[0, 4], EPS)
        assertEquals(25.5f, m[1, 4], EPS)
        assertEquals(25.5f, m[2, 4], EPS)
    }

    @Test
    fun `alpha 行永远是原样`() {
        val m = ImageAdjust(grayscale = 1f, brightness = 0.4f, contrast = 2f).toColorMatrix()
        assertEquals(1f, m[3, 3], EPS)
        for (column in 0..2) assertEquals(0f, m[3, column], EPS)
        assertEquals(0f, m[3, 4], EPS)
    }

    @Test
    fun `isDefault 只在四项全默认时为真`() {
        assertTrue(ImageAdjust().isDefault)
        assertFalse(ImageAdjust(grayscale = 0.1f).isDefault)
        assertFalse(ImageAdjust(saturation = 0.9f).isDefault)
        assertFalse(ImageAdjust(brightness = 0.1f).isDefault)
        assertFalse(ImageAdjust(contrast = 1.1f).isDefault)
    }

    private companion object {
        const val EPS = 1e-3f
    }
}
