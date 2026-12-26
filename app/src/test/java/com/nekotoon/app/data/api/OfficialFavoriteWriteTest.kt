package com.nekotoon.app.data.api

import com.nekotoon.app.data.api.dto.AlbumDetail
import com.nekotoon.app.data.api.dto.ApiEnvelope
import com.nekotoon.app.data.db.AlbumEntity
import com.nekotoon.app.data.repo.fetchOfficialFavorite
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

class OfficialFavoriteWriteTest {
    private val server = MockWebServer()
    private val base = server.url("/").toString()
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }
    private val api = Retrofit.Builder().baseUrl(base)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build().create(WnacgService::class.java)

    @After
    fun close() = server.close()

    @Test
    fun acceptsSuccessfulWritesWithoutAnObjectPayload() = runBlocking {
        for ((cid, body) in listOf(
            0L to """{"code":0}""",
            0L to """{"code":0,"data":null}""",
            2L to """{"code":0,"data":[]}""",
            3L to """{"code":0,"data":{"ok":true}}""",
        )) {
            server.enqueue(MockResponse().setBody(body))
            api.favAdd(apiUrl(base, "fav_add"), 42, cid).requireSuccess()
            val request = server.takeRequest()
            assertEquals("POST", request.method)
            assertEquals("/?ctl=api&act=fav_add", request.path)
            assertEquals("aid=42&favcid=$cid", request.body.readUtf8())
        }
        server.enqueue(MockResponse().setBody("""{"code":0,"data":""}"""))
        api.favDel(apiUrl(base, "fav_del"), 42).requireSuccess()
        val request = server.takeRequest()
        assertEquals("/?ctl=api&act=fav_del", request.path)
        assertEquals("aid=42", request.body.readUtf8())
    }

    @Test
    fun preservesBusinessErrorsEvenWhenDataIsAnArray() = runBlocking {
        for (code in listOf(1, 401, 403)) {
            server.enqueue(MockResponse().setBody("""{"code":$code,"msg":"拒绝操作","data":[]}"""))
            val error = runCatching {
                api.favAdd(apiUrl(base, "fav_add"), 42, 0).requireSuccess()
            }.exceptionOrNull() as ApiException
            assertEquals(code, error.code)
            assertEquals("拒绝操作", error.serverMsg)
        }
    }

    @Test
    fun detailFavoriteFlagAcceptsNumbersAndBooleans() {
        for (value in listOf("1", "true", "\"1\"", "0", "false")) {
            val detail = json.decodeFromString<AlbumDetail>(
                """{"id":42,"title":"A","cover":"a.webp","faved":$value}""",
            )
            assertEquals(value != "0" && value != "false", detail.faved)
        }
    }

    @Test
    fun checksCurrentMembershipBeforeRestoringAMissingFavorite() = runBlocking {
        val album = AlbumEntity(aid = 42, title = "A", cover = "a.webp")
        server.enqueue(MockResponse().setBody("""{"code":0,"data":{"faved":1,"favcid":"18"}}"""))
        val favorite = api.fetchOfficialFavorite(base, album)
        assertEquals(18L, favorite?.favcid)
        assertEquals(42L, favorite?.aid)
        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/?ctl=api&act=favclass&aid=42", request.path)
        server.enqueue(MockResponse().setBody("""{"code":0,"data":{"faved":false}}"""))
        assertEquals(null, api.fetchOfficialFavorite(base, album))
    }

    @Test
    fun readsStillRequireData() {
        val response = ApiEnvelope<String>(code = 0)
        assertTrue(runCatching { response.unwrap() }.exceptionOrNull() is ApiException)
    }
}
