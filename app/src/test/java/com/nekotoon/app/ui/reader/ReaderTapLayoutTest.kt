package com.nekotoon.app.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class ReaderTapLayoutTest {
    @Test
    fun tabletScrollingPagesToggleTheMenuAcrossTheWholeImage() {
        for (visible in listOf(false, true)) {
            val layout = readerTapLayout(tablet = true, vertical = true, menuVisible = visible)
            for (x in listOf(0f, 0.5f, 1f)) {
                assertEquals(ReaderTapAction.MENU, layout.actionAt(x, 0.1f))
            }
        }
    }

    @Test
    fun tabletPagedReaderKeepsPageTurnsAboveTheBottomStrip() {
        val layout = readerTapLayout(tablet = true, vertical = false, menuVisible = false)
        assertEquals(ReaderTapAction.LEFT, layout.actionAt(0.1f, 0.799f))
        assertEquals(ReaderTapAction.RIGHT, layout.actionAt(0.9f, 0.799f))
        assertEquals(ReaderTapAction.MENU, layout.actionAt(0.5f, 0.1f))
        for (x in listOf(0.02f, 0.5f, 0.98f)) {
            assertEquals(ReaderTapAction.MENU, layout.actionAt(x, 0.8f))
            assertEquals(ReaderTapAction.MENU, layout.actionAt(x, 0.99f))
        }
    }

    @Test
    fun visibleTabletMenuDismissesWithoutTurningThePage() {
        val layout = readerTapLayout(tablet = true, vertical = false, menuVisible = true)
        assertEquals(ReaderTapAction.MENU, layout.actionAt(0.1f, 0.5f))
        assertEquals(ReaderTapAction.MENU, layout.actionAt(0.9f, 0.5f))
    }

    @Test
    fun phonesKeepTheOriginalThreeTapZones() {
        for (visible in listOf(false, true)) {
            for (vertical in listOf(false, true)) {
                val layout = readerTapLayout(tablet = false, vertical = vertical, menuVisible = visible)
                assertEquals(ReaderTapAction.LEFT, layout.actionAt(0.1f, 0.95f))
                assertEquals(ReaderTapAction.MENU, layout.actionAt(1f / 3f, 0.95f))
                assertEquals(ReaderTapAction.MENU, layout.actionAt(2f / 3f, 0.95f))
                assertEquals(ReaderTapAction.RIGHT, layout.actionAt(0.9f, 0.95f))
            }
        }
    }
}
