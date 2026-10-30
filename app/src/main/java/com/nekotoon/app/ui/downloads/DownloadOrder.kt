package com.nekotoon.app.ui.downloads

import com.nekotoon.app.data.db.QueueRow
import com.nekotoon.app.ui.common.SeriesGroup
import com.nekotoon.app.ui.common.groupBySeries

/**
 * 「全部开始 / 多选开始」的顺序：**页面卡片顺序 → 合集内按话序**。
 *
 * 合集卡在屏幕上只有一张，组内各话的顺序看不见；不能拿队列的 `updatedAt` / `aid`
 * 兜底顺序决定先下哪一话 —— 那看起来就是随机的（点「全部开始」可能先下第 3 话）。
 */
internal fun downloadOrder(queue: List<QueueRow>): List<Long> =
    groupBySeries(queue, { it.download.aid }, { it.download.seriesId }).flatMap { group ->
        when (group) {
            is SeriesGroup.Single -> listOf(group.row.download.aid)
            is SeriesGroup.Series -> group.rows
                .sortedWith(compareBy({ it.download.chapterIdx }, { it.download.aid }))
                .map { it.download.aid }
        }
    }
