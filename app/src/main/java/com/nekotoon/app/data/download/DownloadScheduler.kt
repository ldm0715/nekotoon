package com.nekotoon.app.data.download

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.nekotoon.app.data.repo.DownloadRepo
import com.nekotoon.app.di.AppContainer
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Worker 的构造注入。不这样写的话 Worker 里只能 `(applicationContext as App).container`。 */
class AppWorkerFactory(private val container: AppContainer) : WorkerFactory() {
    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters,
    ): ListenableWorker? = when (workerClassName) {
        DownloadWorker::class.java.name -> DownloadWorker(appContext, workerParameters, container)
        // ⚠️ **漏掉这一条的症状是 `NoSuchMethodException` + 任务立刻 FAILED** ——
        // manifest 里移除了 `androidx.startup` 的 WorkManagerInitializer，回退到反射构造
        // Worker，而我们的 Worker 没有 `(Context, WorkerParameters)` 构造函数。
        // 这和 `docs/changes/phase-6-downloads-offline.md` 记的那个坑一模一样。
        DownloadMigrationWorker::class.java.name ->
            DownloadMigrationWorker(appContext, workerParameters, container)
        // 返回 null = 「不是我管的」，交给默认工厂
        else -> null
    }
}

/**
 * 下载队列的编排：加入 / 开始 / 暂停 / 移除，以及并发准入。
 *
 * ## 加入 ≠ 开始
 *
 * [addToQueue] 只写一行 DB 记录（状态 `PAUSED`），**一个 WorkManager 调用都没有**。
 * 真正开跑是用户到下载页点「开始」→ [start] → [pump]。所以「先攒一批再下」是成立的。
 *
 * ## 并发怎么控
 *
 * 每本书一个 unique work，WorkManager 默认会把它们全并发跑起来。这里在应用层加了
 * 一道准入：[pump] 只在 [MAX_CONCURRENT] 没占满时把 `QUEUED` 的条目交给 WorkManager，
 * 占了的记在 [inFlight]。Worker 跑完（或退避重试除外）会回调 [onWorkerFinished] 让位，
 * 让位后 [pump] 补上下一个。
 *
 * [MAX_CONCURRENT] 现在是 **1** —— 严格串行，一本下完才轮到下一本。见那个常量的说明。
 *
 * ⚠️ **[inFlight] 只是软上限，别把它当硬闸门。** 它是纯内存态，两条路径会瞬时超额：
 * 冷启动时它是空的（但 WorkManager 那边可能还有没跑完的），以及 Worker 交给
 * WorkManager 退避重试时坑位不放（怕并发超标反而放进来一本）。真正的硬闸门是
 * `HttpClients.DOWNLOAD_MAX_CONCURRENT` 那个信号量 —— 多跑一本也只是排在信号量上。
 *
 * ## 状态和 pump 的顺序
 *
 * [start] / [startAll] 里**写状态和 [pump] 必须在同一个协程里顺序执行**。拆成两条
 * `launch` 的话，`pump` 可能读到写之前的 DB，于是「已开始」的项永远没人给它入队 ——
 * **整条队列永久卡死**，且没有任何报错。
 *
 * ## 逻辑都在纯函数里
 *
 * 这是个 `object`，[inFlight] 这种可变状态在单测之间不隔离、也没有 reset 入口。
 * 所以能测的判断一律放 [pickToStart]，这里只做编排。
 */
object DownloadScheduler {

    private const val TAG_PREFIX = "download-"

    /**
     * 同时最多跑几本。**1 = 严格串行，一本下完才轮到下一本。**
     *
     * 这是产品语义，不是性能取舍：「队列」就该是一条一条过的，同时跑几本会让
     * 「排队中」这个状态变得没有意义 —— 用户看不出到底轮到谁了。
     *
     * ⚠️ 别和 `HttpClients.DOWNLOAD_MAX_CONCURRENT`（每个**请求**的 permit 上限）
     * 或官方 `dl_conc_v1`（同时几**页**）搞混，三个数含义不同。见 `docs/rate-limit.md` §6
     * 「下载那三行的来由」。
     */
    private const val MAX_CONCURRENT = 1

    /** 已交给 WorkManager、还没跑完的。见类注释里「软上限」那段。 */
    private val inFlight = mutableSetOf<Long>()

    /** [pump] 的临界区锁。见 [pump] 里的说明。 */
    private val gate = Mutex()

    /**
     * 下载闸门。**迁移期间关上**，迁移结束（无论成功失败）打开。
     *
     * ⚠️ 为什么必须是**内存态**而不是从 DB 推：`AppContainer` 在构造时就把闸关上
     * （只要读得到 pending），所以「冷启动 → `bootstrapDownloads()` 抢先入队」
     * 那个窗口是堵住的。等 Worker 真跑起来再关就晚了 —— 那时已经有一本在写文件了。
     *
     * ⚠️ 关的时候用户在下载页点「开始」仍然会写 `QUEUED`（DB 层面是成功的），
     * 只是 [pump] 不把它交给 WorkManager。**这正是想要的语义**：加入队列 ≠ 立刻下载，
     * 迁移结束后 [pump] 会自己把它们捞起来。
     */
    @Volatile
    private var gateClosed = false

    fun closeGate() {
        gateClosed = true
    }

    fun openGate() {
        gateClosed = false
    }

    /**
     * 加入下载队列。**只写 DB，不碰 WorkManager。**
     *
     * 对已下载或正在跑的条目是 no-op（由 DAO 的条件 UPDATE 保证），
     * 所以详情页那个开关反复点也不会把下好的书打回队列。
     */
    fun addToQueue(
        repo: DownloadRepo,
        scope: CoroutineScope,
        aid: Long,
        title: String,
        cover: String,
        pageCount: Int,
        seriesId: Long? = null,
        chapterIdx: Int = 0,
    ) {
        scope.launch {
            runCatching { repo.addToQueue(aid, title, cover, pageCount, seriesId, chapterIdx) }
        }
    }

    /** 单本开始。`DONE` 的会被 `startFromQueue` 挡住，不会重下。 */
    fun start(context: Context, repo: DownloadRepo, scope: CoroutineScope, aid: Long) {
        scope.launch {
            runCatching {
                // ⚠️ 顺序见类注释：写状态和 pump 不能拆成两条协程
                if (repo.startFromQueue(aid)) pump(context, repo)
            }
        }
    }

    /** 全部开始。`FAILED` 也会被重开 —— 页数变化那类会立刻再失败一次，交给用户判断。 */
    fun startAll(context: Context, repo: DownloadRepo, scope: CoroutineScope) {
        scope.launch {
            runCatching {
                repo.startAllPending()
                pump(context, repo)
            }
        }
    }

    /**
     * 批量开始指定的几本（下载页多选「加入下载队列」走这条）。
     *
     * 和 [startAll] 的区别是名单由调用方给 —— 用逐条 `startFromQueue` 而不是一条
     * 批量 UPDATE，因为待入队的可能只占全表一小撮，条件 UPDATE 会扫到全部。
     */
    fun startMany(context: Context, repo: DownloadRepo, scope: CoroutineScope, aids: List<Long>) {
        scope.launch {
            runCatching {
                // ⚠️ 顺序见类注释：写状态和 pump 不能拆成两条协程
                aids.forEach { repo.startFromQueue(it) }
                pump(context, repo)
            }
        }
    }

    /**
     * 单本暂停。⚠️ **先写状态再 cancel**，顺序不能反：Worker 被停掉时会读 DB
     * 决定要不要写 `PAUSED`，反过来会把刚写的状态覆盖掉。
     */
    fun pause(context: Context, repo: DownloadRepo, scope: CoroutineScope, aid: Long) {
        scope.launch {
            runCatching { repo.markPaused(aid) }
            cancelAndAwait(context, aid)
            releaseSlot(aid)
            pump(context, repo)
        }
    }

    /** 全部暂停。名单由 `repo.pauseAllActive()` 在批量 UPDATE **之前**取好。 */
    fun pauseAll(context: Context, repo: DownloadRepo, scope: CoroutineScope) {
        scope.launch {
            runCatching {
                val affected = repo.pauseAllActive()
                affected.forEach { cancelAndAwait(context, it) }
                affected.forEach { releaseSlot(it) }
            }
            pump(context, repo)
        }
    }

    /**
     * 移除并删除。**不可逆 —— 调用方必须先弹 `AlertDialog` 二次确认。**
     *
     * ⚠️ 必须先取消再删。Worker 还在循环里的时候删，它下一张图会 `mkdirs()`
     * 把目录重建出来；而走到最后那步 `markDone` 是 **upsert**，会让整行复活成
     * 一本「已完成」的书 —— 文件却是不全的。
     */
    fun remove(context: Context, repo: DownloadRepo, scope: CoroutineScope, aid: Long) {
        scope.launch {
            runCatching {
                cancelAndAwait(context, aid)
                releaseSlot(aid)
                repo.deleteLocal(aid)
            }
            pump(context, repo)
        }
    }

    /**
     * 把 `QUEUED` 的条目补进 WorkManager，直到占满 [MAX_CONCURRENT]。
     *
     * ⚠️ **整段必须在锁里。** `repo.queued()` 是 suspend，`if (占满) → 挑 → 占位`
     * 之间是读-改-写：两次并发 pump（Worker 收尾 + 用户点开始）会各自读到空位，
     * 各自塞一本，[MAX_CONCURRENT] 直接失效。
     *
     * 是 `suspend` 而**不自己 `launch`** —— 调用方要能控制它在哪个协程里跑，
     * 否则「先写状态再 pump」的顺序保证不了（见类注释）。
     */
    suspend fun pump(context: Context, repo: DownloadRepo) = gate.withLock {
        // ⚠️ 闸门判在**锁里**、且是唯一的入队入口。迁移动的是文件本身，
        // 这时候再往里头写新页会把两边都搅乱。
        if (gateClosed) return@withLock

        val picked = pickToStart(
            queued = repo.queued().map { it.aid },
            inFlight = inFlight.toSet(),
            max = MAX_CONCURRENT,
        )
        // ⚠️ 先占位再 enqueue：enqueue 本身很快，但占位和挑选之间隔着一次 suspend 的 DB 读
        picked.forEach { inFlight.add(it) }
        picked.forEach { enqueueOne(context, it) }
    }

    /** Worker 收尾时让出坑位，并补下一个。 */
    suspend fun onWorkerFinished(context: Context, repo: DownloadRepo, aid: Long) {
        releaseSlot(aid)
        pump(context, repo)
    }

    /**
     * 全停并**等它们真的落地**，返回被停掉的 aid。迁移开始前调。
     *
     * ⚠️ 光写 DB 状态不够 —— 正在跑的那个 Worker 还在往磁盘上写。必须逐个
     * `cancelUniqueWork` 并**等 cancel 落地**，否则迁移搬走文件的同时它还在往里写。
     *
     * ⚠️ 和 [pump] 一样要占 [gate]：不然「清空 inFlight」之后紧跟着的一次 `pump`
     * 会把队列又拉起来。
     */
    suspend fun cancelAllFor(context: Context, repo: DownloadRepo): List<Long> {
        val affected = repo.pauseAllActive()
        gate.withLock {
            affected.forEach { cancelAndAwait(context, it) }
            affected.forEach { inFlight.remove(it) }
        }
        return affected
    }

    private suspend fun releaseSlot(aid: Long) = gate.withLock { inFlight.remove(aid) }

    /**
     * 取消并**等它落地**。
     *
     * ⚠️ 这个 await 不是保险起见。不 await 的话，用户「暂停」后立刻点「开始」时，
     * 上一次的 cancel 可能还没落到 WorkManager 的库里，而
     * [`ExistingWorkPolicy.KEEP`][ExistingWorkPolicy.KEEP] 看到「已有未完成的工作」
     * 就把新请求丢掉 —— 结果是 DB 写着「排队中」但没有任何 work，坑位还被占着，
     * **整条队列停摆**。等 cancel 落地之后 KEEP 看到的就是 `CANCELLED`，不会再挡。
     */
    private fun cancelAndAwait(context: Context, aid: Long) {
        runCatching {
            WorkManager.getInstance(context).cancelUniqueWork(TAG_PREFIX + aid).result.get()
        }
    }

    private fun enqueueOne(context: Context, aid: Long) {
        // ⚠️ 类型必须是 OneTimeWorkRequest：2.11 的 enqueueUniqueWork 收的就是这个，
        // 写成父类 WorkRequest 会找不到重载。
        val request: OneTimeWorkRequest = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(workDataOf(DownloadWorker.KEY_AID to aid))
            .setConstraints(
                Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build(),
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .addTag(TAG_PREFIX + aid)
            .build()

        WorkManager.getInstance(context)
            // KEEP：已经在跑 / 排队就不重复入队。安全性由 cancelAndAwait 保证 ——
            // 所有取消路径都会等到 cancel 真的落地，不会留下「正在被取消」的窗口。
            .enqueueUniqueWork(TAG_PREFIX + aid, ExistingWorkPolicy.KEEP, request)
    }
}
