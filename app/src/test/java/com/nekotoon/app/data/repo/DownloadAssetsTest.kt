package com.nekotoon.app.data.repo

import com.nekotoon.app.data.api.dto.McolorPageEntry
import com.nekotoon.app.data.api.dto.McolorResultData
import com.nekotoon.app.data.api.dto.MtrPageData
import com.nekotoon.app.data.api.dto.MtrResultData
import com.nekotoon.app.data.db.DownloadVersion
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DownloadAssetsTest {
    @get:Rule val folder = TemporaryFolder()
    private val keys = listOf("data/a", "data/b")
    private val translated = MtrResultData(pages = keys.map { MtrPageData(path = "/$it") })

    @Test
    fun selectedVersionsSurviveReopenAndResumeWithoutDownloadingTwice() = runBlocking {
        MockWebServer().use { server ->
            val calls = mutableListOf<String>()
            val original = folder.newFolder()
            val images = folder.newFolder()
            val colors = McolorOfflineStore(images, OkHttpClient())
            fun assets() = DownloadAssets(
                original, colors,
                translation = { calls += "translation"; translated },
                color = { _, style ->
                    calls += style
                    McolorResultData(
                        pages = mapOf("/data/b" to McolorPageEntry(server.url("/image").toString())),
                        skip_pages = 1, style = style, ver = 2,
                    )
                },
            )
            assertEquals(0L, assets().save(1, DownloadVersion(), keys))
            assertTrue(calls.isEmpty())
            assertTrue(assets().save(2, DownloadVersion(true), keys) > 0)
            assertEquals(listOf("translation"), calls)
            assertEquals(translated, assets().readTranslation(2))
            assertTrue(colors.read(2).isEmpty())
            server.enqueue(MockResponse().setBody("image"))
            assertEquals(5L, assets().save(3, DownloadVersion(false, "default"), keys))
            assertNull(assets().readTranslation(3))
            server.enqueue(MockResponse().setBody("image"))
            val both = DownloadVersion(true, "lighting")
            val savedBytes = assets().save(4, both, keys)
            assertTrue(savedBytes > 5)
            assertEquals(savedBytes, assets().save(4, both, keys))
            assertEquals(listOf("translation", "default", "translation", "lighting"), calls)
            assertEquals(translated, assets().readTranslation(4))
            assertEquals(setOf(1), colors.read(4).getValue("lighting").pages.keys)
            assets().remove(4)
            assertNull(assets().readTranslation(4))
            assertTrue(colors.read(4).isEmpty())
            assertEquals(translated, assets().readTranslation(2))
        }
    }

    @Test
    fun missingTranslationOrIncompleteColorDoesNotCountAsDone() = runBlocking {
        val colors = McolorOfflineStore(folder.newFolder(), OkHttpClient())
        val partial = McolorResultData(style = "lighting", pages = mapOf("data/a" to McolorPageEntry("url")))
        val assets = DownloadAssets(folder.newFolder(), colors, { null }, { _, _ -> partial })
        assertTrue(runCatching { assets.save(1, DownloadVersion(true), keys) }.isFailure)
        assertTrue(runCatching { assets.save(1, DownloadVersion(false, "lighting"), keys) }.isFailure)
        assertTrue(runCatching { partial.copy(skip_pages = 1).downloadUrls("default", keys) }.isFailure)
        assertTrue(runCatching { partial.copy(skip_pages = 1).downloadUrls("lighting", listOf("data/c")) }.isFailure)
        assertTrue(colors.read(1).isEmpty())
    }
}
