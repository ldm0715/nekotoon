package com.nekotoon.app.data.repo

import com.nekotoon.app.data.api.WnacgService
import com.nekotoon.app.data.api.apiUrl
import com.nekotoon.app.data.api.dto.RepairCheck
import com.nekotoon.app.data.api.unwrap
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

class McolorRepairTest {
    private val target = RepairTarget(42, "lighting", 14)

    @Test
    fun omitsUnsetChoicesAndDoesNotMixIdWithPage() {
        assertEquals(mapOf("aid" to "42", "style" to "lighting", "page" to "14"), RepairOptions().fields(target, null))
        assertEquals(mapOf("id" to "8", "skin" to "fair"), RepairOptions(skin = "fair").fields(null, 8))
        assertTrue(runCatching { RepairOptions().fields(null, null) }.isFailure)
    }

    @Test
    fun malformedCostDoesNotBecomeFree() {
        assertEquals(-1, Json.decodeFromString<RepairCheck>("""{"cost_pages":""}""").cost_pages)
        assertEquals(0, Json.decodeFromString<RepairCheck>("""{"cost_pages":"0"}""").cost_pages)
    }

    @Test
    fun allRepairCallsUseOfficialFieldsAndNormalizePictures() = runBlocking {
        MockWebServer().use { server ->
            val json = Json { coerceInputValues = true; ignoreUnknownKeys = true }
            val base = server.url("/").toString()
            val service = Retrofit.Builder().baseUrl(base)
                .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
                .build().create(WnacgService::class.java)
            fun respond(data: String) {
                server.enqueue(MockResponse().setBody("""{"code":0,"data":$data}"""))
            }
            respond("""{"can_repair":"1","cost_pages":"3","batch_size":3}""")
            val check = service.mcolorRepairCheck(apiUrl(base, "mcolor_repair_check", target.fields())).unwrap()
            assertEquals("/?ctl=api&act=mcolor_repair_check&aid=42&style=lighting&page=14", server.takeRequest().path)
            assertTrue(check.can_repair)
            assertEquals(3, check.cost_pages)
            respond("""{"id":"12"}""")
            val created = service.mcolorRepairCreate(
                apiUrl(base, "mcolor_repair_create"),
                RepairOptions("black", "tanned").fields(target, null),
            ).unwrap()
            assertEquals(12L, created.id)
            val create = server.takeRequest()
            assertEquals("POST", create.method)
            assertEquals("aid=42&style=lighting&page=14&hair=black&skin=tanned", create.body.readUtf8())
            respond("""{"id":12,"page_num":"14","status":2,"can_regen":1,"orig_url":"/orig",
                "current_url":"//cdn.example.org/current","versions":[{"ver":"2","url":"new","applied":"0"}]}""")
            val detail = service.repairDetail(base, 12)
            assertEquals("/?ctl=api&act=mcolor_repair_detail&id=12", server.takeRequest().path)
            assertEquals(base + "orig", detail.orig_url)
            assertEquals("http://cdn.example.org/current", detail.current_url)
            assertEquals(base + "new", detail.versions.single().url)
            assertTrue(detail.canApply(2))
            respond("""{"msg":"ok"}""")
            service.mcolorRepairApply(apiUrl(base, "mcolor_repair_apply"), 12, 2)
            val apply = server.takeRequest()
            assertEquals("POST", apply.method)
            assertEquals("id=12&ver=2", apply.body.readUtf8())
            respond("""{"list":[{"id":"12","versions":{},"expired":"1","status":"5"}]}""")
            val query = mapOf("page" to "1", "size" to REPAIR_PAGE_SIZE.toString())
            val history = service.mcolorRepairList(apiUrl(base, "mcolor_repair_list", query)).unwrap()
            assertTrue(history.list.single().isExpired)
            assertTrue(history.list.single().versions.isEmpty())
            assertEquals("/?ctl=api&act=mcolor_repair_list&page=1&size=30", server.takeRequest().path)
        }
    }
}
