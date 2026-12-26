package com.nekotoon.app.data.download

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.nekotoon.app.data.db.DownloadStatus
import com.nekotoon.app.data.repo.PageResult
import com.nekotoon.app.data.repo.aiPageKey
import com.nekotoon.app.di.AppContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** 签名连续失效的容忍次数。超过就判定为「不是签名问题」，别再空转。 */
private const val MAX_SIGNATURE_REFRESH = 2

/** WorkManager 重试上限（`runAttemptCount`）。 */
private const val MAX_ATTEMPTS = 3

/**
 * 下载一整本。
 *
 * ## 为什么每次启动都要重拉 `act=pages`
 *
 * `verify` 是**短时效签名**：实测时间戳落在 6 小时 UTC 网格上（`1789603200` = 00:00Z，
 * `1789624800` = 06:00Z），所以单个图片 URL 的有效期只有 0～6 小时。
 * 把 URL 存下来下次接着用是行不通的 —— 启动先重拉，中途再撞上过期就重拉续跑。
 *
 * ## 续传是「页」粒度，不依赖 HTTP Range
 *
 * 文件已存在且非空就跳过。**HTTP Range 支持尚未确认**，所以方案不建立在它之上；
 * 真支持的话再加 `.part` + `Range` 增强即可，目录约定已经留好了。
 *
 * ## 坑位
 *
 * 这本跑完（或确定不会再跑）时要通知 [DownloadScheduler] 让出并发位，
 * 见 [doWork] 里的 `releaseSlot`。
 */
class DownloadWorker(
    appContext: Context,
    params: WorkerParameters,
    private val container: AppContainer,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val aid = inputData.getLong(KEY_AID, -1L)
        if (aid <= 0L) return Result.failure()
        return try {
            run(aid).also { result ->
                // ⚠️ 退避重试时**不放**坑位：这份 work 还挂在 WorkManager 里等着重跑，
                // 放掉的话 pump 会再放进一本，并发变成 MAX_CONCURRENT + 1。
                if (result !is Result.Retry) releaseSlot(aid)
            }
        } catch (e: CancellationException) {
            // 被取消（用户暂停，或系统回收）。
            // ⚠️ `CoroutineWorker.onStopped()` 是 final 的、覆盖不了，
            // 所以取消时的状态归位只能挂在这里。
            markPausedQuietly(aid)
            releaseSlot(aid)
            throw e
        }
    }

    private suspend fun run(aid: Long): Result {
        val downloads = container.downloadRepo

        // ⚠️ 行没了 = 用户删了它（下载页「删除缓存」或详情页移出队列），直接收工。
        // 原写法用 `existing?.title.orEmpty()` 一路空转到下完，最后 `markDone` 的
        // upsert 还会让整行**复活**成一本「已完成」的书 —— 文件却是不全的。
        val existing = downloads.get(aid) ?: return Result.failure()

        // 用户按了「全部暂停」：pump 的入队和 pauseAll 的取消之间有窗口，
        // 落到这里时状态已经是 PAUSED 了。什么都不用做 —— 状态本来就是对的。
        if (existing.status == DownloadStatus.PAUSED) return Result.success()

        // ① 重拉页列表拿新鲜签名 —— 绝不复用上一次的 URL
        var pages = runCatching { container.readerRepo.pages(aid) }.getOrNull()
            ?: return retryLater(aid)

        val total = pages.size
        if (total == 0) {
            downloads.markFailed(aid, "这个作品没有页图")
            return Result.failure()
        }

        // ② 页数变了说明作品被重新上传过：下标 ↔ 页 的映射会整体错位，已下的文件全不可信
        val knownCount = downloads.readMeta(aid)?.pageCount
        if (knownCount != null && knownCount != total) {
            downloads.markFailed(aid, "作品页数已变化（$knownCount → $total），请删除后重新下载")
            return Result.failure()
        }

        // 上次被中断可能留下半截 .part
        downloads.cleanPartials(aid)
        if (!downloads.markRunning(aid, total)) return Result.success()
        downloads.writeMetaFor(
            aid = aid,
            title = existing.title,
            cover = existing.cover,
            pageCount = total,
            pages = pages,
        )

        // ⚠️ **一次目录列举**，不是每页各查一次 `isFile` + `length()`。
        // 私有目录下那是 990 次 `stat`；SAF 下更狠 —— 每页一次 ContentProvider 往返。
        // 断点续传的粒度没变，还是「页」，只是判据从逐个文件变成了这个下标集合。
        val onDisk = downloads.scan(aid).pages.keys

        var signatureRefreshes = 0
        var done = onDisk.size
        var index = 0

        while (index < total) {
            if (isStopped) {
                // ⚠️ 这里**不能**直接 `return` —— 那样走不到 `CancellationException`
                // 分支，状态会永远停在 RUNNING。而 pump 只捞 QUEUED、
                // `startInOrder` 只覆盖 PAUSED/FAILED/CANCELLED，
                // 这一本就只有等下次冷启动才救得回来。
                markPausedQuietly(aid)
                return Result.failure()
            }

            // 下到一半被删了（用户在多选里删了这本）→ 立刻收工。
            // 不查这一道的话，Worker 会把刚删掉的目录 `mkdirs()` 重建出来。
            if (downloads.get(aid) == null) return Result.failure()

            // ⚠️ `total` 是**网络页数**，`onDisk` 是**磁盘下标集合** —— 两者都从 0 起、
            // 但意义不同（一个是「应该有多少页」，一个是「已经有哪些页」）。别写反。
            if (index in onDisk) {
                index++
                continue
            }

            val result = downloads.fetchPage(
                // 用**全局图片域名**换好的 URL。域名只由设置页决定，
                // 这里以及 [com.nekotoon.app.data.repo.DownloadRepo] 都不换域名。
                url = pages[index].url,
                aid = aid,
                index = index,
            )

            when (result) {
                is PageResult.Ok -> {
                    done++
                    index++
                    // 这一页成功了，说明新签名是好的 —— 计数归零，它才是「**连续**失效」。
                    // 以前从不重置，实际是整本累计：495 页的书碰上 3 次分散的 403 就整本失败。
                    signatureRefreshes = 0
                    downloads.updateProgress(aid, done, total)
                }

                PageResult.Forbidden -> {
                    // 403 = verify 过期，原地重试没用，只能重拉页列表
                    if (++signatureRefreshes > MAX_SIGNATURE_REFRESH) {
                        downloads.markFailed(aid, "签名连续失效，稍后再试")
                        return Result.failure()
                    }
                    Log.i(TAG, "第 $index 页 403，刷新签名（第 $signatureRefreshes 次）")
                    pages = runCatching { container.readerRepo.pages(aid) }.getOrNull()
                        ?: return retryLater(aid)
                    if (pages.size != total) {
                        downloads.markFailed(aid, "下载途中作品页数发生了变化")
                        return Result.failure()
                    }
                }

                is PageResult.Retryable -> {
                    if (runAttemptCount >= MAX_ATTEMPTS) {
                        downloads.markFailed(aid, result.message)
                        return Result.failure()
                    }
                    // 交给 WorkManager 退避重试；已下好的页下次会自动跳过
                    return retryLater(aid)
                }

                is PageResult.Fatal -> {
                    downloads.markFailed(aid, result.message)
                    return Result.failure()
                }
            }
        }

        val version = existing.version
        val extraBytes = if (version != null && version.includesAi) {
            if (downloads.get(aid)?.status != DownloadStatus.RUNNING) return Result.success()
            try {
                val keys = pages.map { it.pageKey.ifBlank { aiPageKey(it.url) } }
                container.aiRepo.downloads.save(aid, version, keys)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e is java.io.IOException && runAttemptCount < MAX_ATTEMPTS) return retryLater(aid)
                downloads.markFailed(aid, "原画已保存，所选 AI 版本下载失败，请重试")
                return Result.failure()
            }
        } else 0L
        downloads.markDone(aid, total, extraBytes)
        Log.i(TAG, "下载完成 aid=$aid，共 $total 页")
        return Result.success()
    }

    /**
     * 交给 WorkManager 退避重试之前调。
     *
     * 退避起步 30 秒（指数退避），这段时间得把状态从「下载中」写回「排队中」——
     * 一直挂着 `RUNNING` 的话，界面会谎报它在下，而实际什么都没跑。
     */
    private suspend fun retryLater(aid: Long): Result {
        runCatching { container.downloadRepo.markQueuedIfRunning(aid) }
        return Result.retry()
    }

    /**
     * 被取消时把状态归位。
     *
     * ⚠️ `CoroutineWorker.onStopped()` 是 **final** 的，覆盖不了 —— 所以这件事
     * 只能在 [doWork] 的 `CancellationException` 分支和 [run] 的 `isStopped` 早退里做，
     * 而且要换 [AppContainer.appScope]（自身作用域已经被取消了）。
     *
     * ⚠️ 用 `markPausedIfRunning` 而不是 `markPaused`：这个写入是**异步**的，
     * 可能在用户刚点完「开始」（状态已经是 `QUEUED`）之后才落到库里，
     * 那时无条件写 `PAUSED` 会把用户的操作吃掉。
     */
    private fun markPausedQuietly(aid: Long) {
        container.appScope.launch {
            runCatching { container.downloadRepo.markPausedIfRunning(aid) }
        }
    }

    /**
     * 让出并发位并补下一本。
     *
     * 和 [markPausedQuietly] 一样换 `appScope`：取消路径上自身作用域已经没了。
     */
    private fun releaseSlot(aid: Long) {
        container.appScope.launch {
            runCatching {
                DownloadScheduler.onWorkerFinished(container.appContext, container.downloadRepo, aid)
            }
        }
    }

    companion object {
        private const val TAG = "DownloadWorker"
        const val KEY_AID = "aid"
    }
}
