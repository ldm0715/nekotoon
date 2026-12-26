package com.nekotoon.app.ui.reader

import com.nekotoon.app.data.api.dto.MtrPageData
import com.nekotoon.app.data.api.dto.MtrResultData
import com.nekotoon.app.data.prefs.McolorConfig
import com.nekotoon.app.data.prefs.MtrConfig
import com.nekotoon.app.data.repo.AccountState
import com.nekotoon.app.data.repo.AccountUser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderAiLoginTest {
    private val user = AccountUser(uid = 42, username = "reader", account = "", avatar = "")

    @Test
    fun refreshesOnLoginAndAccountSwitchButNotProfileChanges() = runBlocking {
        val state = MutableStateFlow(ReaderAiState())
        val accounts = flowOf(
            AccountState.Unknown,
            AccountState.LoggedOut,
            AccountState.LoggedIn(user),
            AccountState.LoggedIn(user.copy(username = "updated")),
            AccountState.LoggedOut,
            AccountState.LoggedIn(user),
            AccountState.LoggedIn(user.copy(uid = 43)),
            AccountState.LoggedOut,
        )
        var refreshes = 0
        observeReaderAiAccount(accounts, state) {
            assertTrue(state.value.loggedIn)
            refreshes++
        }
        assertEquals(3, refreshes)
        assertFalse(state.value.loggedIn)
    }

    @Test
    fun clearsGuestErrorsAndPreservesReadingPreferences() {
        val guest = ReaderAiState(
            hasMtr = true,
            hasMcolor = true,
            mtr = MtrUiState(state = "unavailable", msg = "请先登录", config = MtrConfig(on = false)),
            mcolor = McolorUiState(
                state = "unavailable",
                msg = "请先登录",
                style = "lighting",
                config = McolorConfig(on = true),
            ),
        )
        val refreshed = guest.refreshingAfterLogin(supportMtr = true, supportMcolor = true)
        assertEquals("loading", refreshed.mtr.state)
        assertEquals("loading", refreshed.mcolor.state)
        assertEquals("", refreshed.mtr.msg)
        assertEquals("", refreshed.mcolor.msg)
        assertFalse(refreshed.mtr.config.on)
        assertTrue(refreshed.mcolor.config.on)
        assertEquals("lighting", refreshed.mcolor.style)
    }

    @Test
    fun keepsCachedTranslationsReadableDuringRefresh() {
        val page = MtrPageData(path = "1.jpg")
        val cached = ReaderAiState(
            hasMtr = true,
            mtr = MtrUiState(
                state = "done",
                result = MtrResultData(pages = listOf(page)),
                byPath = mapOf(page.path to page),
            ),
        )
        val refreshed = cached.refreshingAfterLogin(supportMtr = true, supportMcolor = false)
        assertTrue(refreshed.mtrActive)
        assertEquals("done", refreshed.mtr.state)
        assertSame(cached.mtr.result, refreshed.mtr.result)
        assertSame(cached.mtr.byPath, refreshed.mtr.byPath)
        assertSame(cached.mcolor, refreshed.mcolor)
    }
}
