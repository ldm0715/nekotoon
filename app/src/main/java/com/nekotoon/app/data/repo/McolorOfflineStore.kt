package com.nekotoon.app.data.repo

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.UUID

internal data class OfflineColor(
    val version: Int,
    val pages: Map<Int, File>,
    val keys: List<String>,
)

/** 原图仍由 DownloadStore 管理。上色按作品和风格独立保存，不记录临时图片地址。 */
internal class McolorOfflineStore(private val root: File, private val client: OkHttpClient) {
    @Serializable
    private data class Index(val style: String, val version: Int, val keys: List<String>, val indices: List<Int>)

    private val lock = Mutex()
    private fun album(aid: Long) = File(root, aid.toString())
    private fun directory(aid: Long, style: String): File {
        require(style.isNotBlank())
        return File(album(aid), UUID.nameUUIDFromBytes(style.toByteArray()).toString())
    }

    suspend fun measuredBytes(): Long = withContext(Dispatchers.IO) {
        root.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    suspend fun read(aid: Long): Map<String, OfflineColor> = withContext(Dispatchers.IO) {
        lock.withLock {
            buildMap {
                for (dir in album(aid).listFiles().orEmpty()) {
                    val manifest = File(dir, "index.json")
                    if (!manifest.isFile) continue
                    val index = runCatching { Json.decodeFromString<Index>(manifest.readText()) }.getOrNull() ?: continue
                    if (index.style.isBlank() || directory(aid, index.style) != dir) continue
                    val files = index.indices.associateWith { File(dir, "$it.img") }
                    if (files.isEmpty() || files.any { (i, file) -> i !in index.keys.indices || file.length() == 0L }) continue
                    put(index.style, OfflineColor(index.version, files, index.keys))
                }
            }
        }
    }

    suspend fun save(
        aid: Long,
        style: String,
        version: Int,
        keys: List<String>,
        urls: Map<String, String>,
        progress: (Int, Int) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val pages = keys.indices.mapNotNull { i -> urls[keys[i]]?.let { i to it } }
        require(pages.isNotEmpty() && pages.size == urls.size) { "上色页与原图不匹配" }
        val target = directory(aid, style)
        val staging = File(album(aid), ".partial-${UUID.randomUUID()}")
        check(staging.mkdirs())
        try {
            progress(0, pages.size)
            pages.forEachIndexed { count, (index, url) ->
                currentCoroutineContext().ensureActive()
                val file = File(staging, "$index.img")
                client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                    val mime = response.body.contentType()
                    if (!response.isSuccessful || (mime != null && mime.type != "image" && mime.subtype != "octet-stream")) {
                        throw IOException("上色页下载失败")
                    }
                    val written = file.outputStream().use { response.body.byteStream().copyTo(it) }
                    if (written == 0L) throw IOException("上色页为空")
                }
                progress(count + 1, pages.size)
            }
            val index = Index(style, version, keys, pages.map { it.first })
            File(staging, "index.json").writeText(Json.encodeToString(Index.serializer(), index))
            lock.withLock {
                currentCoroutineContext().ensureActive()
                check(!target.exists() && staging.renameTo(target)) { "保存风格失败" }
            }
        } finally {
            if (staging.exists()) staging.deleteRecursively()
        }
    }

    suspend fun remove(aid: Long, style: String) = withContext(Dispatchers.IO) {
        lock.withLock { check(directory(aid, style).deleteRecursively()) }
    }

    suspend fun removeAlbum(aid: Long) = withContext(Dispatchers.IO) {
        lock.withLock { album(aid).deleteRecursively() }
    }
}
