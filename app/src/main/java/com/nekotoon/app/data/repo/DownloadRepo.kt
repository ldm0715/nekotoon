package com.nekotoon.app.data.repo

import android.util.Log
import com.nekotoon.app.data.db.DownloadDao
import com.nekotoon.app.data.db.ActiveRow
import com.nekotoon.app.data.db.DoneRow
import com.nekotoon.app.data.db.DownloadEntity
import com.nekotoon.app.data.db.QueueRow
import com.nekotoon.app.data.db.DownloadStatus
import com.nekotoon.app.data.download.AlbumScan
import com.nekotoon.app.data.download.DownloadStore
import com.nekotoon.app.data.net.ImageHostMapper
import com.nekotoon.app.data.net.RetryBackoff
import java.io.IOException
import java.io.OutputStream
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
    val pageKeys: List<String> = emptyList(),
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
 * ## 布局与落盘纪律都不在这里
 *
 * 这一层只管「下什么、下了多少、状态怎么流转」。**内容存在哪儿、文件叫什么名字、
 * 怎么保证写得原子**，全部归 [DownloadStore] —— 见 [PrivateStore]（默认，应用私有目录）
 * 和 `TreeStore`（用户在设置里自选的 SAF 文件夹）。
 *
 * ```
 * {root}/{aid}/
 * ├── meta.json
 * ├── page_00000.img
 * └── ...
 * ```
 *
 * ## 为什么没有 `download_pages` 表
 *
 * 「这一页下没下」用一次目录列举就能确定，495 行/本的表不换来任何能力。
 * 而且**磁盘才是唯一事实来源**：DB 和文件不同步时表会撒谎，文件不会。
 */
class DownloadRepo(
    private val dao: DownloadDao,
    private val client: OkHttpClient,
    private val json: Json,
    /**
     * 内容存哪儿。
     *
     * ⚠️ 是**每次现取**的 lambda，不是构造时定死的值 —— 用户在设置里改完下载目录、
     * 迁移跑完之后，这个 repo 不重启也得换过去。
     */
    private val store: () -> DownloadStore,
    /**
     * 把 Coil 图片磁盘缓存里 [key] 的字节写进 [dest]，返回写入字节数；未命中返回 0。
     *
     * 做成注入的函数而不是直接依赖 Coil，是为了让 [DownloadRepo] 保持可单测
     * （`DownloadRepoTest` 不碰 ImageLoader）。真实实现见 `AppContainer`。
     *
     * ⚠️ 目标从 `File` 变成了 `OutputStream`（SAF 下写的是 `content://`）。
     * 实现方**必须自己把 okio 那层缓冲刷到底**：[PageSink.commit] 关的是我们给的流，
     * `OutputStream.close()` 不会 flush 外面套的缓冲，最后几 KB 会静默丢掉。
     */
    private val copyFromImageCache: (key: String, dest: OutputStream) -> Long = { _, _ -> 0L },
    private val now: () -> Long = System::currentTimeMillis,
    private val removeColors: suspend (Long) -> Unit = {},
) {

    // ---- 元数据 ----

    private fun decodeMeta(raw: String, aid: Long): DownloadMeta? =
        runCatching { json.decodeFromString<DownloadMeta>(raw) }
            .onFailure { Log.w(TAG, "meta.json 解析失败 aid=$aid：${it.message}") }
            .getOrNull()

    suspend fun readMeta(aid: Long): DownloadMeta? =
        store().scan(aid).metaJson?.let { decodeMeta(it, aid) }

    private suspend fun writeMeta(meta: DownloadMeta) {
        runCatching { store().writeMeta(meta.aid, json.encodeToString(meta)) }
            .onFailure { Log.w(TAG, "meta.json 写入失败 aid=${meta.aid}：${it.message}") }
    }

    // ---- 磁盘状态 ----
    //
    // 全部由 [DownloadStore.scan] 的**一次目录列举**派生。
    //
    // 原来这几个方法各扫一遍目录：`localPageCount` 一次、`localBytes` 一次、
    // `overlayLocal` 每页两次系统调用、阅读器 `load()` 里 `localPagesOrNull` +
    // `overlayLocal` 又各一次。私有目录下那是几倍的 `stat`；SAF 下每一次都是
    // 一次 ContentProvider 往返，拆开写等于把代价乘以方法数。
    //
    // ⚠️ 这几个方法全是 `suspend`，不是装饰：SAF 的调用落在主线程上就是 ANR。
    // 调用方原本就都在 suspend 上下文里（`withContext(IO)` / `viewModelScope.launch`），
    // 加 `suspend` 没有改任何一个调用方的签名。
    //
    // ⚠️ 但 `suspend` 顺手引入了一个新坑：调用点里 `runCatching { … }.getOrNull()`
    // 会把协程取消抛出的 `CancellationException` 一起吞掉 —— 见 `ReaderViewModel.load()`。

    suspend fun localPageCount(aid: Long): Int = store().scan(aid).pageCount

    suspend fun localBytes(aid: Long): Long = store().scan(aid).bytes

    /** 完整 = 有 meta 且页数达标。等价于 [pagesFromScan] 给了非 null。 */
    suspend fun isComplete(aid: Long): Boolean = pagesFromScan(aid, store().scan(aid)) != null

    /**
     * 本地完整的话，直接构造出整本的页列表 —— **离线阅读走这条，一个网络请求都不发**。
     *
     * 不完整返回 `null`，让调用方走网络（并可以用 [overlayLocal] 贴上已下好的部分）。
     */
    suspend fun localPagesOrNull(aid: Long): List<ReaderPage>? = pagesFromScan(aid, store().scan(aid))

    /**
     * 详情页预览用：先扫一次磁盘，本地完整就直接返回本地页（不触发远程请求），
     * 否则惰性调用 [fetchRemote] 再把已下好的页贴上去。
     */
    suspend fun localFirstPages(
        aid: Long,
        fetchRemote: suspend () -> List<ReaderPage>,
    ): List<ReaderPage> {
        val scan = store().scan(aid)
        return pagesFromScan(aid, scan) ?: overlayFromScan(fetchRemote(), scan)
    }

    /** 给网络页列表逐页贴上已有的本地文件（下了一部分时也有用）。 */
    suspend fun overlayLocal(aid: Long, pages: List<ReaderPage>): List<ReaderPage> =
        overlayFromScan(pages, store().scan(aid))

    internal fun pagesFromScan(aid: Long, scan: AlbumScan): List<ReaderPage>? {
        val meta = scan.metaJson?.let { decodeMeta(it, aid) } ?: return null
        if (meta.pageCount <= 0 || scan.pageCount < meta.pageCount) return null
        return (0 until meta.pageCount).map { index ->
            val dim = meta.dims.getOrNull(index)
            ReaderPage(
                index = index,
                // 本地可用，这两个字段用不到，留空串 —— 离线时根本不发远程请求
                url = "",
                lowQualityUrl = null,
                width = dim?.getOrNull(0) ?: 0,
                height = dim?.getOrNull(1) ?: 0,
                // model 是 `File`（私有目录）还是 `Uri`（SAF），由 store 决定，这里原样透传
                localModel = scan.pages[index],
                pageKey = meta.pageKeys.getOrNull(index).orEmpty(),
            )
        }
    }

    internal fun overlayFromScan(pages: List<ReaderPage>, scan: AlbumScan): List<ReaderPage> = pages.map { page ->
        val model = scan.pages[page.index]
        if (model != null) page.copy(localModel = model) else page
    }

    /** 删除整本。**不可逆** —— 调用方必须先做二次确认。 */
    suspend fun deleteLocal(aid: Long) {
        store().deleteAlbum(aid)
        removeColors(aid)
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

    private suspend fun tryDownload(url: String, aid: Long, index: Int): PageResult {
        // ① 先查 Coil 的图片磁盘缓存 —— 在线读过的页不该再下一遍。
        //    官方 `doPage` 也是先 `getCachePathAsync(imgCacheKey(url))`，命中就复用本地文件。
        //    key 与读图共用（ImageHostMapper.cacheKey），所以「读过的书再下载」几乎零请求。
        //
        // ⚠️ 缓存没命中时要另开一个 sink，不能复用这一个：`copyFromImageCache` 是复制到
        // 一半才抛的，流里可能已经躺了半截字节，接着往里写会拼出一个坏文件。
        // 私有目录下这只是一次 delete + 重建，SAF 下多两次 IPC —— 认了。
        val fromCache = runCatching {
            val sink = store().openSink(aid, index) ?: return@runCatching 0L
            val bytes = copyFromImageCache(ImageHostMapper.cacheKey(url), sink.output)
            if (bytes > 0L && sink.commit()) {
                bytes
            } else {
                sink.abort()
                0L
            }
        }.getOrDefault(0L)
        if (fromCache > 0L) {
            Log.d(TAG, "第 $index 页命中图片缓存，跳过下载（$fromCache 字节）")
            return PageResult.Ok(fromCache)
        }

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

                // `null` = 连临时文件都建不出来（目录建不了 / 文件夹被拔掉了）
                val sink = store().openSink(aid, index) ?: return PageResult.Fatal("创建目录失败")
                val bytes = try {
                    // ⚠️ 这里**不关** `sink.output` —— 关流和改名都是 commit / abort 的事。
                    // 自己 `use` 掉的话，SAF 下改名会在流还开着的时候去动它。
                    response.body.byteStream().use { input -> input.copyTo(sink.output) }
                } catch (e: Exception) {
                    sink.abort()
                    throw e
                }
                if (bytes <= 0L) {
                    sink.abort()
                    return PageResult.Retryable("下到 0 字节")
                }
                // 先写 .part 再改名：中断时不会留下一个「看起来下好了」的半截文件
                if (!sink.commit()) return PageResult.Fatal("落盘失败")
                PageResult.Ok(bytes)
            }
        } catch (e: IOException) {
            PageResult.Retryable(e.message ?: "网络异常")
        } catch (e: Exception) {
            PageResult.Fatal(e.message ?: "未知错误")
        }
    }

    suspend fun writeMetaFor(aid: Long, title: String, cover: String, pageCount: Int, pages: List<ReaderPage>) {
        writeMeta(
            DownloadMeta(
                aid = aid,
                title = title,
                cover = cover,
                pageCount = pageCount,
                dims = pages.map { listOf(it.width, it.height) },
                pageKeys = pages.map { it.pageKey.ifBlank { aiPageKey(it.url) } },
                finishedAt = now(),
            ),
        )
    }

    /** 清理上次中断留下的临时文件残留（含被静默改名的 ` (n)` 变体）。 */
    suspend fun cleanPartials(aid: Long) = store().cleanPartials(aid)

    // ---- DB 状态 ----
    //
    // 状态语义见 `DownloadStatus`。一句话版本：
    // **「在队列里」是 PAUSED，「已开始等调度」才是 QUEUED** —— 加入队列不等于开跑。

    /**
     * 列一次这本来在磁盘上的全部内容。
     *
     * 给「一次列举就够」的调用方用（`DownloadWorker` 的续传判断、迁移）。
     * 逐个问 [localPageCount] / [localBytes] / 某一页在不在，等于把目录列举的代价
     * 乘以问的次数 —— SAF 下每一次都是一趟 ContentProvider。
     */
    suspend fun scan(aid: Long): AlbumScan = store().scan(aid)

    fun observe(aid: Long): Flow<DownloadEntity?> = dao.observe(aid)

    /** 下载页的队列：所有还没下完的。下完会自己从这里消失，去书架「已缓存」。 */
    fun observeQueue(): Flow<List<QueueRow>> = dao.observeQueue()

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

    /**
     * 通知栏用：当前这一本（正在跑，或紧接着要跑的那一本）。队列空 → `null`。
     *
     * ⚠️ `distinctUntilChanged()` 与 [observeDoneIds] 同一条理由、同样的强度：
     * `downloads` 表的**任何**一次写入都会让这条查询重跑，而绝大多数时候投影出来的值
     * 一个字都没变。不挡掉的话，别人写一行也会让通知栏重发一次。
     */
    fun observeActive(): Flow<ActiveRow?> = dao.observeActive().distinctUntilChanged()

    /** 通知栏副标题用：队列条数。`distinctUntilChanged()` 的理由同 [observeActive]。 */
    fun observeQueueCount(): Flow<Int> = dao.observeQueueCount().distinctUntilChanged()

    suspend fun get(aid: Long): DownloadEntity? = dao.get(aid)

    /** 某个合集已有的下载行，章节目录标状态用。 */
    fun observeSeries(sid: Long): Flow<List<DownloadEntity>> = dao.observeSeries(sid)

    suspend fun seriesOnce(sid: Long): List<DownloadEntity> = dao.seriesOnce(sid)

    suspend fun queued(): List<DownloadEntity> = dao.queued()

    /**
     * 加入下载队列。
     *
     * **只写 DB，一个 WorkManager 调用都没有** —— 用户要自己去下载页点「开始」。
     * 对已下载（`DONE`）或正在跑的条目是 no-op，由 DAO 那边的条件 UPDATE 保证。
     *
     * `localPageCount` 是磁盘扫描，所以整段必须待在 IO 上。
     */
    suspend fun addToQueue(
        aid: Long,
        title: String,
        cover: String,
        pageCount: Int,
        seriesId: Long? = null,
        chapterIdx: Int = 0,
    ) =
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
                    seriesId = seriesId,
                    chapterIdx = chapterIdx,
                ),
                at = at,
            )
        }

    /** 单本开始。返回 `false` = 它是 `DONE`，没动。 */
    suspend fun startFromQueue(aid: Long): Boolean =
        withContext(Dispatchers.IO) { dao.markQueuedById(aid, now()) > 0 }

    /**
     * 按**下载页从上到下**的顺序批量开始（全部开始 / 多选开始）。
     *
     * 时间戳按这个顺序倒着写，[dao.queued] 又按 `updatedAt DESC` 取，
     * 于是调度顺序与列表顺序一致。整段是一个 Room 事务，UI 不会看到「开始了一半」的中间态。
     */
    suspend fun startInOrder(aids: List<Long>) = withContext(Dispatchers.IO) {
        dao.markQueuedInOrder(aids, now())
    }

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