package com.nekotoon.app.ui.reader

import com.nekotoon.app.data.api.dto.AlbumDetail
import com.nekotoon.app.data.api.dto.ChapterBrief
import com.nekotoon.app.data.api.dto.McolorPageEntry
import com.nekotoon.app.data.api.dto.McolorResultData
import com.nekotoon.app.data.api.dto.McolorStatusData
import com.nekotoon.app.data.api.dto.McolorStyleOption
import com.nekotoon.app.data.prefs.McolorConfig
import com.nekotoon.app.data.repo.McolorOfflineStore
import com.nekotoon.app.data.repo.OfflineColor
import com.nekotoon.app.data.repo.ReaderPage
import com.nekotoon.app.data.repo.mcolorQuery
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class McolorStylesTest {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private val options = listOf(McolorStyleOption("default"), McolorStyleOption("lighting"))
    private val done = McolorStatusData(state = "done", done_pages = 2, result_ver = 3)
    private val both = McolorStatusData(
        styles = options,
        style_states = mapOf("default" to done, "lighting" to done),
    )
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val state = MutableStateFlow(ReaderAiState())
    private val reads = mutableListOf<String>()
    private val saved = mutableListOf<String>()
    private val page = ReaderPage(0, "https://example.org/data/1.webp?verify=x", null, 10, 10)

    @After
    fun close() = scope.cancel()

    private fun image(style: String, ver: Int = 3) = McolorResultData(
        pages = mapOf("/data/1.webp" to McolorPageEntry("https://example.org/$style/$ver")),
        style = style,
        ver = ver,
    )

    private fun controller(
        poll: suspend (String) -> McolorStatusData = { both },
        fetch: suspend (String) -> McolorResultData = { image(it) },
    ) = McolorController(
        aid = 12L,
        scope = scope,
        state = state,
        status = { _, key -> reads.add("status:$key"); poll(key) },
        result = { _, key -> reads.add("result:$key"); fetch(key) },
        persistStyle = { saved.add(it) },
        readOriginalKeys = { listOf("data/1.webp") },
        store = McolorOfflineStore(File("unused"), OkHttpClient()),
        notice = {},
    ).also {
        it.detail(true, "", emptyList())
        it.config(McolorConfig(on = true))
    }

    @Test
    fun parsesStyleStatesAndFlexibleFlags() {
        val raw = """{
            "styles":["default",{"key":"lighting","name":"光影"}],
            "completed_styles":["default","default"," "],"is_paid_user":"1",
            "style_states":{"default":{"state":"done","result_ver":"3"},
                "lighting":{"state":"pool","has_other_style":1,"can_request":"0","mine":2}}
        }"""
        val data = json.decodeFromString<McolorStatusData>(raw)
        assertTrue(data.is_paid_user)
        assertEquals("光影", data.styles?.last()?.name)
        assertEquals(listOf("default"), data.completed_styles)
        assertEquals(3, data.style_states.getValue("default").result_ver)
        assertTrue(data.style_states.getValue("default").can_request)
        val styles = McolorStyles()
        styles.accept(data, "", "lighting")
        val projected = styles.project(McolorUiState())
        assertEquals(2, projected.mine)
        assertTrue(projected.restricted)
        assertFalse(projected.canSubmit)
        assertEquals(setOf("default"), projected.completedStyles)
    }

    @Test
    fun legacyPayloadAndEmptyPhpArrayRemainReadable() {
        val old = json.decodeFromString<McolorStatusData>("""{"state":"done","style_states":[],"style":"lighting","done_pages":1}""")
        val styles = McolorStyles()
        styles.accept(old, "", "default")
        assertEquals("lighting", styles.selected)
        assertTrue(styles.needsResult())
        assertTrue(styles.result("lighting", old, image("lighting")))
        assertFalse(styles.needsResult())
        assertEquals(mapOf("aid" to "12"), mcolorQuery(12L, " "))
        assertEquals(mapOf("aid" to "12", "style" to "lighting"), mcolorQuery(12L, " lighting "))
    }

    @Test
    fun completedKeysAndMetadataSupportAdditionalStyles() {
        val raw = """{"id":5,"title":"","cover":"","mcolor_styles":["lighting","default","lighting"]}"""
        val detail = json.decodeFromString<AlbumDetail>(raw)
        assertEquals(listOf("lighting", "default"), detail.mcolor_styles)
        assertEquals(detail.mcolor_styles, json.decodeFromString<ChapterBrief>(raw).mcolor_styles)
        val styles = McolorStyles()
        styles.accept(McolorStatusData(completed_styles = detail.mcolor_styles), "", "lighting")
        assertEquals("lighting", styles.selected)
        assertTrue(styles.needsResult())
    }

    @Test
    fun preventsExtraStyleRequestsButAllowsViewingWithoutMembership() {
        for (task in listOf("none", "failed", "pool", "running", "queued", "done")) {
            val c = McolorUiState(state = task, hasOtherStyle = true, canRequest = false)
            assertEquals(task in listOf("none", "failed", "pool"), c.restricted)
            assertFalse(c.canSubmit)
            assertEquals(task in listOf("none", "failed", "pool"), c.copy(canRequest = true).canSubmit)
        }
        val denied = done.copy(has_other_style = true, can_request = false)
        val vm = controller(poll = { both.copy(style_states = both.style_states + ("lighting" to denied)) })
        vm.select("lighting")
        assertEquals("https://example.org/lighting/3", state.value.colorUrlFor(page))
        assertFalse(state.value.mcolor.isPaidUser)
    }

    @Test
    fun choosesPreferredActiveStyleThenAvailableResultsThenPendingTasks() {
        val states = mapOf("a" to done.copy(state = "queued"), "b" to done)
        val keys = listOf("a", "b")
        assertEquals("a", chooseColorStyle("a", keys, states, emptySet()))
        assertEquals("b", chooseColorStyle("missing", keys, states, emptySet()))
        assertEquals("a", chooseColorStyle("missing", keys, states, setOf("a")))
        assertEquals("a", chooseColorStyle("b", keys, states - "b", emptySet()))
    }

    @Test
    fun switchesWithoutRedownloadingUntilVersionChanges() {
        var snapshot = both
        val vm = controller(poll = { snapshot })
        vm.select("lighting")
        vm.select("default")
        assertEquals(listOf("status:", "result:default", "result:lighting"), reads)
        assertEquals(listOf("lighting", "default"), saved)
        assertEquals("https://example.org/default/3", state.value.colorUrlFor(page))
        snapshot = both.copy(style_states = both.style_states + ("default" to done.copy(result_ver = 4)))
        vm.refresh()
        assertEquals(listOf("status:default", "result:default"), reads.takeLast(2))
        assertNull(state.value.colorUrlFor(page))
        assertTrue(state.value.mcolor.resultFailed)
    }

    @Test
    fun rechecksTheConfirmedTaskBeforeSpendingQuota() {
        val confirmed = McolorUiState(state = "pool", need = 15, got = 2, total = 10)
        assertTrue(confirmed.matchesConfirmation(confirmed))
        assertFalse(confirmed.copy(got = 8).matchesConfirmation(confirmed))
        assertFalse(confirmed.copy(total = 0).matchesConfirmation(confirmed))
        assertFalse(confirmed.copy(style = "lighting").matchesConfirmation(confirmed))
        assertFalse(confirmed.copy(hasOtherStyle = true, canRequest = false).matchesConfirmation(confirmed))
        assertFalse(confirmed.copy(busy = true).matchesConfirmation(confirmed))
    }

    @Test
    fun missingStyleRequestsOnlyThatStatusAndDoesNotExposeThePriorImage() {
        val vm = controller(poll = { key ->
            if (key.isEmpty()) done.copy(style = "default", styles = options)
            else McolorStatusData(style = key, state = "none", has_other_style = true, can_request = false)
        })
        vm.select("lighting")
        assertTrue(state.value.mcolor.restricted)
        assertNull(state.value.colorDataFor(page))
        assertEquals(listOf("status:", "result:default", "status:lighting"), reads)
        vm.select("default")
        assertEquals("https://example.org/default/3", state.value.colorUrlFor(page))
        assertEquals(3, reads.size)
    }

    @Test
    fun newerResultReplacesOnlyTheChangedStyle() {
        var revision = 3
        val vm = controller(
            poll = { both.copy(style_states = both.style_states + ("default" to done.copy(result_ver = revision))) },
            fetch = { key -> image(key, if (key == "default") revision else 3) },
        )
        vm.select("lighting")
        vm.select("default")
        revision = 4
        vm.refresh()
        assertEquals("https://example.org/default/4", state.value.colorUrlFor(page))
        vm.select("lighting")
        assertEquals("https://example.org/lighting/3", state.value.colorUrlFor(page))
        assertEquals(1, reads.count { it == "result:lighting" })
    }

    @Test
    fun rejectsMismatchedAndLateResponses() {
        val pending = CompletableDeferred<McolorResultData>()
        val vm = controller(fetch = { if (it == "default") pending.await() else image(it) })
        vm.select("lighting")
        pending.complete(image("default"))
        assertEquals("https://example.org/lighting/3", state.value.colorUrlFor(page))
        val styles = McolorStyles()
        styles.accept(both, "", "")
        assertFalse(styles.result("default", done, image("lighting")))
        styles.select("lighting")
        assertFalse(styles.result("default", done, image("default")))
    }

    @Test
    fun requestAndProgressAreIsolatedByStyle() {
        val partial = done.copy(state = "running", done_pages = 1, progress = "1/10")
        val styles = McolorStyles()
        styles.accept(both.copy(style_states = both.style_states + ("lighting" to partial)), "", "lighting")
        assertTrue(styles.needsResult())
        assertTrue(styles.result("lighting", partial, image("lighting")))
        assertFalse(styles.needsResult())
        styles.accept(partial.copy(done_pages = 2), "lighting", "")
        assertTrue(styles.needsResult())
        styles.select("default")
        val selected = styles.project(McolorUiState())
        assertTrue(selected.hasActiveTask)
        assertEquals("done", selected.state)
        assertTrue(selected.pagesMap.isEmpty())
        assertEquals("", selected.progress)
    }

    @Test
    fun savedColorUsesIndicesWithMissingUrlsAndPreservesSkippedPages() {
        val styles = McolorStyles()
        val file = File("offline.img")
        styles.offline = mapOf("lighting" to OfflineColor(3, mapOf(0 to file), listOf("a", "b")))
        val c = styles.project(McolorUiState(config = McolorConfig(on = true)))
        val reading = ReaderAiState(hasMcolor = true, mcolor = c)
        assertEquals("lighting", c.style)
        assertEquals("done", c.state)
        assertEquals(file, reading.colorDataFor(page.copy(url = "")))
        assertNull(reading.colorDataFor(page.copy(url = "", index = 1)))
        assertNull(reading.copy(mcolor = c.copy(config = McolorConfig(on = false))).colorDataFor(page))
    }
}
