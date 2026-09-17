package com.wnacgreader.app.data.download

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.wnacgreader.app.data.repo.PageResult
import com.wnacgreader.app.di.AppContainer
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
            run(aid)
        } catch (e: CancellationException) {
            // 被取消（用户暂停，或系统回收）。
            // ⚠️ `CoroutineWorker.onStopped()` 是 final 的、覆盖不了，
            // 所以取消时的状态归位只能挂在这里。
            markPausedQuietly(aid)
            throw e
        }
    }

    private suspend fun run(aid: Long): Result {
        val downloads = container.downloadRepo
        val existing = downloads.get(aid)

        // ① 重拉页列表拿新鲜签名 —— 绝不复用上一次的 URL
        var pages = runCatching { container.readerRepo.pages(aid) }.getOrNull()
            ?: return Result.retry()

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
        downloads.markRunning(aid, total)
        downloads.writeMetaFor(
            aid = aid,
            title = existing?.title.orEmpty(),
            cover = existing?.cover.orEmpty(),
            pageCount = total,
            pages = pages,
        )

        var signatureRefreshes = 0
        var done = downloads.localPageCount(aid)
        var index = 0

        while (index < total) {
            // 取消信号到了就立刻收工，状态由 doWork 的 CancellationException 分支归位
            if (isStopped) return Result.failure()

            val target = downloads.pageFile(aid, index)
            if (target.isFile && target.length() > 0) {
                index++
                continue
            }

            val result = downloads.fetchPage(
                // 用**全局图片域名**换好的 URL。域名只由设置页决定，
                // 这里以及 [com.wnacgreader.app.data.repo.DownloadRepo] 都不换域名。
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
                        ?: return Result.retry()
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
                    return Result.retry()
                }

                is PageResult.Fatal -> {
                    downloads.markFailed(aid, result.message)
                    return Result.failure()
                }
            }
        }

        downloads.markDone(aid, total)
        Log.i(TAG, "下载完成 aid=$aid，共 $total 页")
        return Result.success()
    }

    /**
     * 被取消时把状态归位。
     *
     * ⚠️ `CoroutineWorker.onStopped()` 是 **final** 的，覆盖不了 —— 所以这件事
     * 只能在 [doWork] 的 `CancellationException` 分支里做，而且要换
     * [AppContainer.appScope]（自身作用域已经被取消了）。
     *
     * 只改「RUNNING / QUEUED」的行：用户主动取消时调度侧已经写了 CANCELLED，
     * 无条件覆盖会把「已取消」变成「已暂停」。
     */
    private fun markPausedQuietly(aid: Long) {
        container.appScope.launch {
            runCatching { container.downloadRepo.markPausedIfRunning(aid) }
        }
    }

    companion object {
        private const val TAG = "DownloadWorker"
        const val KEY_AID = "aid"
    }
}
