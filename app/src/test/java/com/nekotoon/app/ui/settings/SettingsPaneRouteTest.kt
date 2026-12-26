package com.nekotoon.app.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsPaneRouteTest {
    private val overview = SettingsPaneRoute(emptyList())

    @Test
    fun overviewHasNoSelectionAndDelegatesBackToMainNavigation() {
        assertEquals("overview", overview.id)
        assertEquals(0, overview.depth)
        assertNull(overview.root)
        assertNull(overview.parent())
    }

    @Test
    fun topLevelSelectionReturnsToOverview() {
        for (section in listOf(SettingsSection.ACCOUNT, SettingsSection.THEME, SettingsSection.READER)) {
            val route = SettingsPaneRoute(listOf(section.id))
            assertEquals(section, route.root)
            assertEquals(overview, route.parent())
        }
    }

    @Test
    fun nestedSettingsReturnToTheirParentBeforeClearingSelection() {
        val about = SettingsPaneRoute(listOf(SettingsSection.ABOUT.id))
        for (child in listOf(SettingsSection.ERROR_LOG, SettingsSection.LICENSE)) {
            val route = SettingsPaneRoute(about.path + child.id)
            assertEquals(SettingsSection.ABOUT, route.root)
            assertEquals(about, route.parent())
            assertEquals(overview, route.parent()?.parent())
        }
    }

    @Test
    fun inboxReturnsToThePageThatOpenedIt() {
        val nested = SettingsPaneRoute(listOf(SettingsSection.ACCOUNT.id, SettingsSection.EDIT_PROFILE.id))
        for (previous in listOf(overview, nested)) {
            val inbox = previous.copy(inboxOpen = true)
            assertNull(inbox.root)
            assertEquals(previous.depth + 1, inbox.depth)
            assertEquals(previous, inbox.parent())
        }
    }
}
