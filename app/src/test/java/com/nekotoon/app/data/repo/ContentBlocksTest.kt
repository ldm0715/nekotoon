package com.nekotoon.app.data.repo

import com.nekotoon.app.data.api.ApiException
import com.nekotoon.app.data.api.WnacgService
import com.nekotoon.app.data.api.dto.BlockedUploader
import com.nekotoon.app.data.api.dto.ContentBlocks
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.net.URLDecoder

class ContentBlocksTest {
    private fun service(server: MockWebServer): WnacgService {
        val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
        return Retrofit.Builder().baseUrl(server.url("/"))
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build().create(WnacgService::class.java)
    }

    @Test
    fun readsFullListAndPostsOnlyTheExpectedFormField() = runBlocking {
        MockWebServer().use { server ->
            val api = service(server)
            val base = server.url("/").toString()
            val response = """{"code":0,"data":{"uploaders":[{"uid":"4294967297","name":"木 & 水"}],"tags":["A+B"]}}"""
            server.enqueue(MockResponse().setBody(response))
            val rules = api.contentBlocks(base, null)
            assertEquals(listOf(BlockedUploader(4294967297L, "木 & 水")), rules.uploaders)
            assertEquals(listOf("A+B"), rules.tags)
            val get = server.takeRequest()
            assertEquals("GET", get.method)
            assertEquals("/?ctl=api&act=block_get", get.path)
            val edits = listOf(
                Triple(BlockEdit.AddUploader("  木 & 水 "), "block_add_user", "name=木 & 水"),
                Triple(BlockEdit.RemoveUploader(4294967297L), "block_del_user", "uid=4294967297"),
                Triple(BlockEdit.AddTag(" A+B "), "block_add_tag", "tag=A+B"),
                Triple(BlockEdit.RemoveTag("A+B"), "block_del_tag", "tag=A+B"),
            )
            for ((edit, action, field) in edits) {
                server.enqueue(MockResponse().setBody(response))
                assertEquals(rules, api.contentBlocks(base, edit))
                val post = server.takeRequest()
                assertEquals("POST", post.method)
                assertEquals("/?ctl=api&act=$action", post.path)
                assertTrue(post.getHeader("Content-Type").orEmpty().startsWith("application/x-www-form-urlencoded"))
                val body = post.body.readUtf8()
                assertEquals(1, body.split('&').size)
                assertEquals(field, URLDecoder.decode(body, "UTF-8"))
            }
        }
    }

    @Test
    fun handlesEmptyListsAndServerRejection() = runBlocking {
        MockWebServer().use { server ->
            val api = service(server)
            val base = server.url("/").toString()
            server.enqueue(MockResponse().setBody("""{"code":0,"data":{"tags":null}}"""))
            assertEquals(ContentBlocks(), api.contentBlocks(base, null))
            server.enqueue(MockResponse().setBody("""{"code":0,"msg":"ok"}"""))
            assertEquals(ContentBlocks(), api.contentBlocks(base, BlockEdit.AddUploader("example")))
            server.enqueue(MockResponse().setBody("""{"code":1,"msg":"找不到投稿者"}"""))
            val error = runCatching { api.contentBlocks(base, BlockEdit.AddUploader("example")) }.exceptionOrNull()
            assertEquals("找不到投稿者", (error as ApiException).serverMsg)
        }
    }

    @Test
    fun checksEmptyDuplicateAndFullListsWithoutBlockingRemovals() {
        val partial = ContentBlocks(listOf(BlockedUploader(9, "name")), listOf("tag"))
        assertNotNull(partial.validationError(BlockEdit.AddUploader(" ")))
        assertNotNull(partial.validationError(BlockEdit.AddTag(" ")))
        assertNotNull(partial.validationError(BlockEdit.AddUploader(" name ")))
        assertNotNull(partial.validationError(BlockEdit.AddTag(" tag ")))
        assertNull(partial.validationError(BlockEdit.AddTag("new")))
        assertNull(partial.validationError(BlockEdit.AddUploader("new")))
        val full = ContentBlocks(
            uploaders = (1L..10L).map { BlockedUploader(it, "user$it") },
            tags = (1..20).map { "tag$it" },
        )
        assertNotNull(full.validationError(BlockEdit.AddUploader("new")))
        assertNotNull(full.validationError(BlockEdit.AddTag("new")))
        assertNull(full.validationError(BlockEdit.RemoveUploader(1)))
        assertNull(full.validationError(BlockEdit.RemoveTag("tag1")))
    }
}
