package com.nekotoon.app.data.repo

import com.nekotoon.app.data.backup.BACKUP_FORMAT
import com.nekotoon.app.data.backup.LEGACY_VERSION
import com.nekotoon.app.data.backup.BackupDay
import com.nekotoon.app.data.backup.BackupFavorite
import com.nekotoon.app.data.backup.BackupFile
import com.nekotoon.app.data.backup.BackupGroup
import com.nekotoon.app.data.backup.BackupPart.FAVORITES
import com.nekotoon.app.data.backup.BackupPart.TAGS
import com.nekotoon.app.data.backup.BackupTag
import com.nekotoon.app.data.backup.BackupTagGroup
import com.nekotoon.app.data.backup.combineBackup
import com.nekotoon.app.data.backup.encodeBackup
import com.nekotoon.app.data.backup.only
import com.nekotoon.app.data.db.BackupSnapshot
import com.nekotoon.app.data.net.WebdavClient
import com.nekotoon.app.data.net.WebdavConfig
import com.nekotoon.app.data.net.WebdavException
import com.nekotoon.app.data.prefs.ShelfMode
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupRemoteTest {
    private val server = MockWebServer()
    private val root = WebdavClient(OkHttpClient(), WebdavConfig(server.url("/dav/").toString(), "u", "p"))
    private val json = Json { ignoreUnknownKeys = true }
    private val remote = BackupRemote(root, json)
    private val date = LocalDate.of(2026, 12, 27)
    private val mixed = BackupDay(date, hasFolder = true, hasLegacy = true)
    private val legacy = BackupFile(
        format = BACKUP_FORMAT,
        version = LEGACY_VERSION,
        exportedAt = 123,
        favorites = listOf(BackupFavorite(1, 100)),
        groups = listOf(BackupGroup("收藏夹", 90)),
        tags = listOf(BackupTag("旧标签", group = "旧分组")),
        tagGroups = listOf(BackupTagGroup("旧分组")),
    )
    private val tags = legacy.only(TAGS).copy(exportedAt = 456, tags = listOf(BackupTag("新标签")))
    private val all = ShelfMode.LOCAL.backupParts()

    @After
    fun close() = server.shutdown()

    private fun respond(code: Int, body: String = "") {
        server.enqueue(MockResponse().setResponseCode(code).setBody(body))
    }

    private fun respond(file: BackupFile) = respond(200, encodeBackup(file, json))

    @Test
    fun listDatesAndParts() = runBlocking {
        respond(207, """
            <multistatus>
              <response><href>/dav/2026-12-27/</href><collection/></response>
              <response><href>/dav/2026-12-27.json</href></response>
              <response><href>/dav/2026-12-26.json</href></response>
              <response><href>/dav/2026-12-28/</href><collection/></response>
              <response><href>/dav/2026-13-40/</href><collection/></response>
              <response><href>/dav/notes/</href><collection/></response>
            </multistatus>
        """.trimIndent())
        assertEquals(
            listOf(BackupDay(date.plusDays(1), true, false), mixed, BackupDay(date.minusDays(1), false, true)),
            root.listDays(),
        )
        respond(207, """
            <multistatus>
              <response><href>/dav/$date/tags.json</href></response>
              <response><href>/dav/$date/favorites.json.tmp</href></response>
              <response><href>/dav/$date/favorites.json/</href><collection/></response>
            </multistatus>
        """.trimIndent())
        assertEquals(setOf(TAGS), root.forDate(date).listParts())
        assertEquals("/dav/", server.takeRequest().path)
        assertEquals("/dav/$date/", server.takeRequest().path)
    }

    @Test
    fun sameDayUsesNewTagsAndLegacyFavorites() = runBlocking {
        respond(404)
        respond(tags)
        respond(legacy)
        val result = remote.readDay(mixed, all, false)
        assertEquals(setOf(FAVORITES), result.legacy)
        assertEquals(tags, result.files[TAGS])
        assertEquals(legacy.only(FAVORITES), result.files[FAVORITES])
        val combined = combineBackup(result.files)
        assertEquals(legacy.favorites, combined.favorites)
        assertEquals(tags.tags, combined.tags)
        assertEquals("/dav/$date/favorites.json", server.takeRequest().path)
        assertEquals("/dav/$date/tags.json", server.takeRequest().path)
        assertEquals("/dav/$date.json", server.takeRequest().path)
    }

    @Test
    fun officialRestoresOnlyTagsAndReadsLegacyOnce() = runBlocking {
        val parts = ShelfMode.OFFICIAL.backupParts()
        assertEquals(setOf(TAGS), parts)
        respond(legacy)
        val result = remote.readDay(mixed, parts, true)
        val plan = planMerge(BackupSnapshot(), combineBackup(result.files), 999)
        assertTrue(plan.newFavorites.isEmpty() && plan.newGroups.isEmpty())
        assertEquals("旧分组", plan.tagGroupByTag["旧标签"])
        assertEquals("/dav/$date.json", server.takeRequest().path)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun missingLegacyTagsAreUnavailableButEmptyTagGroupsCanBeRecovered() = runBlocking {
        respond(legacy.copy(tags = emptyList(), tagGroups = emptyList()))
        assertEquals(setOf(FAVORITES), remote.readDay(mixed, all, true).files.keys)
        respond(legacy.copy(tags = emptyList()))
        val groupsOnly = remote.readDay(mixed, all, true)
        assertEquals(all, groupsOnly.files.keys)
        assertTrue(groupsOnly.requiresMerge(setOf(TAGS)))
        assertFalse(groupsOnly.requiresMerge(setOf(FAVORITES)))
        assertEquals(2, server.requestCount)
    }

    @Test
    fun invalidNewFileDoesNotSilentlyUseLegacy() = runBlocking {
        respond(legacy.only(FAVORITES))
        respond(200, "bad json")
        respond(legacy)
        val result = remote.readDay(mixed, all, false)
        assertEquals(setOf(TAGS), result.errors.keys)
        assertEquals(setOf(FAVORITES), result.files.keys)
        assertEquals(2, server.requestCount)
        assertEquals(legacy.only(TAGS), remote.readDay(mixed, all, true).files[TAGS])
    }

    @Test
    fun emptyNewTagsStillTakePrecedence() = runBlocking {
        respond(tags.copy(tags = emptyList(), tagGroups = emptyList()))
        respond(legacy)
        val result = remote.readDay(mixed, setOf(TAGS), false)
        assertTrue(result.files.getValue(TAGS).tags.isEmpty())
        assertFalse(result.requiresMerge(setOf(TAGS)))
        assertTrue(result.legacy.isEmpty())
        assertEquals(1, server.requestCount)
    }

    @Test
    fun uploadOnlyTouchesDateFolderAndRequestedFile() = runBlocking {
        respond(201)
        respond(404)
        respond(201)
        respond(tags)
        respond(201)
        respond(tags)
        root.ensureDate(date)
        remote.publish(date, TAGS, tags, null)
        val requests = List(6) { server.takeRequest() }
        assertEquals(listOf("MKCOL", "GET", "PUT", "GET", "MOVE", "GET"), requests.map { it.method })
        assertEquals("/dav/$date", requests.first().path)
        assertTrue(requests.drop(1).all { it.path!!.startsWith("/dav/$date/tags.json") })
        assertEquals(server.url("/dav/$date/tags.json").toString(), requests[4].getHeader("Destination"))
        val payload = requests[2].body.readUtf8()
        assertFalse(payload.contains("\"favorites\""))
        assertFalse(payload.contains("\"groups\""))
    }

    @Test
    fun existingFolderIsReusedAndChangedTargetIsNotOverwritten() = runBlocking {
        respond(405)
        respond(207)
        root.ensureDate(date)
        respond(tags)
        val error = runCatching { remote.publish(date, TAGS, tags, null) }.exceptionOrNull()
        assertTrue(error is WebdavException)
        assertEquals(3, server.requestCount)
        assertEquals("MKCOL", server.takeRequest().method)
        assertEquals("PROPFIND", server.takeRequest().method)
        assertEquals("GET", server.takeRequest().method)
    }

    @Test
    fun onlyNotFoundAllowsDirectoryCreation() = runBlocking {
        respond(404)
        respond(207)
        respond(403)
        assertFalse(root.dateExists(date))
        assertTrue(root.dateExists(date))
        val error = runCatching { root.dateExists(date) }.exceptionOrNull()
        assertEquals(403, (error as WebdavException).status)
        assertEquals(3, server.requestCount)
    }

    @Test
    fun fallbackPutRollsBackOnlyTheAffectedPart() = runBlocking {
        val previous = legacy.only(TAGS)
        respond(previous)
        respond(201)
        respond(tags)
        respond(501)
        respond(204)
        respond(200, "corrupt")
        respond(204)
        respond(previous)
        val error = runCatching { remote.publish(date, TAGS, tags, previous) }.exceptionOrNull()
        assertTrue(error is WebdavException)
        assertEquals(8, server.requestCount)
        val requests = List(8) { server.takeRequest() }
        assertTrue(requests.all { it.path!!.startsWith("/dav/$date/tags.json") })
        assertEquals("PUT", requests[6].method)
        assertEquals(encodeBackup(previous, json), requests[6].body.readUtf8())
    }

    @Test
    fun wrongTypeAndVersionAreRefusedBeforeWriting() = runBlocking {
        respond(legacy)
        respond(tags)
        for (part in listOf(TAGS, FAVORITES)) {
            val error = runCatching { remote.existing(date, part) }.exceptionOrNull()
            assertTrue(error is WebdavException)
        }
        assertEquals(2, server.requestCount)
    }
}
