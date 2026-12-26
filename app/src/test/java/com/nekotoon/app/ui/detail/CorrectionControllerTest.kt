package com.nekotoon.app.ui.detail

import com.nekotoon.app.data.api.ApiException
import com.nekotoon.app.data.api.dto.AlbumDetail
import com.nekotoon.app.data.api.dto.CorrectionResult
import com.nekotoon.app.data.api.dto.TagStatusData
import com.nekotoon.app.data.repo.Correction
import com.nekotoon.app.data.repo.CorrectionApi
import com.nekotoon.app.data.repo.ReportReason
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

class CorrectionControllerTest {
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val detail = AlbumDetail(9, "原题", "", tags = listOf("Old"), can_tag_edit = true)
    private var quota = TagStatusData(can_submit = true)
    private var refreshes = 0
    private var updated: List<String>? = null
    private val requests = mutableListOf<Correction>()
    private var response = CompletableDeferred(CorrectionResult())
    private var statusFails = false
    private val api = object : CorrectionApi {
        override suspend fun suggest(keyword: String) = listOf("One", "Two")
        override suspend fun status(uid: Long, aid: Long): TagStatusData {
            refreshes++
            if (statusFails) throw ApiException(1, "稍后重试")
            return quota
        }
        override suspend fun submit(uid: Long, aid: Long, correction: Correction): CorrectionResult {
            requests += correction
            return response.await()
        }
    }
    private val controller = CorrectionController(scope, api) { updated = it }
    private val state get() = requireNotNull(controller.state.value)

    @After
    fun stop() = scope.cancel()

    @Test
    fun normalizesTagsAndCompletesOnlyLastToken() {
        controller.open(1, detail, CorrectionMode.ADD)
        assertEquals(listOf("One", "Two"), state.suggestions)
        controller.edit(state.draft.copy(input = "##One， ＃two　#OLD, one ,#  #Th"))
        controller.addTags("Three")
        assertEquals(listOf("One", "two", "Three"), state.draft.selected)
        assertEquals("", state.draft.input)
        controller.edit(state.draft.copy(input = "four five six seven eight nine ten eleven"))
        assertEquals(11, (state.request() as Correction.Add).tags.size)
        quota = quota.copy(max_per_submit = 5)
        controller.refreshStatus()
        controller.submit()
        assertTrue(requests.isEmpty())
        assertNotNull(state.restriction)
        assertTrue(state.draft.input.endsWith("eleven"))
    }

    @Test
    fun submitsOnceAndOnlyAppliesConfirmedFullList() {
        controller.open(1, detail, CorrectionMode.ADD)
        controller.addTags("One")
        response = CompletableDeferred()
        controller.submit()
        controller.submit()
        assertEquals(1, requests.size)
        assertTrue(state.submitting)
        response.complete(CorrectionResult(msg = "待审核", tags = listOf("ignored")))
        assertNull(updated)
        assertEquals("待审核", state.success)
        assertEquals(2, refreshes)
        val tags = listOf("Old", "Two")
        response = CompletableDeferred(CorrectionResult(immediate = true, tags = tags))
        controller.addTags("Two")
        controller.submit()
        assertEquals(tags, updated)
        assertEquals(tags, state.detail.tags)
        assertNull(state.request())
        assertEquals(3, refreshes)
    }

    @Test
    fun blockedOrExhaustedStatusPreventsSubmission() {
        controller.open(1, detail.copy(can_tag_edit = false), CorrectionMode.ADD)
        assertNull(controller.state.value)
        quota = TagStatusData(can_submit = false, block_reason = "维护中")
        controller.open(1, detail, CorrectionMode.ADD)
        controller.edit(state.draft.copy(input = "new"))
        assertEquals("维护中", state.restriction)
        assertNull(state.request())
        quota = TagStatusData(can_submit = true, tag_left = 0)
        controller.refreshStatus()
        assertNull(state.request())
        quota = quota.copy(is_priv = true)
        controller.refreshStatus()
        assertNotNull(state.request())
        statusFails = true
        controller.refreshStatus()
        assertEquals("稍后重试", state.statusError)
        assertNull(state.request())
    }

    @Test
    fun validatesTitlesAndPreservesReportDraftAfterFailure() {
        controller.open(1, detail, CorrectionMode.REPORT)
        assertNull(state.request())
        controller.edit(state.draft.copy(reportTag = "Old", reportReason = ReportReason.AD, note = "说明"))
        controller.edit(state.draft.copy(mode = CorrectionMode.RENAME))
        assertEquals("原题", state.draft.title)
        for (title in listOf(" ", " 原题 ", "a".repeat(201))) {
            controller.edit(state.draft.copy(title = title))
            assertNull(state.request())
        }
        controller.edit(state.draft.copy(title = " 新题 ", reason = " 补充 "))
        assertEquals(Correction.Rename("新题", "补充"), state.request())
        quota = quota.copy(title_pending = 2, title_pending_limit = 2)
        controller.refreshStatus()
        assertNull(state.request())
        controller.edit(state.draft.copy(mode = CorrectionMode.REPORT))
        response = CompletableDeferred()
        controller.submit()
        quota = quota.copy(report_left = 0)
        response.completeExceptionally(ApiException(1, "举报失败"))
        assertEquals(Correction.Report("Old", ReportReason.AD, "说明"), requests.single())
        assertEquals("举报失败", state.error)
        assertFalse(state.submitting)
        assertEquals("说明", state.draft.note)
        assertEquals(3, refreshes)
        assertNull(state.request())
    }

    @Test
    fun enforcesTextLimitsAndKeepsOriginalTitleWhilePending() {
        controller.open(1, detail, CorrectionMode.REPORT)
        controller.edit(state.draft.copy(reportTag = "Old", note = "a".repeat(151)))
        assertEquals(150, (state.request() as Correction.Report).note.length)
        controller.edit(state.draft.copy(mode = CorrectionMode.RENAME, title = "b".repeat(200), reason = "c".repeat(181)))
        assertEquals(180, (state.request() as Correction.Rename).reason.length)
        quota = quota.copy(title_pending = 1, title_pending_limit = 2)
        controller.submit()
        assertEquals("原题", state.detail.title)
        assertEquals("原题", state.draft.title)
        assertEquals(1, state.status?.title_pending)
        assertNotNull(state.success)
        assertNull(updated)
    }

    @Test
    fun accountChangeDiscardsInFlightResponse() {
        controller.open(1, detail, CorrectionMode.ADD)
        controller.addTags("One")
        response = CompletableDeferred()
        controller.submit()
        controller.reset()
        controller.open(2, detail, CorrectionMode.REPORT)
        response.complete(CorrectionResult(immediate = true, tags = listOf("One")))
        assertNull(updated)
        assertEquals(2L, state.uid)
        assertNull(state.success)
    }
}
