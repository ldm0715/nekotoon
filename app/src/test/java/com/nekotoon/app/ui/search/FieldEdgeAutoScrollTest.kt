package com.nekotoon.app.ui.search

import org.junit.Assert.assertEquals
import org.junit.Test

class FieldEdgeAutoScrollTest {

    // 可视区 300px，内容可再滚 500px
    private val viewport = 300
    private val max = 500

    @Test
    fun rightEdgeScrollsForward() {
        assertEquals(1, edgeDirection(cursorX = 290f, scrollX = 0, viewport = viewport, maxScroll = max))
    }

    @Test
    fun leftEdgeScrollsBack() {
        assertEquals(-1, edgeDirection(cursorX = 205f, scrollX = 200, viewport = viewport, maxScroll = max))
    }

    @Test
    fun middleDoesNothing() {
        assertEquals(0, edgeDirection(cursorX = 150f, scrollX = 0, viewport = viewport, maxScroll = max))
    }

    @Test
    fun typingAtEndDoesNotScroll() {
        // 已经滚到头，光标贴着右缘也不动
        assertEquals(0, edgeDirection(cursorX = 795f, scrollX = max, viewport = viewport, maxScroll = max))
    }

    @Test
    fun atStartLeftEdgeDoesNothing() {
        assertEquals(0, edgeDirection(cursorX = 0f, scrollX = 0, viewport = viewport, maxScroll = max))
    }

    @Test
    fun shortTextNeverScrolls() {
        assertEquals(0, edgeDirection(cursorX = 290f, scrollX = 0, viewport = viewport, maxScroll = 0))
    }
}
