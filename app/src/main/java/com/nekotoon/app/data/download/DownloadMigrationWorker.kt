package com.nekotoon.app.data.download

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.nekotoon.app.data.log.ErrorLog
import com.nekotoon.app.di.AppContainer
import java.io.IOException
import kotlinx.coroutines.CancellationException

/** WorkManager 重试上限（`runAttemptCount`）。和 `DownloadWorker` 取同一个值。 */
private const val MAX_ATTEMPTS = 3

/**
 * 把已下载的内容从旧位置搬到新位置。
 *
 * ## 三条铁律
 *
 * 1. **只在目标整本复核通过之后才删源那一本。** 取消 / 断电 / 空间不足的最坏结果是
 *    「目标多了一份副本」，**永远不会丢数据**。
 * 2. **只动我们自己命名规则内的文件**（`{root}/{aid}/page_*.img`、`meta.json` 及其
 *    `.part` 与 ` (n)` 变体）。用户选的文件夹里其他东西一律不碰、不删 ——
 *    连"全完删空的源根目录"也只对**私有目录**做（`filesDir/downloads` 是我们自己建的），
 *    **绝不删用户选的 tree 根**。
 * 3. **`meta.json` 和页文件同等地位。** 页都在、meta 丢了的话 `isComplete` /
 *    `localPagesOrNull` 会全部失效 —— 表现是「文件明明都在，阅读器却当没下过」，
 *    而**尺寸复核发现不了这件事**。所以它既要在搬家时写过去，也要进复核条件。
 *
 * ## 为什么可中断续跑
 *
 * 没有状态表。判据全在磁盘上：目标里已经有、且尺寸与源一致的页就跳过
 * （`pagesToCopy`）。所以进程被杀之后接着跑，代价只是把已经搬过的部分重新比对一遍。
 *
 * ## 状态机
 *
 * 见 `DownloadLocation` 的 KDoc（不变量 I1–I3）与 `docs/changes/download-location-saf.md`
 * 里那张崩溃点表。一句话：**收尾那三行的顺序不能反**——
 * `setDownloadTreeUri(to)` → `clearPendingMigration()` → 释放源的 grant。
 */
class DownloadMigrationWorker(
    appContext: Context,
    params: WorkerParameters,
    private val container: AppContainer,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val location = container.downloadLocation
        // 已经被处理掉了（用户放弃了 / 上一次已经跑完，WorkManager 又捞起来一次）
        val pending = location.pendingMigration ?: return Result.success()

        // ⚠️ 用户又选了**同一个**文件夹（或者连点两次「恢复默认」）：没有东西要搬。
        // 这里必须直接返回，**不能走到收尾那一步的 `releaseGrant(from)`** ——
        // from 和 to 是同一个 uri，释放掉就等于把我们正在用的那个授权放掉了，
        // 之后读这个目录里的文件会全部失败。
        if (pending.fromTreeUri == pending.toTreeUri) {
            container.settings.clearPendingMigration()
            return Result.success()
        }

        DownloadScheduler.closeGate()
        return try {
            migrate(location, pending)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "迁移失败：${e.message}", e)
            if (runAttemptCount >= MAX_ATTEMPTS) {
                // 永久失败也**保留 pending** —— 自动放弃等于把用户选的目录静默丢掉。
                // 界面上给「重试 / 放弃迁移」，由用户决定。
                Result.failure(workDataOf(KEY_ERROR to (e.message ?: "迁移失败")))
            } else {
                Result.retry()
            }
        } finally {
            // ⚠️ **无论哪条路都要开闸**（成功、失败、被取消），否则下载队列永远停摆。
            DownloadScheduler.openGate()
        }
    }

    private suspend fun migrate(
        location: DownloadLocation,
        pending: com.nekotoon.app.data.prefs.SettingsStore.PendingMigration,
    ): Result {
        val repo = container.downloadRepo
        val settings = container.settings

        // ⚠️ **从 pending 重算源和目标，不能读 location.store。**
        // 收尾会在 `setDownloadTreeUri(to)` 和 `clearPendingMigration()` 之间留一个窗口，
        // 在那里崩溃的话重启时 pending 还在、而 store 已经是 `to` 了（暂时违反 I1）。
        val source = location.storeFor(pending.fromTreeUri)
        val target = location.storeFor(pending.toTreeUri)

        // ① 全停并等落地 —— 迁移在动文件，不能有 Worker 同时在往里写
        DownloadScheduler.cancelAllFor(applicationContext, repo)

        // ② 目标根体检：有本应用不认识的东西就拒绝。
        //    我们会在目标根下直接铺 `{aid}` 目录，混进用户的文件之后
        //    「哪些是我们的」就再也说不清了。
        val foreign = runCatching { target.foreignRootEntries() }.getOrElse { emptyList() }
        if (foreign.isNotEmpty()) {
            return fail("这个文件夹里已经有本应用不认识的内容（${foreign.take(3).joinToString("、")}…），请换一个空文件夹")
        }

        // ③ 同卷预检：源和目标在同一块物理卷上时，复制期间要**同时**占两份空间
        val sourceBytes = runCatching { source.totalBytes() }.getOrDefault(0L)
        if (sourceBytes > 0L && sameVolume(source, target)) {
            // ⚠️ 两条已知的妥协：
            //  - `rootId == "primary"` 是**启发式**（靠语义，不是 API 保证）；
            //  - `usableSpace` 是**本应用的可用配额**，不是整个卷的剩余空间。
            // 真正的兜底不是这次预检，而是「目标整本复核通过才删源」那条纪律。
            val available = applicationContext.filesDir.usableSpace
            if (available < sourceBytes) {
                return fail("空间不足：复制期间源和目标会同时占着，需要约 ${sourceBytes / 1024 / 1024} MB 可用空间")
            }
        }

        // ④ 逐本搬
        val aids = source.albumIds()
        setProgress(progress(0, aids.size, null))
        val failed = mutableListOf<Long>()
        aids.forEachIndexed { i, aid ->
            if (isStopped) throw CancellationException("迁移被取消")
            runCatching { migrateOne(source, target, aid) }
                .onFailure { e ->
                    if (e is CancellationException) throw e
                    Log.w(TAG, "aid=$aid 迁移失败：${e.message}")
                    failed += aid
                }
            setProgress(progress(i + 1, aids.size, repo.get(aid)?.title))
        }

        // ⚠️ **只要有一本没搬成，就绝不切换位置。**
        //
        // 原来这里是「单本失败不拖垮整批，继续搬后面的」—— 那是错的：只要走到收尾，
        // `store` 就会切到目标，而没搬成的那一本**只在源里**。此后应用只盯着目标看，
        // 那一本就变成「DB 写着已缓存、本地读不到」—— 正是「数据散在两处」那种最难查的坏法。
        //
        // 留着 pending 让用户选「重试 / 放弃」；重试时已经搬好的本子走续跑快路径，
        // 代价只是把成功的那几本重新比一遍尺寸。
        if (failed.isNotEmpty()) {
            return fail("有 ${failed.size} 本没能搬过去（aid ${failed.take(3).joinToString("、")}…），已停在原位置")
        }

        // ⑤ 源是私有目录的话，把它那个空壳也收掉。
        //    **tree 根绝不删** —— 那是用户自己的目录，哪怕它已经空了。
        if (source is PrivateStore) source.deleteRootIfEmpty()

        // ⑥ ⚠️ 收尾三行的顺序不能反（见类 KDoc 的状态机）。
        settings.setDownloadTreeUri(pending.toTreeUri)
        settings.clearPendingMigration()
        pending.fromTreeUri?.let { releaseGrant(it) }

        // ⑦ 开闸放行（`finally` 里还会再开一次，这里开是为了让 pump 立刻动起来）
        DownloadScheduler.openGate()
        DownloadScheduler.pump(applicationContext, repo)
        return Result.success()
    }

    /**
     * 搬一本。
     *
     * ⚠️ 复核的是「**目标 == 源**」而不是「源 ⊆ 目标」—— 见 `targetMatchesSource`。
     */
    private suspend fun migrateOne(source: DownloadStore, target: DownloadStore, aid: Long) {
        val src = source.scan(aid)
        source.cleanPartials(aid)
        if (src.isEmpty) {
            // 空壳目录：没有 meta 也没有任何一页
            source.deleteAlbum(aid)
            return
        }

        val dst = target.scan(aid)
        // 续跑快路径：目标已经整本对了（含 meta）→ 直接删源
        if (targetMatchesSource(src, dst)) {
            source.deleteAlbum(aid)
            return
        }

        target.ensureAlbum(aid)
        // 清掉上次中断留下的临时文件与 ` (n)` 变体，否则它们会一直攒
        target.cleanPartials(aid)
        // ★ 和页文件同等地位。丢了它 `isComplete` 会永远为 false，而尺寸复核发现不了。
        src.metaJson?.let { target.writeMeta(aid, it) }

        for (index in pagesToCopy(src, dst)) {
            if (isStopped) throw CancellationException("迁移被取消")
            val srcModel = src.pages[index] ?: continue
            // 目标有同名但尺寸不符 → 上次留下的半成品，先删掉再写
            if (dst.pages.containsKey(index)) target.deletePage(aid, index, dst.pages[index])

            val sink = target.openDirectSink(aid, index)
                ?: throw IOException("第 $index 页建不出文件 aid=$aid")
            try {
                source.copyPageTo(srcModel, sink.output)
            } catch (e: Exception) {
                sink.abort()
                throw e
            }
            // ⚠️ 这里走的是**直写**（不经 `.part` → 改名），所以「拷了一半被杀」留下的
            // 会是一个半截的 `page_%05d.img`，不是 `.part`。它是安全的，因为：
            // ① 迁移成功之前 `store` 一直指向源，阅读器读不到目标；
            // ② 那个半截文件的尺寸必然对不上源，**下面的复核会不过**，于是不删源。
            // 代价只有：中断期间用文件管理器翻目标文件夹会看到一张坏图。
            if (!sink.commit()) throw IOException("第 $index 页落盘失败 aid=$aid")
        }

        // ★ 复核通过才删源
        val verify = target.scan(aid)
        if (!targetMatchesSource(src, verify)) {
            throw IOException("目标复核没过 aid=$aid（meta 或页对不上）")
        }
        source.deleteAlbum(aid)
    }

    /**
     * `rootId` 相同 = 同一块物理卷。
     *
     * ⚠️ 这是**启发式**：`primary` 是内部存储的约定 id，不是 API 保证。
     * 私有目录（`filesDir`）一定在内部存储上，所以它等价于 `primary`。
     */
    private fun sameVolume(source: DownloadStore, target: DownloadStore): Boolean =
        volumeIdOf(source) == volumeIdOf(target)

    private fun volumeIdOf(store: DownloadStore): String = when (store) {
        is TreeStore -> DocumentsContract.getTreeDocumentId(store.treeUri).substringBefore(':')
        else -> "primary"
    }

    private fun releaseGrant(treeUri: String) {
        runCatching {
            applicationContext.contentResolver.releasePersistableUriPermission(
                Uri.parse(treeUri),
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
    }

    private fun progress(done: Int, total: Int, title: String?) = workDataOf(
        KEY_DONE to done,
        KEY_TOTAL to total,
        KEY_TITLE to title.orEmpty(),
    )

    /**
     * 失败 = **保留 pending**。
     *
     * 界面上显示失败原因，给「重试」和「放弃迁移」两个出口 —— 自动放弃等于
     * 把用户选的目录静默丢掉，那比失败更糟。
     */
    private fun fail(message: String): Result {
        // 迁移失败 = 下载内容分裂在两处、闸门关死、用户自助无门 —— 错误日志的判据五问全过。
        // 这一处是**所有**迁移失败的出口，所以只记这里一处。
        // ⚠️ 不走 `Thread` 的未捕获处理器：Worker 的失败是 `Result.failure`，不是抛异常。
        ErrorLog.record("DownloadMigration", IllegalStateException(message))
        return Result.failure(workDataOf(KEY_ERROR to message))
    }

    companion object {
        private const val TAG = "DownloadMigration"

        /** ⚠️ unique work 的名字。设置页订阅进度用的也是它。 */
        const val UNIQUE_NAME = "download-migration"

        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"
        const val KEY_TITLE = "title"
        const val KEY_ERROR = "error"

        /**
         * 入队。`REPLACE` 是有意的：重复点「重试」时应该重跑，
         * 而不是因为 KEEP 看到有个失败的 work 就丢掉请求。
         */
        fun enqueue(context: Context) {
            val request: OneTimeWorkRequest = OneTimeWorkRequestBuilder<DownloadMigrationWorker>().build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(UNIQUE_NAME, ExistingWorkPolicy.REPLACE, request)
        }
    }
}
