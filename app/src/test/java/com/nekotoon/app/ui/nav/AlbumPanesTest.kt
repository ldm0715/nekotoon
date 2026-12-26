package com.nekotoon.app.ui.nav

import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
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

    @Test
    fun slideKeepsDetailWidthStableWhileMovingTheDivider() {
        val width = detailPaneWidth(1200, 0f)
        assertEquals(600, width)
        assertEquals(1200, detailPaneStart(1200, width, 0f))
        assertEquals(900, detailPaneStart(1200, width, 0.5f))
        assertEquals(600, detailPaneStart(1200, width, 1f))
        for (step in 0..100) {
            val position = detailPaneStart(1200, width, step / 100f)
            assertEquals(1200 - 6 * step, position)
        }
    }

    @Test
    fun expandingAndReversingKeepsTheOuterEdgeFlush() {
        for (window in listOf(759, 760, 1281)) {
            for (step in -1..101) {
                val width = detailPaneWidth(window, step / 100f)
                assertTrue(width in (window / 2)..window)
                assertEquals(window, detailPaneStart(window, width, 1f) + width)
            }
            assertEquals(window, detailPaneWidth(window, 1f))
            assertEquals(0, detailPaneStart(window, window, 1.01f))
            assertEquals(window, detailPaneStart(window, window, -0.01f))
        }
    }

    @Test
    fun closingKeepsTheOutgoingTitleOnlyUntilTheSlideFinishes() {
        val saved = SavedStateHandle()
        val state = AlbumPaneState(saved)
        state.select(10L)
        state.back(canSplit = true)
        assertNull(state.aid)
        assertEquals(10L, state.displayedAid)
        assertNull(AlbumPaneState(saved).displayedAid)
        state.finishExit()
        assertNull(state.displayedAid)
    }

    @Test
    fun reopeningDuringExitCannotClearTheNewSelection() {
        for (next in listOf(10L, 20L)) {
            val state = AlbumPaneState(SavedStateHandle())
            state.select(10L)
            state.back(canSplit = true)
            state.select(next)
            state.finishExit()
            assertEquals(next, state.aid)
            assertEquals(next, state.displayedAid)
        }
    }

    @Test
    fun recommendationBackRestoresTheSamePageAndKeepsTheListAnchor() {
        val state = AlbumPaneState(SavedStateHandle())
        state.select(10L)
        val first = state.displayedEntry
        state.openRecommendation(20L)
        val second = state.displayedEntry
        state.openRecommendation(30L)
        assertEquals(10L, state.anchorAid)
        assertEquals(30L, state.aid)
        state.back(canSplit = true)
        assertSame(second, state.displayedEntry)
        assertEquals(20L, state.aid)
        state.back(canSplit = true)
        assertSame(first, state.displayedEntry)
        assertEquals(10L, state.aid)
        state.back(canSplit = true)
        assertNull(state.aid)
        state.finishExit()
        assertTrue(state.retainedKeys.isEmpty())
    }

    @Test
    fun choosingAnotherListItemClearsRecommendationHistory() {
        val state = AlbumPaneState(SavedStateHandle())
        state.select(10L)
        state.openRecommendation(20L)
        state.select(30L)
        assertEquals(30L, state.anchorAid)
        assertEquals(1, state.retainedKeys.size)
        state.back(canSplit = true)
        assertNull(state.aid)
    }

    @Test
    fun returningToTheListAnchorReusesItsDetailAndDropsDescendants() {
        val state = AlbumPaneState(SavedStateHandle())
        state.select(10L)
        val root = state.displayedEntry
        state.openRecommendation(20L)
        state.openRecommendation(10L)
        assertNotSame(root, state.displayedEntry)
        assertEquals(3, state.retainedKeys.toSet().size)
        state.select(10L)
        assertSame(root, state.displayedEntry)
        assertEquals(1, state.retainedKeys.size)
    }

    @Test
    fun navigationAndExpansionAreUndoneInTheirOriginalOrder() {
        val state = AlbumPaneState(SavedStateHandle())
        state.select(10L)
        state.expand(true)
        state.openRecommendation(20L)
        state.back(canSplit = true)
        assertEquals(10L, state.aid)
        assertTrue(state.expanded)
        state.back(canSplit = true)
        assertFalse(state.expanded)
        state.openRecommendation(30L)
        state.expand(true)
        state.back(canSplit = true)
        assertFalse(state.expanded)
        assertEquals(30L, state.aid)
        state.back(canSplit = true)
        assertEquals(10L, state.aid)
    }

    @Test
    fun restorationKeepsRecommendationKeysAndBackWorksInNarrowWindows() {
        val saved = SavedStateHandle()
        val state = AlbumPaneState(saved)
        state.select(10L)
        state.openRecommendation(20L)
        state.expand(true)
        state.openRecommendation(30L)
        val restored = AlbumPaneState(saved)
        assertEquals(state.retainedKeys, restored.retainedKeys)
        assertEquals(10L, restored.anchorAid)
        restored.back(canSplit = false)
        assertEquals(20L, restored.aid)
        restored.back(canSplit = false)
        assertEquals(10L, restored.aid)
        assertFalse(restored.expanded)
        restored.select(null)
        assertNull(AlbumPaneState(saved).aid)
    }

    @Test
    fun duplicateRecommendationAndLateClicksDoNotCreatePages() {
        val state = AlbumPaneState(SavedStateHandle())
        state.select(10L)
        state.openRecommendation(10L)
        state.back(canSplit = true)
        state.openRecommendation(20L)
        assertNull(state.aid)
        assertEquals(10L, state.displayedAid)
    }

    @Test
    fun switchingTabsClearsThePaneImmediately() {
        val state = AlbumPaneState(SavedStateHandle())
        state.select(10L)
        state.openRecommendation(20L)
        state.clearImmediately()
        assertNull(state.aid)
        assertNull(state.displayedAid)
        assertTrue(state.retainedKeys.isEmpty())
        assertFalse(state.expanded)
    }
}
