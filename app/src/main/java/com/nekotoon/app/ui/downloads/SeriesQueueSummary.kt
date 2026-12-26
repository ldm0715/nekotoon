package com.nekotoon.app.ui.downloads

import com.nekotoon.app.data.db.DownloadEntity
import com.nekotoon.app.data.db.DownloadStatus
import com.nekotoon.app.ui.common.chapterLabel
import com.nekotoon.app.ui.common.savingAi

/**
 * 下载页合集卡的汇总：正在下哪一话、其余各状态几话。
 *
 * ⚠️ 队列里只剩**未下完**的条目（DONE 已经离开下载页），所以这里没有「已完成几话」。
 */
internal data class SeriesQueueSummary(
    val running: DownloadEntity?,
    val queuedCount: Int,
    val pausedCount: Int,
    val failedCount: Int,
) {
    /** 组内是否存在正在下载或排队的章节，决定合集卡主按钮显示暂停还是开始。 */
    val hasActive: Boolean get() = running != null || queuedCount > 0

    /** 卡片状态行，优先报正在下载的那一话。 */
    val text: String
        get() = when {
            running?.savingAi == true -> "${chapterLabel(running.chapterIdx)}正在保存 AI 版本"
            running != null ->
                "${chapterLabel(running.chapterIdx)}下载中 · ${running.doneCount}/${running.pageCount}"

            queuedCount > 0 -> "$queuedCount 话排队中"
            failedCount > 0 -> "$failedCount 话下载失败"
            else -> "$pausedCount 话等待下载"
        }
}

/** 队列里某一合集的各话（与 `queueCards` 的分组口径一致）。 */
internal fun seriesQueueSummary(members: List<DownloadEntity>): SeriesQueueSummary =
    SeriesQueueSummary(
        running = members.firstOrNull { it.status == DownloadStatus.RUNNING },
        queuedCount = members.count { it.status == DownloadStatus.QUEUED },
        pausedCount = members.count {
            it.status == DownloadStatus.PAUSED || it.status == DownloadStatus.CANCELLED
        },
        failedCount = members.count { it.status == DownloadStatus.FAILED },
    )
