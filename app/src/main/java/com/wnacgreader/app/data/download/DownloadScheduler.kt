package com.wnacgreader.app.data.download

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
import com.wnacgreader.app.data.repo.DownloadRepo
import com.wnacgreader.app.di.AppContainer
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Worker 的构造注入。不这样写的话 Worker 里只能 `(applicationContext as App).container`。 */
class AppWorkerFactory(private val container: AppContainer) : WorkerFactory() {
    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters,
    ): ListenableWorker? = when (workerClassName) {
        DownloadWorker::class.java.name -> DownloadWorker(appContext, workerParameters, container)
        // 返回 null = 「不是我管的」，交给默认工厂
        else -> null
    }
}

/**
 * 下载入队 / 暂停 / 恢复 / 取消。
 *
 * ⚠️ 暂停和取消都**先写状态再 cancel**，顺序不能反：Worker 的 `onStopped()`
 * 会读 DB 决定要不要写 PAUSED，反过来的话「已取消」会被改写成「已暂停」。
 */
object DownloadScheduler {

    private const val TAG_PREFIX = "download-"

    fun enqueue(
        context: Context,
        repo: DownloadRepo,
        scope: CoroutineScope,
        aid: Long,
        title: String,
        cover: String,
        pageCount: Int,
    ) {
        scope.launch { runCatching { repo.markQueued(aid, title, cover, pageCount) } }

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
            // KEEP：已经在跑 / 排队就不重复入队
            .enqueueUniqueWork(TAG_PREFIX + aid, ExistingWorkPolicy.KEEP, request)
    }

    fun pause(context: Context, repo: DownloadRepo, scope: CoroutineScope, aid: Long) {
        scope.launch { runCatching { repo.markPaused(aid) } }
        WorkManager.getInstance(context).cancelUniqueWork(TAG_PREFIX + aid)
    }

    fun cancel(context: Context, repo: DownloadRepo, scope: CoroutineScope, aid: Long) {
        scope.launch { runCatching { repo.markCancelled(aid) } }
        WorkManager.getInstance(context).cancelUniqueWork(TAG_PREFIX + aid)
    }
}
