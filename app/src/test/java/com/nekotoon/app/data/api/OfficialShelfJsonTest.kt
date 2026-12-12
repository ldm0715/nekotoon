package com.nekotoon.app.data.api

import com.nekotoon.app.data.api.dto.OfficialFavClassListData
import com.nekotoon.app.data.api.dto.OfficialFavIdPair
import com.nekotoon.app.data.api.dto.OfficialFavSyncData
import com.nekotoon.app.data.api.dto.OfficialHistoryData
import com.nekotoon.app.data.api.dto.normalizeEpochMillis
import com.nekotoon.app.data.api.dto.parseEpochMillisString
import com.nekotoon.app.data.prefs.ShelfMode
import com.nekotoon.app.data.prefs.parseShelfMode
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class OfficialShelfJsonTest {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = false
    }

    @Test
    fun `fav_sync decodes numeric and string favTime and ids`() {
        val raw = """
            {
              "list": [
                {
                  "id": "385414",
                  "title": "Sample A",
                  "cover": "//t4.wnacg.download/a.webp",
                  "category": "同人誌",
                  "cate_id": "1",
                  "favcid": "12",
                  "favTime": 1700000000,
                  "is_series": 1,
                  "series_status": "2",
                  "pages": 67,
                  "has_mtr": 1,
                  "has_mcolor": "0"
                },
                {
                  "id": 385415,
                  "title": "Sample B",
                  "cover": "//t4.wnacg.download/b.webp",
                  "favcid": 0,
                  "favTime": "1700001000"
                }
              ],
              "total": 2,
              "has_more": 0,
              "now": 1700002000,
              "ids": [["385414", 12], [385415, "0"], 385416]
            }
        """.trimIndent()

        val data = json.decodeFromString<OfficialFavSyncData>(raw)
        assertEquals(2, data.list.size)
        assertEquals(385414L, data.list[0].id)
        assertEquals(12L, data.list[0].favcid)
        assertEquals(1700000000_000L, data.list[0].favTime)
        assertTrue(data.list[0].is_series)
        assertEquals(2, data.list[0].series_status)
        assertTrue(data.list[0].has_mtr)
        assertEquals(1700001000_000L, data.list[1].favTime)
        assertEquals(
            listOf(
                OfficialFavIdPair(385414L, 12L),
                OfficialFavIdPair(385415L, 0L),
                OfficialFavIdPair(385416L, null),
            ),
            data.ids,
        )
    }

    @Test
    fun `favclass decodes list and membership`() {
        val raw = """
            {
              "list": [
                {"id": "10", "name": "精选"},
                {"id": 20, "name": "待看"}
              ],
              "faved": 1,
              "favcid": "10"
            }
        """.trimIndent()

        val data = json.decodeFromString<OfficialFavClassListData>(raw)
        assertEquals(2, data.list.size)
        assertEquals(10L, data.list[0].id)
        assertEquals("精选", data.list[0].name)
        assertTrue(data.faved)
        assertEquals(10L, data.favcid)
    }

    @Test
    fun `history decodes viewTime and readChIdx`() {
        val raw = """
            {
              "list": [
                {
                  "id": "12345",
                  "title": "Series X",
                  "cover": "//t4.wnacg.download/x.webp",
                  "is_series": 1,
                  "viewTime": "2026-12-01 10:20:30",
                  "readChIdx": "3"
                }
              ],
              "total": 1,
              "has_more": false
            }
        """.trimIndent()

        val data = json.decodeFromString<OfficialHistoryData>(raw)
        assertEquals(1, data.list.size)
        assertEquals(12345L, data.list[0].id)
        assertEquals(3, data.list[0].readChIdx)
        assertTrue(parseEpochMillisString(data.list[0].viewTime, ZoneOffset.UTC) > 0L)
    }

    @Test
    fun `epoch normalizer and shelf mode parser`() {
        assertEquals(0L, normalizeEpochMillis(0L))
        assertEquals(1700000000_000L, normalizeEpochMillis(1700000000L))
        assertEquals(1700000000_123L, normalizeEpochMillis(1700000000_123L))
        assertEquals(ShelfMode.LOCAL, parseShelfMode(null))
        assertEquals(ShelfMode.LOCAL, parseShelfMode("UNKNOWN"))
        assertEquals(ShelfMode.OFFICIAL, parseShelfMode("OFFICIAL"))
    }
}
