package com.wnacgreader.app.data.repo

import android.util.Log
import com.wnacgreader.app.data.db.DownloadDao
import com.wnacgreader.app.data.db.DoneRow
import com.wnacgreader.app.data.db.DownloadEntity
import com.wnacgreader.app.data.db.DownloadStatus
import com.wnacgreader.app.data.net.ImageHostMapper
import com.wnacgreader.app.data.net.RetryBackoff
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

/** 下载一本书时每页宽高。离线阅读靠它预分配占位，避免布局跳动。 */
@Serializable
data class DownloadMeta(
    val aid: Long,
    val title: String,
    /** 原始 `*.wnacg.download` URL（**不是**换过域名的） */
    val cover: String,
    val pageCount: Int,
    /** `[[w, h], ...]` */
    val dims: List<List<Int>> = emptyList(),
    val finishedAt: Long = 0,
)

/** 单页下载的结果。区分「签名过期」和「网络抖动」是重试策略的关键。 */
sealed interface PageResult {
    /** 成功，返回写入的字节数 */
    data class Ok(val bytes: Long) : PageResult

    /** 403。**说明 `verify` 签名过期了**，重拉 `act=pages` 才有用，原地重试没用。 */
    data object Forbidden : PageResult

    /** 稍后重试可能成功：404、5xx、超时、连接失败 */
    data class Retryable(val message: String) : PageResult

    /** 重试没意义：比如 200 但返回的是一张 HTML 错误页 */
    data class Fatal(val message: String) : PageResult
}

/**
 * 下载的存储与取数。
 *
 * ## 布局
 *
 * ```
 * filesDir/downloads/{aid}/
 * ├── meta.json
 * ├── page_00000.img
 * └── ...
 * ```
 *
 * - 文件名用**数组下标**，固定 5 位十进制 —— 页号位数不固定（`0001.webp` vs `001.webp`），
 *   绝不能用 URL 里的页号；固定宽度还让字典序等于下标序，方便肉眼排查。
 * - 后缀固定 `.img`：Coil 用 `BitmapFactory` 按内容嗅探格式、不看扩展名，
 *   固定后缀能避免「同一页重下后扩展名变了」产生孤儿文件。
 *
 * ## 为什么没有 `download_pages` 表
 *
 * 「这一页下没下」用 `File.exists() && length() > 0` 就能确定，495 行/本的表不换来任何能力。
 * 而且**磁盘才是唯一事实来源**：DB 和文件不同步时表会撒谎，文件不会。
 */
class DownloadRepo(
    private val dao: DownloadDao,
    private val client: OkHttpClient,
    private val json: Json,
    private val filesDir: File,
    /**
     * 把 Coil 图片磁盘缓存里 [key] 的字节写进 [dest]，返回写入字节数；未命中返回 0。
     *
     * 做成注入的函数而不是直接依赖 Coil，是为了让 [DownloadRepo] 保持可单测
     * （`DownloadRepoTest` 不碰 ImageLoader）。真实实现见 `AppContainer`。
     */
    private val copyFromImageCache: (key: String, dest: File) -> Long = { _, _ -> 0L },
    private val now: () -> Long = System::currentTimeMillis,
) {

    private val root: File get() = File(filesDir, DIR_NAME)

    fun localDir(aid: Long): File = File(root, aid.toString())

    /** ⚠️ 用**数组下标**，不是从 URL 抠出来的页号。 */
    fun pageFile(aid: Long, index: Int): File =
        File(localDir(aid), "page_%05d.img".format(index))

    private fun partFile(aid: Long, index: Int): File =
        File(localDir(aid), "page_%05d.part".format(index))

    // ---- 元数据 ----

    private fun metaFile(aid: Long): File = File(localDir(aid), META_NAME)

    fun readMeta(aid: Long): DownloadMeta? {
        val file = metaFile(aid)
        if (!file.isFile) return null
        return runCatching { json.decodeFromString<DownloadMeta>(file.readText()) }
            .onFailure { Log.w(TAG, "meta.json 读取失败 aid=$aid：${it.message}") }
            .getOrNull()
    }

    private fun writeMeta(meta: DownloadMeta) {
        val dir = localDir(meta.aid)
        if (!dir.isDirectory && !dir.mkdirs()) {
            Log.w(TAG, "创建目录失败：$dir")
            return
        }
        runCatching { metaFile(meta.aid).writeText(json.encodeToString(meta)) }
            .onFailure { Log.w(TAG, "meta.json 写入失败 aid=${meta.aid}：${it.message}") }
    }

    // ---- 磁盘状态 ----

    /**
     * 磁盘上已有的**非空**页文件数。这是唯一权威的「下了多少」——
     * DB 会撒谎（清缓存 / 备份恢复 / 写入中断），文件不会，见 `DownloadEntity` 的 KDoc。
     *
     * ## ⚠️ 用 `FilenameFilter`（两参 lambda），**不要用 `FileFilter`（单参）**
     *
     * 两个重载长得几乎一样，代价差一倍：
     *
     * | 重载 | 过滤器拿到什么 | 每个条目的 `stat` 次数 |
     * |---|---|---|
     * | `listFiles { f -> … }` = `FileFilter` | `File` | `isFile` 1 次 + `length()` 1 次 |
     * | `listFiles { _, name -> … }` = `FilenameFilter` | 目录 + 名字**字符串** | **0 次** |
     *
     * 原来是 `FileFilter`，在过滤器里就调了 `isFile` 和 `length()` —— 于是
     * **目录下每一个条目**（含 `meta.json`、`.part`、其它杂文件）都要吃两次 `stat`。
     * 一本 495 页的书约 990 次；dentry 缓存冷的时候（也就是**第一次**打开这本）
     * 能拖到秒级，而这个函数正压在阅读器 `ready` 门禁的关键路径上
     * （[localPagesOrNull] → `ReaderViewModel.load()`），表现就是
     * 「第一次进阅读器要等一会儿才有东西可滑，第二次就快了」。
     *
     * 现在按名字先筛（0 次 `stat`），只有活下来的 `page_*.img` 才 `length()` 一次。
     *
     * ⚠️ **`length() > 0` 不能省** —— `DownloadRepoTest` 有一条用例钉住了
     * 「0 字节 = 没下完，不算数」。写入路径（[tryDownload]）确实是先写 `.part`
     * 再 `renameTo`、且 `bytes <= 0` 时删掉不改名，按理产不出 0 字节的 `.img`；
     * 但这条检查防的是**写入路径之外**的来源（备份恢复、外部工具、用户手动塞文件），
     * 那正是「磁盘才是唯一事实来源」这条原则要覆盖的情形。
     *
     * ⚠️ 不再显式判 `isDirectory`：`listFiles` 对非目录本来就返回 `null`，
     * 那句话纯粹是多一次 `stat`。
     */
    fun localPageCount(aid: Long): Int {
        val candidates = localDir(aid).listFiles { _, name ->
            name.startsWith(PAGE_PREFIX) && name.endsWith(PAGE_SUFFIX)
        } ?: return 0
        return candidates.count { it.length() > 0 }
    }

    /**
     * 整本占用的字节数。
     *
     * 这里**确实需要**逐个 `length()`（要的就是大小），所以保留 `listFiles()`。
     * 它只给下载页显示占用用，不在阅读器的加载路径上 —— 同 [localPageCount] 那段权衡。
     */
    fun localBytes(aid: Long): Long {
        val dir = localDir(aid)
        if (!dir.isDirectory) return 0
        return dir.listFiles()?.sumOf { if (it.isFile) it.length() else 0L } ?: 0L
    }

    /** 完整 = 有 meta.json 且非空页文件数 ≥ meta 里记的页数。 */
    fun isComplete(aid: Long): Boolean {
        val meta = readMeta(aid) ?: return false
        return localPageCount(aid) >= meta.pageCount
    }

    /**
     * 本地完整的话，直接构造出整本的页列表 —— **离线阅读走这条，一个网络请求都不发**。
     *
     * 不完整返回 `null`，让调用方走网络（并可以用 [overlayLocal] 贴上已下好的部分）。
     */
    fun localPagesOrNull(aid: Long): List<ReaderPage>? {
        val meta = readMeta(aid) ?: return null
        if (meta.pageCount <= 0 || localPageCount(aid) < meta.pageCount) return null
        return (0 until meta.pageCount).map { index ->
            val dim = meta.dims.getOrNull(index)
            ReaderPage(
                index = index,
                // 本地可用，这两个字段用不到，留空串 —— 离线时根本不发远程请求
                url = "",
                lowQualityUrl = null,
                width = dim?.getOrNull(0) ?: 0,
                height = dim?.getOrNull(1) ?: 0,
                localFile = pageFile(aid, index),
            )
        }
    }

    /** 给网络页列表逐页贴上已有的本地文件（下了一部分时也有用）。 */
    fun overlayLocal(aid: Long, pages: List<ReaderPage>): List<ReaderPage> = pages.map { page ->
        val file = pageFile(aid, page.index)
        if (file.isFile && file.length() > 0) page.copy(localFile = file) else page
    }

    /** 删除整本。**不可逆** —— 调用方必须先做二次确认。 */
    suspend fun deleteLocal(aid: Long) = withContext(Dispatchers.IO) {
        val dir = localDir(aid)
        val removed = dir.deleteRecursively()
        if (!removed) Log.w(TAG, "删除目录失败：$dir")
        dao.delete(aid)
    }

    /**
     * 批量删除。逐条走 [deleteLocal] —— 那条路径（删目录 + 删行）已经有单测覆盖，
     * 另写一条 `DELETE ... IN (...)` 就等于多一份要维护的删除语义。
     *
     * 一条失败不影响后面的（`deleteLocal` 内部对目录删除失败只记日志）。
     */
    suspend fun deleteLocalMany(aids: List<Long>) {
        aids.forEach { deleteLocal(it) }
    }

    // ---- 网络取页 ----

    /**
     * 下载单页。
     *
     * ## 不换图片域名
     *
     * 2026-09-18 删掉了「失败就换下一个图片域名」的候选链。**全 App 只有一个
     * 全局图片域名**（设置页选的那个），调用方传进来的 [url] 已经是定死的那一个。
     * 选哪个域名是用户的决定 —— 和之前删掉「自动换线路」是同一条原则。
     *
     * ## 失败按官方公式退避重试同一条 URL
     *
     * `min(30000, 2000 × 2^min(attempt-1,4))`，即 2/4/8/16/30s，
     * 来自官方 `doPage` 的逐页 `{attempt, until}`。
     *
     * 以前这里是**无间隔的 `for` 循环**换域名，而 `ThrottleInterceptor` 的同域间隔是
     * **按 host 记**的、每个候选都是不同 host —— 等于 6 个域名背靠背打出去，
     * 一个失败页就是一次 6 连发。
     *
     * ⚠️ 403 **不重试** —— 那是 `verify` 签名过期，重试多少次都一样，
     * 只能重拉 `act=pages`。区分这两件事是重试策略的核心。
     */
    suspend fun fetchPage(
        url: String,
        aid: Long,
        index: Int,
    ): PageResult = withContext(Dispatchers.IO) {
        var lastRetryable: PageResult.Retryable? = null
        for (attempt in 0 until MAX_PAGE_ATTEMPTS) {
            if (attempt > 0) delay(RetryBackoff.delayMillis(attempt))
            when (val result = tryDownload(url, aid, index)) {
                is PageResult.Ok -> return@withContext result
                PageResult.Forbidden -> return@withContext PageResult.Forbidden
                is PageResult.Fatal -> return@withContext result
                is PageResult.Retryable -> {
                    lastRetryable = result
                    Log.d(
                        TAG,
                        "第 $index 页第 ${attempt + 1} 次失败，${RetryBackoff.delayMillis(attempt + 1)}ms 后重试：${result.message}",
                    )
                }
            }
        }
        lastRetryable ?: PageResult.Retryable("第 $index 页重试次数用尽")
    }

    private fun tryDownload(url: String, aid: Long, index: Int): PageResult {
        val dir = localDir(aid)
        if (!dir.isDirectory && !dir.mkdirs()) return PageResult.Fatal("创建目录失败")

        val part = partFile(aid, index)
        val target = pageFile(aid, index)

        // ① 先查 Coil 的图片磁盘缓存 —— 在线读过的页不该再下一遍。
        //    官方 `doPage` 也是先 `getCachePathAsync(imgCacheKey(url))`，命中就复用本地文件。
        //    key 与读图共用（ImageHostMapper.cacheKey），所以「读过的书再下载」几乎零请求。
        part.delete() // 复制要求目标不存在
        val cachedBytes = runCatching {
            copyFromImageCache(ImageHostMapper.cacheKey(url), part)
        }.getOrDefault(0L)
        if (cachedBytes > 0L && part.renameTo(target)) {
            Log.d(TAG, "第 $index 页命中图片缓存，跳过下载（$cachedBytes 字节）")
            return PageResult.Ok(cachedBytes)
        }
        part.delete()

        return try {
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (response.code == 403) return PageResult.Forbidden
                if (!response.isSuccessful) {
                    return PageResult.Retryable("HTTP ${response.code}")
                }

                // 200 但给了个 HTML 页面 —— 是错误页，重试多少次都一样
                val contentType = response.body.contentType()?.toString().orEmpty()
                if (contentType.contains("text/html")) {
                    return PageResult.Fatal("服务端返回了错误页（$contentType）")
                }

                val bytes = response.body.byteStream().use { input ->
                    part.outputStream().use { output -> input.copyTo(output) }
                }
                if (bytes <= 0L) {
                    part.delete()
                    return PageResult.Retryable("下到 0 字节")
                }
                // 先写 .part 再改名：中断时不会留下一个「看起来下好了」的半截文件
                if (!part.renameTo(target)) {
                    part.delete()
                    return PageResult.Fatal("重命名失败")
                }
                PageResult.Ok(bytes)
            }
        } catch (e: IOException) {
            part.delete()
            PageResult.Retryable(e.message ?: "网络异常")
        } catch (e: Exception) {
            part.delete()
            PageResult.Fatal(e.message ?: "未知错误")
        }
    }

    fun writeMetaFor(aid: Long, title: String, cover: String, pageCount: Int, pages: List<ReaderPage>) {
        writeMeta(
            DownloadMeta(
                aid = aid,
                title = title,
                cover = cover,
                pageCount = pageCount,
                dims = pages.map { listOf(it.width, it.height) },
                finishedAt = now(),
            ),
        )
    }

    /** 清理上次中断留下的 `.part` 残留。 */
    fun cleanPartials(aid: Long) {
        localDir(aid).listFiles { f -> f.name.endsWith(".part") }?.forEach { it.delete() }
    }

    // ---- DB 状态 ----
    //
    // 状态语义见 `DownloadStatus`。一句话版本：
    // **「在队列里」是 PAUSED，「已开始等调度」才是 QUEUED** —— 加入队列不等于开跑。

    fun observe(aid: Long): Flow<DownloadEntity?> = dao.observe(aid)

    /** 下载页的队列：所有还没下完的。下完会自己从这里消失，去书架「已缓存」。 */
    fun observeQueue(): Flow<List<DownloadEntity>> = dao.observeQueue()

    /** 书架「已缓存」tab 用。带阅读进度（`DoneRow`），没读过的 `progress` 是 null。 */
    fun observeDone(): Flow<List<DoneRow>> = dao.observeDone()

    /**
     * 全部下完的 aid，给列表页的封面角标做命中判断。
     *
     * ⚠️ `distinctUntilChanged()` 在这条上是**必需的，不是优化**：
     * `downloads` 表每下完一页就写一次 `doneCount`，Room 也就每页推一版新 `List`，
     * 而映射出来的 `Set` 从头到尾没变过。不挡掉的话，一本 495 页的书在整个下载过程中
     * 会让所有列表卡片的角标跟着重组 495 次。
     */
    fun observeDoneIds(): Flow<Set<Long>> =
        dao.observeDoneIds().map { it.toSet() }.distinctUntilChanged()

    /**
     * 还没下完的 aid，给列表页封面角标的「加入队列」那一档做命中判断。
     *
     * 与 [observeDoneIds] 互补互斥（`DONE` vs 非 `DONE`）。两者**共用封面右上角
     * 同一个位置**，所以这里也不能靠缩小 status 范围来「优化」——
     * 那会让 `RUNNING` / `PAUSED` / `FAILED` 的书两个角标都没有。
     *
     * ⚠️ `distinctUntilChanged()` 的理由同 [observeDoneIds]：每下完一页就写一次
     * `doneCount`，不挡掉的话整个下载过程会让所有卡片的角标反复重组。
     */
    fun observeQueuedIds(): Flow<Set<Long>> =
        dao.observeQueuedIds().map { it.toSet() }.distinctUntilChanged()

    suspend fun get(aid: Long): DownloadEntity? = dao.get(aid)

    suspend fun queued(): List<DownloadEntity> = dao.queued()

    /**
     * 加入下载队列。
     *
     * **只写 DB，一个 WorkManager 调用都没有** —— 用户要自己去下载页点「开始」。
     * 对已下载（`DONE`）或正在跑的条目是 no-op，由 DAO 那边的条件 UPDATE 保证。
     *
     * `localPageCount` 是磁盘扫描，所以整段必须待在 IO 上。
     */
    suspend fun addToQueue(aid: Long, title: String, cover: String, pageCount: Int) =
        withContext(Dispatchers.IO) {
            val at = now()
            dao.addToQueue(
                DownloadEntity(
                    aid = aid,
                    title = title,
                    cover = cover,
                    pageCount = pageCount,
                    doneCount = localPageCount(aid),
                    status = DownloadStatus.PAUSED,
                    updatedAt = at,
                ),
                at = at,
            )
        }

    /** 单本开始。返回 `false` = 它是 `DONE`，没动。 */
    suspend fun startFromQueue(aid: Long): Boolean =
        withContext(Dispatchers.IO) { dao.markQueuedById(aid, now()) > 0 }

    /** 全部开始。`FAILED` 也会被重开 —— 页数变化那类会立刻再失败一次，由用户决定。 */
    suspend fun startAllPending() = withContext(Dispatchers.IO) { dao.requeueAllPending(now()) }

    /**
     * 全部暂停。返回被影响的 aid，调用方拿它逐个 `cancelUniqueWork`。
     *
     * ⚠️ **先取名单再批量 UPDATE**。顺序反了 `activeAids()` 就是空集，
     * 正在跑的 Worker 拿不到取消信号（状态虽然被改成 PAUSED，协程还在写文件，
     * 最后照样 upsert 成 DONE）。
     */
    suspend fun pauseAllActive(): List<Long> = withContext(Dispatchers.IO) {
        val aids = dao.activeAids()
        dao.pauseAll(now())
        aids
    }

    suspend fun markRunning(aid: Long, pageCount: Int) {
        val existing = dao.get(aid)
        dao.upsert(
            (existing ?: DownloadEntity(aid, "", "", pageCount, 0, DownloadStatus.RUNNING)).copy(
                pageCount = pageCount,
                doneCount = localPageCount(aid),
                status = DownloadStatus.RUNNING,
                error = null,
                updatedAt = now(),
            ),
        )
    }

    suspend fun updateProgress(aid: Long, doneCount: Int, pageCount: Int) =
        dao.updateProgress(aid, doneCount, pageCount, localBytes(aid), now())

    suspend fun markDone(aid: Long, pageCount: Int) = dao.upsert(
        (dao.get(aid) ?: DownloadEntity(aid, "", "", pageCount, pageCount, DownloadStatus.DONE)).copy(
            doneCount = pageCount,
            status = DownloadStatus.DONE,
            error = null,
            bytes = localBytes(aid),
            updatedAt = now(),
        ),
    )

    suspend fun markFailed(aid: Long, message: String) = dao.upsert(
        (dao.get(aid) ?: DownloadEntity(aid, "", "", 0, 0, DownloadStatus.FAILED)).copy(
            status = DownloadStatus.FAILED,
            error = message,
            bytes = localBytes(aid),
            updatedAt = now(),
        ),
    )

    /** 用户点「暂停」。`QUEUED`（已交给 WorkManager 但还没轮到跑）也一起停。 */
    suspend fun markPaused(aid: Long) = dao.markPausedIfActive(aid, now())

    /**
     * Worker 被停掉时的状态归位。
     *
     * ⚠️ 和 [markPaused] 不是一回事：这条只写 `RUNNING`，因为归位是异步的，
     * 可能在用户刚点完「开始」之后才跑到。理由详见 `DownloadDao.markPausedIfRunning`。
     */
    suspend fun markPausedIfRunning(aid: Long) = dao.markPausedIfRunning(aid, now())

    /** Worker 退避重试前把「下载中」写回「排队中」，别让退避期谎报在跑。 */
    suspend fun markQueuedIfRunning(aid: Long) = dao.markQueuedIfRunning(aid, now())

    companion object {
        private const val TAG = "DownloadRepo"

        /**
         * 所有下载的根目录名（`filesDir` 下）。
         *
         * ⚠️ `internal` 而**不是** `private`：存储页要统计它占了多少，
         * 而它只能靠目录名去拼。两边各写一个 `"downloads"` 的话，改了一处
         * 存储页就会开始统计一个不存在的目录 —— 显示成 0 B，不报错。
         */
        internal const val DIR_NAME = "downloads"
        private const val META_NAME = "meta.json"
        private const val PAGE_PREFIX = "page_"
        private const val PAGE_SUFFIX = ".img"

        /**
         * 单页最多试几次（含首次）。
         *
         * 官方**没有上限**，退到 30 秒之后就一直重试。这里留一个上限，
         * 是为了让整本下载能及时把状态落到「失败」，交给用户决定 ——
         * 签名过期时原地重试永远不会成功。
         *
         * 取 4 与阅读器侧一致（见 `ReaderPageImage.MAX_ATTEMPTS` 的推导）。
         */
        private const val MAX_PAGE_ATTEMPTS = 4
    }
}