package com.nekotoon.app.ui.theme

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 深浅切换快照的尺寸预算与展开原点。取自 NeriPlayer 的同一组策略测试。 */
class ThemeRevealTest {

    @Test
    fun `手机尺寸的快照保持原分辨率`() {
        val dimensions = resolveThemeRevealSnapshotDimensions(width = 1264, height = 2780)
        assertEquals(1264, dimensions.width)
        assertEquals(2780, dimensions.height)
    }

    @Test
    fun `超大窗口同时受边长与字节两个上限约束`() {
        val dimensions = resolveThemeRevealSnapshotDimensions(width = 8192, height = 4096)
        assertTrue(maxOf(dimensions.width, dimensions.height) <= 4096)
        assertTrue(dimensions.width.toLong() * dimensions.height * 4 <= 18L * 1024 * 1024)
        // 比例不能走样
        assertTrue(kotlin.math.abs(dimensions.width.toDouble() / dimensions.height - 2.0) < 0.001)
    }

    @Test
    fun `极小预算也至少给出一像素`() {
        for (budget in listOf(Long.MIN_VALUE, -1L, 0L, 3L, 4L, 5L)) {
            val dimensions = resolveThemeRevealSnapshotDimensions(
                width = 3840,
                height = 2160,
                maxBitmapBytes = budget,
            )
            assertEquals(1, dimensions.width)
            assertEquals(1, dimensions.height)
        }
    }

    @Test
    fun `字节预算跟随堆大小并封顶在 18 MiB`() {
        assertEquals(8L * 1024 * 1024, resolveThemeRevealSnapshotByteBudget(128L * 1024 * 1024))
        assertEquals(18L * 1024 * 1024, resolveThemeRevealSnapshotByteBudget(512L * 1024 * 1024))
        assertEquals(18L * 1024 * 1024, resolveThemeRevealSnapshotByteBudget(Long.MAX_VALUE))
        assertEquals(4L, resolveThemeRevealSnapshotByteBudget(0))
    }

    @Test
    fun `展开原点取点中那一段的中心`() {
        val topLeft = Offset(16f, 100f)
        val size = IntSize(300, 48)
        // 三段：每段 100px
        assertEquals(Offset(66f, 124f), themeRevealOrigin(topLeft, size, 0, 3))
        assertEquals(Offset(166f, 124f), themeRevealOrigin(topLeft, size, 1, 3))
        assertEquals(Offset(266f, 124f), themeRevealOrigin(topLeft, size, 2, 3))
    }

    @Test
    fun `量不到尺寸时原点退回零`() {
        assertEquals(Offset.Zero, themeRevealOrigin(Offset(16f, 100f), IntSize.Zero, 0, 3))
    }
}
