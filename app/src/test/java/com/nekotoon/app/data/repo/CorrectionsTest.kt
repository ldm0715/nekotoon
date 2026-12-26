package com.nekotoon.app.data.repo

import com.nekotoon.app.data.api.ApiException
import com.nekotoon.app.data.api.WnacgService
import com.nekotoon.app.data.api.dto.CorrectionResult
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.net.URLDecoder

class CorrectionsTest {
    private val server = MockWebServer()
    private val base = server.url("/").toString()
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }
    private val api = Retrofit.Builder().baseUrl(base)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build().create(WnacgService::class.java)

    @After
    fun close() = server.close()

    @Test
    fun suggestionsAndStatusUseGet() = runBlocking {
        for (keyword in listOf("", "木+水")) {
            server.enqueue(MockResponse().setBody("""{"code":0,"data":{"list":[
                {"name":" Tag "},{"name":"TAG"},{"name":" "},{"name":"木+水"}]}}"""))
            assertEquals(listOf("Tag", "木+水"), api.suggestTags(base, keyword))
            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("tag_suggest", request.requestUrl?.queryParameter("act"))
            assertEquals(keyword, request.requestUrl?.queryParameter("kw"))
            assertEquals("14", request.requestUrl?.queryParameter("limit"))
        }
        server.enqueue(MockResponse().setBody("""{"code":0,"data":{"can_submit":"1","is_priv":0,
            "max_per_submit":"5","report_left":"0","title_pending":2,"title_pending_limit":3}}"""))
        val status = api.correctionStatus(base, 9)
        assertTrue(status.can_submit)
        assertFalse(status.is_priv!!)
        assertEquals(5, status.max_per_submit)
        assertEquals(0, status.report_left)
        assertEquals(2, status.title_pending)
        assertEquals(3, status.title_pending_limit)
        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/?ctl=api&act=tag_status&aid=9", request.path)
    }

    @Test
    fun postsOnlyExpectedFieldsAndParsesOptionalData() = runBlocking {
        server.enqueue(MockResponse().setBody(
            """{"code":0,"data":{"immediate":"1","tags":["旧","木+水","新"],"msg":"通过"}}""",
        ))
        val result = api.submitCorrection(base, 9, Correction.Add(listOf("木+水", "新")))
        assertEquals(CorrectionResult("通过", true, listOf("旧", "木+水", "新")), result)
        assertPost("tag_submit", "aid=9", "tags=木+水,新", "source=app")
        for ((reason, code) in ReportReason.entries.zip(listOf("mismatch", "ad", "malicious"))) {
            server.enqueue(MockResponse().setBody("""{"code":0}"""))
            val report = Correction.Report("A&B", reason, "a + b")
            assertEquals(CorrectionResult(), api.submitCorrection(base, 9, report))
            assertPost("tag_report", "aid=9", "tag=A&B", "reason_type=$code", "note=a + b")
        }
        server.enqueue(MockResponse().setBody("""{"code":1,"msg":"申请已达上限"}"""))
        val error = runCatching { api.submitCorrection(base, 9, Correction.Rename("新标题", "")) }.exceptionOrNull()
        assertEquals("申请已达上限", (error as ApiException).serverMsg)
        assertPost("title_suggest", "aid=9", "title=新标题", "reason=", "source=app")
    }

    private fun assertPost(action: String, vararg expected: String) {
        val post = server.takeRequest()
        assertEquals("POST", post.method)
        assertEquals("/?ctl=api&act=$action", post.path)
        assertTrue(post.getHeader("Content-Type").orEmpty().startsWith("application/x-www-form-urlencoded"))
        val fields = post.body.readUtf8().split('&').map { URLDecoder.decode(it, "UTF-8") }
        assertEquals(expected.toList(), fields)
    }
}
