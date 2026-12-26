package com.nekotoon.app.ui.reader

import com.nekotoon.app.data.api.ApiException
import com.nekotoon.app.data.api.dto.RepairCheck
import com.nekotoon.app.data.api.dto.RepairTask
import com.nekotoon.app.data.api.dto.RepairVersion
import com.nekotoon.app.data.prefs.McolorConfig
import com.nekotoon.app.data.repo.McolorImage
import com.nekotoon.app.data.repo.ReaderPage
import com.nekotoon.app.data.repo.RepairApi
import com.nekotoon.app.data.repo.RepairOptions
import com.nekotoon.app.data.repo.RepairTarget
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RepairControllerTest {
    private val target = RepairTarget(8, "lighting", 3)
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private var account: Long? = 9L
    private val version = RepairVersion(2, "https://example.org/new.webp")
    private val ready = RepairTask(
        id = 12, page_num = 3, aid = 8, style = "lighting", status = 2, versions = listOf(version),
        can_regen = true, cost_pages = 3, quota = 5,
    )
    private var task = ready
    private var check = RepairCheck(can_repair = true, cost_pages = 3)
    private val calls = mutableListOf<String>()
    private var deferred: CompletableDeferred<Long>? = null
    private var reject = false
    private var applied: RepairTarget? = null
    private val api = object : RepairApi {
        override suspend fun check(target: RepairTarget): RepairCheck {
            calls += "check:${target.page}:${target.style}"
            return check
        }

        override suspend fun create(target: RepairTarget?, id: Long?, options: RepairOptions): Long {
            calls += "create:${target?.page}:$id:${options.hair}"
            if (reject) throw ApiException(1, "额度不足")
            return deferred?.await() ?: 12
        }

        override suspend fun detail(id: Long): RepairTask {
            calls += "detail:$id"
            return task
        }

        override suspend fun apply(id: Long, version: Int) {
            calls += "apply:$id:$version"
            if (reject) throw ApiException(1, "禁止替换")
        }

        override suspend fun history(page: Int): List<RepairTask> {
            calls += "list:$page"
            return listOf(task)
        }
    }
    private val controller = RepairController(scope, api, { account }, { page, _, _, _ -> applied = page }, {})
    private val state get() = requireNotNull(controller.state.value)

    @After
    fun stop() = scope.cancel()

    @Test
    fun usesActualSpreadSideAndOneBasedPage() {
        for (rtl in listOf(false, true)) {
            val index = spreadPageAt(if (rtl) 0.1f else 0.9f, 1, 2, rtl, false)
            val page = ReaderPage(requireNotNull(index), "", null, 1, 1)
            controller.open(target.copy(page = page.displayNumber), "光影")
            assertEquals("check:3:lighting", calls.last())
            assertTrue(state.canCreate)
        }
        assertEquals(2, calls.size)
    }

    @Test
    fun deniedOrMissingCostNeverStartsPaidJob() {
        for (info in listOf(check.copy(can_repair = false), check.copy(cost_pages = -1))) {
            check = info
            controller.open(target, "光影")
            controller.generate(state, RepairOptions())
            assertFalse(state.canCreate)
        }
        assertTrue(calls.all { it.startsWith("check:") })
    }

    @Test
    fun onlyConfirmedSubmissionCreatesOnceAndApplyNeedsARealCandidate() {
        controller.open(target, "光影")
        val confirmed = state
        deferred = CompletableDeferred()
        controller.generate(confirmed, RepairOptions(hair = "blue"))
        controller.generate(confirmed, RepairOptions(hair = "blue"))
        assertTrue(state.writing)
        deferred?.complete(12L)
        assertEquals(listOf("check:3:lighting", "create:3:null:blue", "detail:12"), calls)
        controller.apply(state, 77)
        assertNull(applied)
        controller.apply(state, 2)
        assertEquals(target, applied)
        assertEquals(2, state.task?.appliedVersion)
        controller.apply(state, 2)
        assertEquals(1, calls.count { it.startsWith("apply") })
    }

    @Test
    fun existingRepairOpensWithoutChargeAndRegeneratesById() {
        check = check.copy(repair_id = 12)
        controller.open(target, "光影")
        assertEquals(listOf("check:3:lighting", "detail:12"), calls)
        controller.generate(state, RepairOptions())
        assertTrue("create:null:12:" in calls)
        assertFalse(task.copy(can_regen = false).canRegenerate)
        assertFalse(task.copy(quota = 1).canRegenerate)
    }

    @Test
    fun expiredFailedAndGeneratingVersionsCannotBeApplied() {
        for (status in listOf(0, 1, 4, 5)) {
            assertFalse(ready.copy(status = status).canApply(2))
        }
        assertFalse(ready.copy(expired = true).canApply(2))
        assertFalse(ready.copy(applied_ver = 2).canApply(2))
        assertFalse(ready.copy(expired = true).canRegenerate)
    }

    @Test
    fun pausesPollingAndRechecksOnResume() {
        check = check.copy(repair_id = 12)
        task = ready.copy(status = 1)
        controller.open(target, "光影")
        assertTrue(state.task!!.generating)
        controller.setActive(false)
        task = ready
        controller.setActive(true)
        assertEquals(ready, state.task)
        assertEquals(2, calls.count { it.startsWith("detail") })
        controller.close()
        assertNull(controller.state.value)
    }

    @Test
    fun accountChangeClearsPendingWriteAndNoGuestRequestIsSent() {
        account = null
        controller.open(target, "光影")
        assertTrue(calls.isEmpty())
        account = 3L
        controller.open(target, "光影")
        deferred = CompletableDeferred()
        controller.generate(state, RepairOptions())
        account = 4L
        controller.accountChanged()
        deferred?.complete(12L)
        assertNull(controller.state.value)
        assertFalse(calls.contains("detail:12"))
    }

    @Test
    fun mismatchOrRejectionCannotReplaceCurrentPage() {
        check = check.copy(repair_id = 12)
        task = ready.copy(page_num = 4)
        controller.open(target, "光影")
        assertNotNull(state.error)
        assertNull(state.task)
        task = ready
        controller.retry()
        reject = true
        controller.apply(state, 2)
        assertNull(applied)
        assertEquals("禁止替换", state.error)
        assertFalse(state.writing)
    }

    @Test
    fun historyCannotChangeTheWrongAlbum() {
        controller.open(target, "光影")
        task = ready.copy(aid = 42)
        controller.history()
        assertEquals(1, state.history.size)
        controller.detail(12)
        assertTrue(state.fromHistory)
        controller.apply(state, 2)
        assertNull(applied)
    }

    @Test
    fun appliedPreviewAffectsOnlyOneStyleAndOnePage() {
        val page = ReaderPage(2, "https://example.org/data/3.webp", null, 10, 10)
        val revision = RepairedPage(version.url, 12, version.ver)
        val color = McolorUiState(
            style = "lighting",
            config = McolorConfig(true),
            coloredPages = 1,
            repairedPages = mapOf("lighting" to mapOf(2 to revision)),
        )
        val state = ReaderAiState(hasMcolor = true, mcolor = color)
        assertEquals(version.url, (state.colorDataFor(page) as McolorImage).url)
        assertNull(state.colorDataFor(page.copy(index = 1)))
        assertNull(state.copy(mcolor = color.copy(style = "default")).colorDataFor(page))
    }
}
