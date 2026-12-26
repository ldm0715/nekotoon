package com.nekotoon.app.ui.reader

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Test

class PageMenuPositionTest {
    private val bounds = IntRect(16, 32, 384, 744)
    private val menu = IntSize(168, 144)

    @Test
    fun centersAboveThePressWithFingerClearance() {
        assertEquals(IntOffset(116, 236), pageMenuPosition(IntOffset(200, 400), menu, bounds, 20))
    }

    @Test
    fun movesBelowNearTheTopAndStaysInsideHorizontalInsets() {
        assertEquals(IntOffset(16, 57), pageMenuPosition(IntOffset(4, 37), menu, bounds, 20))
        assertEquals(IntOffset(216, 57), pageMenuPosition(IntOffset(399, 37), menu, bounds, 20))
    }

    @Test
    fun bottomAndShortWindowKeepAllActionsReachable() {
        assertEquals(IntOffset(216, 580), pageMenuPosition(IntOffset(384, 744), menu, bounds, 20))
        val small = IntRect(12, 12, 156, 130)
        assertEquals(IntOffset(12, 12), pageMenuPosition(IntOffset(24, 40), IntSize(144, 118), small, 20))
    }
}
