package com.nekotoon.app.ui.nav

import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlbumPanesTest {
    @Test
    fun bothPanesMustFitAfterInsetsAndFontScaling() {
        assertFalse(fitsAlbumPanes(719.dp, 1f))
        assertTrue(fitsAlbumPanes(720.dp, 1f))
        assertTrue(fitsAlbumPanes(760.dp, 1f))
        assertFalse(fitsAlbumPanes(760.dp, 1.3f))
        assertTrue(fitsAlbumPanes(1080.dp, 1.5f))
        assertFalse(fitsAlbumPanes(700.dp, 0.85f))
    }

    @Test
    fun switchingTitlesReplacesSelectionAndBackClosesIt() {
        val state = AlbumPaneState(SavedStateHandle())
        state.select(10L)
        state.select(20L)
        assertEquals(20L, state.aid)
        state.back(canSplit = true)
        assertNull(state.aid)
    }

    @Test
    fun expandedDetailReturnsToPairThenToList() {
        val saved = SavedStateHandle()
        val state = AlbumPaneState(saved)
        state.select(42L)
        state.expand(true)
        val restored = AlbumPaneState(saved)
        assertTrue(restored.expanded)
        restored.back(canSplit = true)
        assertEquals(42L, restored.aid)
        assertFalse(restored.expanded)
        restored.back(canSplit = true)
        assertNull(AlbumPaneState(saved).aid)
    }

    @Test
    fun narrowWindowNeverNeedsTwoBackPresses() {
        val state = AlbumPaneState(SavedStateHandle())
        state.select(10L)
        state.expand(true)
        state.back(canSplit = false)
        assertNull(state.aid)
        assertFalse(state.expanded)
    }
}
