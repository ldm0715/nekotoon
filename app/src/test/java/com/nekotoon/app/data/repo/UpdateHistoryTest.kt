package com.nekotoon.app.data.repo

import java.io.IOException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateHistoryTest {
    private fun repo(respond: Response.Builder.(HttpUrl) -> Unit): UpdateRepo {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .apply { respond(request.url) }
                .build()
        }.build()
        val json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        }
        return UpdateRepo(client, json)
    }

    @Test
    fun historyOnlyIncludesIntermediateStableVersions() = runBlocking {
        val repo = repo { url ->
            assertEquals("/repos/$REPO_SLUG/releases", url.encodedPath)
            body(
                """[
                    {"tag_name":"v1.2.1"},
                    {"tag_name":"v1.2.0"},
                    {"tag_name":"v1.1.3","draft":true},
                    {"tag_name":"v1.1.2","prerelease":true},
                    {"tag_name":"v1.1.1-rc1"},
                    {"tag_name":"nightly"},
                    {"tag_name":"1.0.0","body":null},
                    {"tag_name":"v0.8.2"},
                    {"tag_name":"v0.8.1"},
                    {"tag_name":"V1.1.0","body":"  新功能  ","published_at":"2026-12-13T00:00:00Z"},
                    {"tag_name":"v1.1"}
                ]""".toResponseBody(),
            )
        }
        val history = repo.history("0.8.2", "1.2.0")
        assertEquals(listOf("1.1.0", "1.0.0"), history.map { it.version })
        assertEquals("新功能", history.first().notes)
        assertTrue(history.first().publishedAt > 0)
        assertEquals("", history.last().notes)
    }

    @Test
    fun mergesPagesInNumericOrderAndKeepsLatestApk() = runBlocking {
        val repo = repo { url ->
            when {
                url.encodedPath.endsWith("/latest") -> body(
                    """{"tag_name":"v1.11.0","assets":[{"name":"new.apk","browser_download_url":"new"}]}"""
                        .toResponseBody(),
                )
                url.queryParameter("page") == "1" -> {
                    header("Link", """<https://api.github.com/releases?page=2>; rel="next"""")
                    body("""[{"tag_name":"v1.9.0"}]""".toResponseBody())
                }
                else -> {
                    assertEquals("2", url.queryParameter("page"))
                    body(
                        """[{"tag_name":"1.9.0"},
                            {"tag_name":"v1.10.0","assets":[{"name":"old.apk","browser_download_url":"old"}]}]"""
                            .toResponseBody(),
                    )
                }
            }
        }
        val latest = repo.latest()
        val history = repo.history("1.8.0", latest.version)
        assertEquals(listOf("1.10.0", "1.9.0"), history.map { it.version })
        assertEquals("new", latest.apkUrl)
    }

    @Test
    fun adjacentVersionsHaveNoHistory() = runBlocking {
        val repo = repo { body("""[{"tag_name":"v1.2.0"},{"tag_name":"v1.1.0"}]""".toResponseBody()) }
        assertTrue(repo.history("1.1.0", "1.2.0").isEmpty())
    }

    @Test
    fun failedSecondPageDiscardsPartialHistory() = runBlocking {
        val repo = repo { url ->
            if (url.queryParameter("page") == "1") {
                header("Link", """<https://api.github.com/releases?page=2>; rel="next"""")
                body("""[{"tag_name":"v1.1.0"}]""".toResponseBody())
            } else {
                code(403).body("".toResponseBody())
            }
        }
        assertTrue(repo.history("0.8.2", "1.2.0").isEmpty())
    }

    @Test
    fun invalidAndUnavailableResponsesFallBackToLatestOnly() = runBlocking {
        val invalid = repo { body("invalid".toResponseBody()) }
        val offline = repo { throw IOException("offline") }
        assertTrue(invalid.history("0.8.2", "1.2.0").isEmpty())
        assertTrue(offline.history("0.8.2", "1.2.0").isEmpty())
    }
}
