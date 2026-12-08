package com.nekotoon.app.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverPaletteTest {

    @Test
    fun `空像素或纯黑白像素返回 null`() {
        assertNull(extractDominantArgb(intArrayOf()))
        assertNull(extractDominantArgb(intArrayOf(0xFF000000.toInt(), 0xFFFFFFFF.toInt())))
        assertNull(extractDominantArgb(intArrayOf(0xFF101010.toInt(), 0xFFFAFAFA.toInt())))
    }

    @Test
    fun `高饱和彩色像素在加权主色中占主导`() {
        val pixels = intArrayOf(
            0xFF808080.toInt(),
            0xFF808080.toInt(),
            0xFF2080E0.toInt(),
            0xFF2080E0.toInt(),
            0xFF2080E0.toInt(),
        )
        val argb = extractDominantArgb(pixels)
        assertNotNull(argb)
        val r = (argb!! shr 16) and 0xFF
        val b = argb and 0xFF
        assertTrue("蓝色通道应明显高于红色通道：r=$r b=$b", b > r + 80)
    }

    @Test
    fun `浅色模式下氛围色温和靠拢主色且保持高明度`() {
        val bg = 0xFFF6F5F2.toInt()
        val blue = 0xFF1E88E5.toInt()
        val blended = blendAmbientArgb(blue, bg, darkTheme = false)
        val r = (blended shr 16) and 0xFF
        val g = (blended shr 8) and 0xFF
        val b = blended and 0xFF
        assertTrue("浅色氛围底应保留蓝色倾向：r=$r b=$b", b > r)
        assertTrue("浅色氛围底应维持高明度保障深色文字可读：r=$r g=$g b=$b", minOf(r, g, b) >= 180)
        assertEquals(0xFF, (blended ushr 24) and 0xFF)
    }

    @Test
    fun `深色模式下氛围色保持低明度影院底色`() {
        val bg = 0xFF101012.toInt()
        val orange = 0xFFE67E22.toInt()
        val blended = blendAmbientArgb(orange, bg, darkTheme = true)
        val r = (blended shr 16) and 0xFF
        val g = (blended shr 8) and 0xFF
        val b = blended and 0xFF
        assertTrue("深色氛围底应保留暖色倾向：r=$r b=$b", r > b)
        assertTrue("深色氛围底应维持低明度保障浅色文字可读：r=$r g=$g b=$b", maxOf(r, g, b) <= 96)
        assertEquals(0xFF, (blended ushr 24) and 0xFF)
    }
}
