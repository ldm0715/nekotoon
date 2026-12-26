package com.nekotoon.app.data.repo

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class McolorOfflineStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private val keys = listOf("data/a", "data/b", "data/c")

    @Test
    fun sameUrlDoesNotShareDataAcrossStylesOrVersions() {
        val image = McolorImage("https://img1.example.org/data/1.webp?verify=1", "default", 4)
        assertNotEquals(image.cacheKey, image.copy(style = "lighting").cacheKey)
        assertNotEquals(image.cacheKey, image.copy(version = 5).cacheKey)
    }

    @Test
    fun independentStylesSurviveReopenAndRemovalPreservesOtherStyles() = runBlocking {
        MockWebServer().use { server ->
            val root = folder.newFolder()
            val store = McolorOfflineStore(root, OkHttpClient())
            val progress = mutableListOf<Int>()
            val urls = mapOf("data/a" to server.url("/first").toString(), "data/c" to server.url("/last").toString())
            for (style in listOf("default", "lighting")) {
                repeat(2) {
                    server.enqueue(MockResponse().setHeader("Content-Type", "image/webp").setBody("$style-$it"))
                }
                store.save(11, style, 3, keys, urls) { done, _ -> progress += done }
            }
            assertEquals(listOf(0, 1, 2, 0, 1, 2), progress)
            val reopened = McolorOfflineStore(root, OkHttpClient())
            val colors = reopened.read(11)
            assertEquals(setOf("default", "lighting"), colors.keys)
            assertEquals(3, colors.getValue("lighting").version)
            assertEquals(setOf(0, 2), colors.getValue("lighting").pages.keys)
            assertEquals("lighting-1", colors.getValue("lighting").pages.getValue(2).readText())
            assertTrue(reopened.read(12).isEmpty())
            reopened.remove(11, "lighting")
            assertEquals(setOf("default"), reopened.read(11).keys)
            reopened.removeAlbum(11)
            assertTrue(reopened.read(11).isEmpty())
        }
    }

    @Test
    fun failedDownloadDoesNotPublishTruncatedStyle() = runBlocking {
        MockWebServer().use { server ->
            val root = folder.newFolder()
            val store = McolorOfflineStore(root, OkHttpClient())
            server.enqueue(MockResponse().setBody("first"))
            server.enqueue(MockResponse().setResponseCode(503))
            val urls = mapOf("data/a" to server.url("/a").toString(), "data/b" to server.url("/b").toString())
            val failure = runCatching { store.save(2, "lighting", 1, keys, urls) { _, _ -> } }
            assertTrue(failure.isFailure)
            assertTrue(store.read(2).isEmpty())
            assertTrue(root.resolve("2").listFiles().orEmpty().isEmpty())
        }
    }
}
