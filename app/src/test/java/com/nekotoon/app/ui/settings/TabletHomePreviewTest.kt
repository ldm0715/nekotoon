package com.nekotoon.app.ui.settings

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class TabletHomePreviewTest {
    @Test
    fun rotationUpdatesFrameNavigationAndGrid() {
        val landscape = tabletPreviewLayout(DpSize(1280.dp, 800.dp))
        assertEquals(1.6f, landscape.aspectRatio, 0.001f)
        assertEquals(0.0625f, landscape.railFraction, 0.001f)
        assertEquals(0.64f, landscape.heroFraction, 0.001f)
        assertEquals(8, landscape.columns)

        val portrait = tabletPreviewLayout(DpSize(800.dp, 1280.dp))
        assertEquals(0.625f, portrait.aspectRatio, 0.001f)
        assertEquals(0.1f, portrait.railFraction, 0.001f)
        assertEquals(0.5f, portrait.heroFraction, 0.001f)
        assertEquals(5, portrait.columns)
    }

    @Test
    fun splitWindowReservesRailAndBothGridMargins() {
        val small = tabletPreviewLayout(DpSize(640.dp, 480.dp))
        assertEquals(3, small.columns)
        assertEquals(0.75f, small.heroFraction, 0.001f)
        assertEquals(4, tabletPreviewLayout(DpSize(660.dp, 480.dp)).columns)
    }
}
