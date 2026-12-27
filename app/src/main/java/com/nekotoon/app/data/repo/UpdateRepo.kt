package com.nekotoon.app.data.repo

import com.nekotoon.app.data.api.dto.GithubRelease
import com.nekotoon.app.data.update.compareVersions
import com.nekotoon.app.data.update.isNewerVersion
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.OffsetDateTime
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 本仓库地址。**这是全 App 唯一一份** —— 设置页「关于」组那枚入口行也引用它，
 * 改仓库只改这一个字符串。
 */
const val REPO_SLUG = "ldm0715/nekotoon"

/** 给人看的仓库页，设置页那行「GitHub 仓库」跳它。 */
const val REPO_URL = "https://github.com/$REPO_SLUG"

private const val RELEASES_API = "https://api.github.com/repos/$REPO_SLUG/releases"
private val stableTag = Regex("""[vV]?\d+(?:\.\d+)*""")

/** 历史版本只提供说明，安装包始终取自最新正式版。 */
data class ReleaseNote(val version: String, val notes: String, val publishedAt: Long)

/** 一次检查更新的失败。[message] 是可以直接显示的整句。 */
class UpdateException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * 一次可用的新版发布。
 *
 * [apkUrl] 为 `null` 表示这个 release **没有附 APK**（只写了说明）——
 * 那时弹层里那颗「更新」整个不出现，只留「前往下载」。
 */
data class ReleaseInfo(
    /** 已剥掉 `v` 前缀，可直接与 `versionName` 比。 */
    val version: String,
    /** release 说明，Markdown 原文。可能是空串。 */
    val notes: String,
    val htmlUrl: String,
    /** 发布时间（epoch millis）。**0 表示 GitHub 没给**，那时弹层标题不画日期。 */
    val publishedAt: Long,
    val apkUrl: String?,
    val apkName: String?,
    val apkSize: Long,
)

/**
 * 打 GitHub Releases 检查新版本。
 *
 * ## 为什么不复用 `WnacgService`
 *
 * 那个 Retrofit 实例绑死了走 DoH 的 `apiClient` —— `DohDns` 把域名解析导向 wnacg 的
 * DoH 端点，拿它解析 `api.github.com` 只会失败。这里用独立的 [client]
 * （见 `HttpClients.update`，系统 DNS + 跟随重定向）。
 */
class UpdateRepo(
    private val client: OkHttpClient,
    private val json: Json,
) {

    private fun releaseRequest(url: String) = Request.Builder()
        .url(url)
        .header("Accept", "application/vnd.github+json")
        .build()

    suspend fun latest(): ReleaseInfo = withContext(Dispatchers.IO) {
        val request = releaseRequest("$RELEASES_API/latest")
        val response = try {
            client.newCall(request).execute()
        } catch (e: IOException) {
            throw UpdateException("连不上 GitHub：${e.message ?: e.javaClass.simpleName}", e)
        }

        response.use {
            if (!it.isSuccessful) throw UpdateException(httpMessage(it.code))
            val body = it.body.string()
            runCatching { json.decodeFromString<GithubRelease>(body) }
                .getOrElse { e -> throw UpdateException("GitHub 的响应看不懂", e) }
                .toReleaseInfo()
        }
    }

    /** 仅加载已安装版与目标版之间的正式版。任一页失败时只展示最新说明。 */
    suspend fun history(localVersion: String, latestVersion: String): List<ReleaseNote> =
        withContext(Dispatchers.IO) {
            val notes = sortedMapOf<String, ReleaseNote>(Comparator { a, b -> compareVersions(b, a) })
            var page = 1
            try {
                do {
                    currentCoroutineContext().ensureActive()
                    val request = releaseRequest("$RELEASES_API?per_page=100&page=$page")
                    val hasNext = client.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) return@withContext emptyList()
                        val releases = json.decodeFromString<List<GithubRelease>>(response.body.string())
                        for (release in releases) {
                            val note = release.intermediateNote(localVersion, latestVersion) ?: continue
                            notes.putIfAbsent(note.version, note)
                        }
                        response.headers("Link").any { it.contains("rel=\"next\"") }
                    }
                    page++
                } while (hasNext)
                notes.values.toList()
            } catch (_: IOException) {
                emptyList()
            } catch (_: SerializationException) {
                emptyList()
            }
        }

    /**
     * 把 APK 下到 [target]，边下边报进度。
     *
     * ⚠️ 走的是**同一个跟随重定向的 client** —— asset 直链会 302 到
     * `objects.githubusercontent.com`，这里不跟就是下一个空文件。
     *
     * [onProgress] 在 IO 线程上被调，值域 `0f..1f`。服务器不给 `Content-Length`
     * 时（分块编码）**不报进度**，弹层那边就一直停在「下载中」的不确定态。
     *
     * 可取消：协程被取消时掐掉 socket（连接卡死也停得住）。取消**不抛** [UpdateException]，
     * 直接原样抛出 `CancellationException`。
     */
    suspend fun download(apkUrl: String, target: File, onProgress: (Float) -> Unit) {
        withContext(Dispatchers.IO) {
            val call = client.newCall(Request.Builder().url(apkUrl).build())

            // 取消看门狗：本协程一被取消就掐掉 socket。
            //
            // ⚠️ 只能用这个写法。`Job.invokeOnCompletion(onCancelling = true)` 是
            // `@InternalCoroutinesApi`（Kotlin 源码里明写「Shouldn't be used by anyone」），
            // 而阻塞中的 `read()` 对协程取消一无所知 —— 只有 `call.cancel()` 能让它立刻抛。
            // `awaitCancellation()` 是可取消的挂起点，父协程一取消它就立刻抛，
            // `finally` 于是当场跑；`UNDISPATCHED` 保证协程体同步跑到挂起点，没有启动竞态。
            val watchdog = launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    awaitCancellation()
                } finally {
                    call.cancel()
                }
            }

            try {
                val response = call.execute()
                response.use {
                    if (!it.isSuccessful) throw UpdateException(httpMessage(it.code))
                    val total = it.body.contentLength()
                    it.body.byteStream().use { input ->
                        target.outputStream().use { output ->
                            val buffer = ByteArray(64 * 1024)
                            var written = 0L
                            while (true) {
                                // 每 64KB 一个协作式取消点，覆盖数据正常流动的那一段
                                currentCoroutineContext().ensureActive()
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                written += read
                                if (total > 0) onProgress((written.toFloat() / total).coerceIn(0f, 1f))
                            }
                        }
                    }
                }
            } catch (e: IOException) {
                // `call.cancel()` 掐掉 socket 抛出来的 `IOException` 是「取消」不是「失败」。
                //
                // ⚠️ 这个 catch 必须罩住**整个** body：真正常见的阻塞点在读 body 的时候，
                // 只罩 `execute()` 的话取消会以一条裸 `SocketException: Socket closed`
                // 冒出去，调用方那边就成了「下载失败」。
                currentCoroutineContext().ensureActive()
                throw UpdateException("下载中断：${e.message ?: e.javaClass.simpleName}", e)
            } finally {
                watchdog.cancel()
            }
        }
    }
}

private fun GithubRelease.intermediateNote(localVersion: String, latestVersion: String): ReleaseNote? {
    val tag = tag_name.trim()
    if (draft || prerelease || !stableTag.matches(tag)) return null
    val version = tag.removePrefix("v").removePrefix("V")
    if (!isNewerVersion(localVersion, version) || !isNewerVersion(version, latestVersion)) return null
    return ReleaseNote(version, body.trim(), parsePublishedAt(published_at))
}

/**
 * 状态码 → 给用户看的一句话。
 *
 * ⚠️ 内容里**不要带 `code=` 或异常类名**（同 `.claude/rules/ui-design.md` 第七节
 * 那两层表述的约定）。403 和 429 合并：对用户来说是同一件事（被限流了，等一会儿）。
 */
private fun httpMessage(code: Int): String = when (code) {
    403, 429 -> "GitHub 暂时限制了请求，过一会儿再试"
    404 -> "这个仓库还没有发布过版本"
    else -> "GitHub 返回了意外状态（$code）"
}

/**
 * 响应 → 领域对象。**纯函数**，所以能在 JVM 单测里钉住挑 asset 的规则。
 *
 * ⚠️ **没有 `.apk` asset 时 [ReleaseInfo.apkUrl] 必须是 `null`**，不能退而求其次
 * 拿别的文件的地址 —— 那会让「更新」按钮去下一个不是安装包的东西。
 */
fun GithubRelease.toReleaseInfo(): ReleaseInfo {
    val version = tag_name.trim().removePrefix("v").removePrefix("V").ifBlank { name.trim() }
    val apk = assets.firstOrNull {
        it.name.endsWith(".apk", ignoreCase = true) && it.browser_download_url.isNotBlank()
    }
    return ReleaseInfo(
        version = version,
        notes = body.trim(),
        // 兜底到仓库页：GitHub 少给字段时，用户至少还能自己找过去
        htmlUrl = html_url.ifBlank { REPO_URL },
        publishedAt = parsePublishedAt(published_at),
        apkUrl = apk?.browser_download_url,
        apkName = apk?.name,
        apkSize = apk?.size ?: 0L,
    )
}

/**
 * `2026-09-21T12:34:56Z` → epoch millis。**读不出来返回 0**（弹层据此不画日期），
 * 不能让一个格式变动把整次检查打挂。
 */
private fun parsePublishedAt(raw: String): Long =
    runCatching { Instant.parse(raw).toEpochMilli() }
        .recoverCatching { OffsetDateTime.parse(raw).toInstant().toEpochMilli() }
        .getOrDefault(0L)
