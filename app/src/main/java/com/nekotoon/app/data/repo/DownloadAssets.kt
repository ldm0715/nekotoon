package com.nekotoon.app.data.repo

import com.nekotoon.app.data.api.dto.McolorResultData
import com.nekotoon.app.data.api.dto.MtrResultData
import com.nekotoon.app.data.db.DownloadVersion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

/** 只读取已生成的成品。译文独立保存，避免日常阅读缓存刷新时覆盖离线版本。 */
internal class DownloadAssets(
    private val translations: File,
    private val colors: McolorOfflineStore,
    private val translation: suspend (Long) -> MtrResultData?,
    private val color: suspend (Long, String) -> McolorResultData,
) {
    private fun file(aid: Long) = File(translations, "$aid.json")

    suspend fun readTranslation(aid: Long): MtrResultData? = withContext(Dispatchers.IO) {
        val saved = file(aid)
        if (!saved.isFile) return@withContext null
        runCatching { Json.decodeFromString<MtrResultData>(saved.readText()) }.getOrNull()
    }

    suspend fun save(aid: Long, version: DownloadVersion, keys: List<String>): Long = withContext(Dispatchers.IO) {
        var bytes = 0L
        if (version.translated) {
            val saved = readTranslation(aid)
            if (saved == null || !saved.matches(keys)) {
                val result = translation(aid)
                if (result == null || !result.matches(keys)) throw IOException("译文与原画不匹配")
                translations.mkdirs()
                val part = File.createTempFile("$aid-mtr", ".part", translations)
                try {
                    part.writeText(Json.encodeToString(MtrResultData.serializer(), result))
                    currentCoroutineContext().ensureActive()
                    if (!part.renameTo(file(aid))) throw IOException("无法保存译文")
                } finally {
                    if (part.exists()) part.delete()
                }
            }
            bytes += file(aid).length()
        }
        val style = version.colorStyle ?: return@withContext bytes
        val saved = colors.read(aid)[style]
        if (saved == null) {
            val result = color(aid, style)
            val urls = result.downloadUrls(style, keys)
            colors.save(aid, style, result.ver, keys, urls) { _, _ -> }
        }
        val local = saved ?: colors.read(aid)[style]
        if (local == null || local.keys != keys) throw IOException("离线上色图与原画不匹配")
        bytes + local.pages.values.sumOf { it.length() }
    }

    suspend fun remove(aid: Long) = withContext(Dispatchers.IO) {
        colors.removeAlbum(aid)
        file(aid).delete()
        Unit
    }

    suspend fun measuredBytes(): Long = withContext(Dispatchers.IO) {
        colors.measuredBytes() + translations.listFiles().orEmpty().sumOf { it.length() }
    }
}

private fun MtrResultData.matches(keys: List<String>): Boolean {
    if (pages.isEmpty()) return false
    val originals = keys.toSet()
    return pages.all { page ->
        val key = aiPageKey(page.path)
        if (key.isBlank()) pages.size == keys.size else key in originals
    }
}

/** 只有服务端明确跳过的页才回落到原画，不能把还在生成的部分结果标为完成。 */
internal fun McolorResultData.downloadUrls(expectedStyle: String, keys: List<String>): Map<String, String> {
    if (style.isNotBlank() && style.trim() != expectedStyle) throw IOException("上色风格不匹配")
    val urls = pages.entries.associate { (path, page) -> aiPageKey(path) to page.url }
    if (urls.isEmpty() || urls.size != pages.size || urls.values.any { it.isBlank() } ||
        urls.size < (colored_pages ?: 0) || urls.size + skip_pages < keys.size ||
        !keys.toSet().containsAll(urls.keys)
    ) throw IOException("上色页尚未完整或与原画不匹配")
    return urls
}
