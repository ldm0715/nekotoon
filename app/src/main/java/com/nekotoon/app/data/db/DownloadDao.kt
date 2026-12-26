package com.nekotoon.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
abstract class DownloadDao {

    /** Worker 只更新仍在执行的任务，不能重新插入已移除的记录。 */
    @Query(
        """
        UPDATE downloads SET status = :status, error = :error, bytes = :bytes, updatedAt = :at,
               pageCount = COALESCE(:pages, pageCount), doneCount = COALESCE(:done, doneCount)
        WHERE aid = :aid AND status IN ('QUEUED', 'RUNNING')
        """,
    )
    abstract suspend fun updateActive(
        aid: Long, status: DownloadStatus, error: String?, bytes: Long, at: Long, pages: Int?, done: Int?,
    ): Int

    @Query("SELECT * FROM downloads WHERE aid = :aid")
    abstract fun observe(aid: Long): Flow<DownloadEntity?>

    /**
     * 下载页的队列：**所有还没下完的**。
     *
     * 下完的从这一页消失，去书架「已缓存」那一栏（[observeDone]）——
     * 队列会自己排空，这也是「加入队列」这个心智模型的自然结果。
     *
     * `aid DESC` 是**必须的 tiebreak** —— 同一毫秒内写下多行时 `updatedAt` 会撞值，
     * 只按 `updatedAt` 排的话顺序对 SQLite 是未定义的，列表会无故跳动。
     *
     * `albums` 是 LEFT JOIN，只为拿封面上的类别胶囊 —— 理由与
     * [observeDone] 那条一样（见 [QueueRow.category]）。
     * ⚠️ 加了 JOIN 之后 `ORDER BY` 里的列**全部要带 `d.` 前缀**，否则列名有歧义。
     */
    @Query(
        """
        SELECT d.*, COALESCE(a.category, s.category) AS category,
               s.title AS seriesTitle, s.cover AS seriesCover, s.pages AS seriesTotal
        FROM downloads d
        LEFT JOIN albums a ON a.aid = d.aid
        LEFT JOIN albums s ON s.aid = d.seriesId
        WHERE d.status != 'DONE'
        ORDER BY
            CASE d.status WHEN 'RUNNING' THEN 0 WHEN 'QUEUED' THEN 1 WHEN 'PAUSED' THEN 2 ELSE 3 END,
            d.updatedAt DESC,
            d.aid DESC
        """,
    )
    abstract fun observeQueue(): Flow<List<QueueRow>>

    /**
     * 书架「已缓存」tab：只列下完的，**带上阅读进度**。
     *
     * `reading_progress` 是 LEFT JOIN —— 下完但从来没打开过的书 `pageIndex` 是 `NULL`，
     * 那一行不画进度条（见 [DoneRow.progress]）。
     *
     * `albums` 也是 LEFT JOIN —— 详情页加载成功、或阅读器页列表就位时会把元数据写进去，
     * 所以下过的书基本都有行；但**理论上仍可能为 `NULL`**（老数据、或只入队没进过详情页），
     * 那时 [DoneRow.category] 是 `null`，调用方要**整块不显示**而不是写「未分类」。
     *
     * ⚠️ **因此这条 Flow 会跟着翻页重发。** 这在这里是**要的行为**：
     * 从阅读器退回书架，进度条就该是新的。但如果哪天有别的地方要「只列下完的」，
     * 别顺手复用这条 —— 它拖着 `reading_progress` 的依赖，
     * 和 `observeDoneIds` 上写的那条坑是同一类。
     */
    @Query(
        """
        SELECT d.*, COALESCE(a.category, s.category) AS category, p.pageIndex AS readPageIndex,
               p.updatedAt AS readUpdatedAt,
               s.title AS seriesTitle, s.cover AS seriesCover, s.pages AS seriesTotal,
               COALESCE(a.hasMtr, s.hasMtr, 0) AS hasMtr,
               COALESCE(a.hasMcolor, s.hasMcolor, 0) AS hasMcolor
        FROM downloads d
        LEFT JOIN albums a ON a.aid = d.aid
        LEFT JOIN albums s ON s.aid = d.seriesId
        LEFT JOIN reading_progress p ON p.aid = d.aid
        WHERE d.status = 'DONE'
        ORDER BY d.updatedAt DESC, d.aid DESC
        """,
    )
    abstract fun observeDone(): Flow<List<DoneRow>>

    /**
     * 全部下完的 aid —— 给列表页的封面角标用。
     *
     * ⚠️ **不要用 [observeDone] 的输出去 `map { it.aid }` 代替这一条**：
     * 那条把 title / cover / bytes 整行都读出来，而这一页要的只是一个命中判断。
     *
     * ⚠️ 但**这条同样会跟着下载进度高频发射** —— `downloads` 表每下完一页就写一次
     * `doneCount`。调用方那层必须 `distinctUntilChanged()`（见 `DownloadRepo.observeDoneIds`），
     * 否则整个下载过程中，每一页都会让所有列表卡片的角标重组一次。
     */
    // 合集：各话全部下完才算「已缓存」，否则算「队列中」—— 与 [observeQueuedIds] 保持互斥
    @Query(
        """
        SELECT aid FROM downloads WHERE status = 'DONE'
        UNION
        SELECT seriesId FROM downloads WHERE seriesId IS NOT NULL
        GROUP BY seriesId HAVING SUM(status != 'DONE') = 0
        """,
    )
    abstract fun observeDoneIds(): Flow<List<Long>>

    /**
     * 还没下完的 aid —— 给列表页封面角标的「加入队列」那一档用。
     *
     * 和 [observeDoneIds] **互补且互斥**：两条合起来正好覆盖「有下载记录」的全部，
     * 交集为空。这个划分不是这里新定的，就是 [observeQueue] 那套心智模型 ——
     * 「下完的离开队列，去书架『已缓存』」。
     *
     * ⚠️ **不能写成 `status IN ('QUEUED', …)` 去缩小范围**：封面右上角
     * `cached` 和 `queued` 共用同一个位置，漏掉任何一档都会让那本书
     * **两个角标都不显示**（`RUNNING` / `PAUSED` / `FAILED` 都算「在队列里」）。
     *
     * ⚠️ 同样会跟着下载进度高频发射，调用方必须 `distinctUntilChanged()`
     * （见 `DownloadRepo.observeQueuedIds`）。
     */
    @Query(
        """
        SELECT aid FROM downloads WHERE status != 'DONE'
        UNION
        SELECT seriesId FROM downloads WHERE seriesId IS NOT NULL AND status != 'DONE'
        """,
    )
    abstract fun observeQueuedIds(): Flow<List<Long>>

    /** 某个合集已有的下载行（含已完成），给章节目录标状态。 */
    @Query("SELECT * FROM downloads WHERE seriesId = :sid ORDER BY chapterIdx ASC")
    abstract fun observeSeries(sid: Long): Flow<List<DownloadEntity>>

    /** 同上，一次性读。阅读器离线时靠它推上一话 / 下一话。 */
    @Query("SELECT * FROM downloads WHERE seriesId = :sid ORDER BY chapterIdx ASC")
    abstract suspend fun seriesOnce(sid: Long): List<DownloadEntity>

    /**
     * 通知栏用：当前这一本（正在跑，或紧接着要跑的那一本）。队列空 → `null`。
     *
     * ⚠️ **`QUEUED` 也在谓词里，不是顺手写的。** 一本下完到下一本被 `pump` 拉起来之间，
     * `RUNNING` 会短暂为空 —— 只认 `RUNNING` 的话，通知栏每次交接都会「撤掉再发一条」，
     * 系统的收起/展开动画跟着重放。带上 `QUEUED` 之后，交接表现为「换了个标题」。
     *
     * ⚠️ **不要拿 [observeQueue] 代替它**：那条拖着 `albums` 的 LEFT JOIN 和整行实体，
     * 而这条会在下载过程中每下一页被叫醒一次（同一类坑见 [observeDoneIds] 的注释）。
     *
     * `LIMIT 1` 成立的前提是 `DownloadScheduler.MAX_CONCURRENT = 1`。真要多本并发，
     * 这条要改成「合计进度」，**不是把 `LIMIT` 去掉**。
     *
     * 排序里的 `updatedAt DESC, aid DESC` 是 tiebreak，理由同 [observeQueue] ——
     * 批量 UPDATE 会把多行的 `updatedAt` 写成同一个值。
     */
    @Query(
        """
        SELECT aid, title, doneCount, pageCount, status,
               (status = 'RUNNING' AND pageCount > 0 AND doneCount >= pageCount AND
                (COALESCE(version_translated, 0) OR version_colorStyle IS NOT NULL)) AS savingAi
        FROM downloads
        WHERE status IN ('RUNNING', 'QUEUED')
        ORDER BY CASE status WHEN 'RUNNING' THEN 0 ELSE 1 END, updatedAt DESC, aid DESC
        LIMIT 1
        """,
    )
    abstract fun observeActive(): Flow<ActiveRow?>

    /**
     * 通知栏副标题用：队列里一共还有几本（**含正在跑的那本**）。
     *
     * 谓词与 [observeQueuedIds] 一致，也就是下载页 `waitingCount` 那个口径 ——
     * 刚加入队列还没开始的 `PAUSED` 也算「待下载」。
     * ⚠️ **别缩成 `IN ('QUEUED','RUNNING')`**：那会让通知栏报「还有 0 本」，
     * 而下载页列表里明明还躺着几条等待的、失败的。
     */
    @Query("SELECT COUNT(*) FROM downloads WHERE status != 'DONE'")
    abstract fun observeQueueCount(): Flow<Int>

    @Query("SELECT * FROM downloads WHERE aid = :aid")
    abstract suspend fun get(aid: Long): DownloadEntity?

    @Query("DELETE FROM downloads WHERE aid = :aid")
    abstract suspend fun delete(aid: Long)

    /**
     * 排队中的全部条目，供 `DownloadScheduler.pump` 挑下一个坑位。
     *
     * 只捞 `QUEUED`：`PAUSED`（含刚加入队列还没开始的）**刻意不算**，
     * 它要等用户点「开始」才会被改写成 `QUEUED`。
     *
     * ⚠️ **排序必须与 [observeQueue] 里 `QUEUED` 那一档逐字一致**（`updatedAt DESC,
     * aid DESC`）—— 下载顺序就是列表从上到下的顺序。两处一旦不一致，「明明排好序」
     * 的队列就会按另一套顺序开跑。
     */
    @Query("SELECT * FROM downloads WHERE status = 'QUEUED' ORDER BY updatedAt DESC, aid DESC")
    abstract suspend fun queued(): List<DownloadEntity>

    /** 正在跑 / 已开始等待调度的 aid。`pauseAll` 靠它先取名单再执行批量 UPDATE。 */
    @Query("SELECT aid FROM downloads WHERE status IN ('QUEUED','RUNNING')")
    abstract suspend fun activeAids(): List<Long>

    /** 只更新进度，避免和 UI 侧的状态写入互相覆盖。 */
    @Query(
        """
        UPDATE downloads SET doneCount = :doneCount, pageCount = :pageCount,
               bytes = :bytes, updatedAt = :at
        WHERE aid = :aid
        """,
    )
    abstract suspend fun updateProgress(aid: Long, doneCount: Int, pageCount: Int, bytes: Long, at: Long)

    // ---- 队列操作 ----
    //
    // 下面这几条都是**只改需要的列**的条件 UPDATE，不是 upsert。
    // ⚠️ 别拿 `DownloadRepo.markQueued` 代替它们：那是整行重建的 upsert，
    // 用在「加入队列」上会把一本 DONE 的书打回 QUEUED、bytes 归 0，
    // 它随即从书架的「已缓存」里消失（而文件还在磁盘上）。
    //
    // SQL 里的 'QUEUED' 这类字面量是 `DownloadStatus.name` —— 枚举列是 TEXT 亲和，
    // 和上面 `observeQueue` 的 `CASE status WHEN 'RUNNING'` 是同一套写法，
    // 必须大写且和枚举常量名逐字一致。

    /** 加入队列：新行才插，已存在的一律不动。返回 `-1` = 已存在。 */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertIfAbsent(download: DownloadEntity): Long

    /**
     * 加入队列：已有的行只在「下完的、正在跑的、已开始等待调度的」之外才转 `PAUSED`。
     *
     * 这三类被排除是有意的 —— 已下载的跳过是产品语义（详情页那个开关也靠它保证
     * 不会把下好的书打回队列），另两类正被 Worker 或调度器管着，插一脚只会打架。
     */
    @Query(
        """
        UPDATE downloads SET status = 'PAUSED', updatedAt = :at, error = NULL,
               version_translated = :translated, version_colorStyle = :colorStyle
        WHERE aid = :aid AND status NOT IN ('DONE', 'QUEUED', 'RUNNING')
        """,
    )
    abstract suspend fun markPendingIfIdle(aid: Long, at: Long, translated: Boolean?, colorStyle: String?): Int

    /**
     * 加入下载队列 = 插新行 + 把已有行转 `PAUSED`。
     *
     * 两步**必须原子**：分开跑的话，中间那个窗口里 UI 会先看到一本状态没变的书，
     * 再看到它突然变成「等待下载」，详情页顶栏的开关会闪一下。
     */
    @Transaction
    open suspend fun addToQueue(download: DownloadEntity, at: Long) {
        insertIfAbsent(download)
        markPendingIfIdle(download.aid, at, download.version?.translated, download.version?.colorStyle)
    }

    /** 单本开始。`DONE` / 已在跑的都不动 —— 后者被重新标成 `QUEUED` 会让调度器误判多占一个坑。 */
    @Query(
        """
        UPDATE downloads SET status = 'QUEUED', error = NULL, updatedAt = :at
        WHERE aid = :aid AND status IN ('PAUSED', 'FAILED', 'CANCELLED')
        """,
    )
    abstract suspend fun markQueuedById(aid: Long, at: Long): Int

    /**
     * [markQueuedInOrder] 用：与 [markQueuedById] 相同，但 `QUEUED` 也一起重写时间戳。
     *
     * 「全部开始」时队列里可能已经有一批 `QUEUED`（正在下的是 `RUNNING`，其余排队）。
     * 不重写它们的时间戳，新开始的那些就会全部排到它们前面 —— 列表在点击那一刻
     * 重新洗牌，与「按看到的顺序下载」矛盾。`RUNNING` / `DONE` 仍然不动。
     */
    @Query(
        """
        UPDATE downloads SET status = 'QUEUED', error = NULL, updatedAt = :at
        WHERE aid = :aid AND status IN ('PAUSED', 'QUEUED', 'FAILED', 'CANCELLED')
        """,
    )
    abstract suspend fun markQueuedOrdered(aid: Long, at: Long): Int

    /**
     * 按**列表从上到下**的顺序把这些条目标成 `QUEUED`，一次事务。
     *
     * [aids] 必须是下载页看到的顺序（[observeQueue] 的结果）。时间戳从下往上递增，
     * 于是排在最上面的那条拿到最大的 `updatedAt`，[queued] 按 `updatedAt DESC` 取时
     * 先下它 —— 下载顺序与列表顺序一致。
     *
     * ⚠️ 不能退回成一条批量 UPDATE 配同一个时间戳：那样所有行只剩 `aid DESC` 这一档
     * 兜底，列表顺序与下载顺序就都变成「按 id 排」。
     */
    @Transaction
    open suspend fun markQueuedInOrder(aids: List<Long>, base: Long) {
        aids.asReversed().forEachIndexed { index, aid ->
            markQueuedOrdered(aid, base + index)
        }
    }

    /** 全部暂停。执行前必须先 [activeAids] 拿到名单，否则 Worker 不会被真正取消。 */
    @Query("UPDATE downloads SET status = 'PAUSED', updatedAt = :at WHERE status IN ('QUEUED', 'RUNNING')")
    abstract suspend fun pauseAll(at: Long)

    /**
     * 用户点「暂停」。
     *
     * `QUEUED` **也要停** —— 它表示「已交给 WorkManager、还没轮到跑」，用户看到的
     * 是「排队中」，点暂停就该停下来。只认 `RUNNING` 的话这一条会原地不动，
     * 而调度侧已经把它 cancel 了，接着 pump 又把它捞回来重新入队 ——
     * 表现为「点了暂停没反应」，还是来回反复。
     */
    @Query("UPDATE downloads SET status = 'PAUSED', updatedAt = :at WHERE aid = :aid AND status IN ('QUEUED', 'RUNNING')")
    abstract suspend fun markPausedIfActive(aid: Long, at: Long): Int

    /**
     * Worker 被停掉时把状态归位。
     *
     * ⚠️ **和 [markPausedIfActive] 是两件事，别合并。** 这条只在 `RUNNING` 时才写，
     * 因为 Worker 归位是**异步**的（换 `appScope` 执行）：它可能在用户刚点完「开始」
     * （状态已经是 `QUEUED`）之后才跑到，那时无条件写 `PAUSED` 会把用户的操作吃掉 ——
     * 表现为「我明明点了开始，它自己又变回等待下载」。
     *
     * 用条件 UPDATE 而不是「读一行 → copy → upsert」也是同一个理由：
     * 后者在读到写之间还多开一个窗口。
     */
    @Query("UPDATE downloads SET status = 'PAUSED', updatedAt = :at WHERE aid = :aid AND status = 'RUNNING'")
    abstract suspend fun markPausedIfRunning(aid: Long, at: Long)

    /**
     * Worker 交给 WorkManager 退避重试之前调。
     *
     * 不写回的话退避期（指数退避，起步 30s）DB 一直停在 `RUNNING`，
     * 而实际什么都没在跑 —— 界面谎报「下载中」，「全部暂停」也捞不到它。
     */
    @Query("UPDATE downloads SET status = 'QUEUED', updatedAt = :at WHERE aid = :aid AND status = 'RUNNING'")
    abstract suspend fun markQueuedIfRunning(aid: Long, at: Long)

    /**
     * 应用冷启动时把残留的 `RUNNING` 改回 `QUEUED`（「排队中」）。
     *
     * 进程被杀之后 WorkManager 那边的任务**仍然存在**，会在条件满足时重跑，
     * 所以 UI 显示「下载中」是错的、「排队中」才对。PAUSED / DONE / FAILED 不动。
     */
    @Query(
        """
        UPDATE downloads SET status = 'QUEUED', updatedAt = :at
        WHERE status = 'RUNNING'
        """,
    )
    abstract suspend fun requeueUnfinished(at: Long)
}
