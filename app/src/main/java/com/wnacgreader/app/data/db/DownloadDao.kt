package com.wnacgreader.app.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
abstract class DownloadDao {

    @Upsert
    abstract suspend fun upsert(download: DownloadEntity)

    @Query("SELECT * FROM downloads WHERE aid = :aid")
    abstract fun observe(aid: Long): Flow<DownloadEntity?>

    /** 书架「缓存下载」tab：进行中的排前面，其余按更新时间倒序。 */
    @Query(
        """
        SELECT * FROM downloads
        ORDER BY
            CASE status WHEN 'RUNNING' THEN 0 WHEN 'QUEUED' THEN 1 WHEN 'PAUSED' THEN 2 ELSE 3 END,
            updatedAt DESC
        """,
    )
    abstract fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE aid = :aid")
    abstract suspend fun get(aid: Long): DownloadEntity?

    @Query("DELETE FROM downloads WHERE aid = :aid")
    abstract suspend fun delete(aid: Long)

    /** 只更新进度，避免和 UI 侧的状态写入互相覆盖。 */
    @Query(
        """
        UPDATE downloads SET doneCount = :doneCount, pageCount = :pageCount,
               bytes = :bytes, updatedAt = :at
        WHERE aid = :aid
        """,
    )
    abstract suspend fun updateProgress(aid: Long, doneCount: Int, pageCount: Int, bytes: Long, at: Long)

    /**
     * 应用冷启动时把残留的 RUNNING 改回 QUEUED（「排队中」）。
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
