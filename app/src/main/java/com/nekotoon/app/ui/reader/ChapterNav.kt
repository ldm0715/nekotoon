package com.nekotoon.app.ui.reader

import com.nekotoon.app.data.api.dto.ChapterBrief

/** [ReaderViewModel.openChapter] 的起始页哨兵：落在这一话的最后一页（进上一话时用）。 */
internal const val LAST_PAGE = Int.MAX_VALUE

/** 阅读器里「这一话在合集里的位置」。 */
data class SeriesNav(
    val sid: Long,
    /** 话序，从 1 开始 */
    val idx: Int,
    val total: Int,
    /** 这一话自己的标题，可能为空 */
    val title: String,
    val prevAid: Long?,
    val nextAid: Long?,
)

/**
 * 从章节列表推出 [aid] 的位置与相邻两话。列表不在里面时返回 `null`。
 *
 * 按话序排；话序缺失（0）的保持原顺序排在后面。离线兜底时列表只有已缓存的几话，
 * 相邻就是相邻的已缓存章节。
 */
internal fun seriesNavOf(sid: Long, chapters: List<ChapterBrief>, aid: Long, total: Int = 0): SeriesNav? {
    val sorted = chapters.sortedBy { if (it.idx > 0) it.idx else Int.MAX_VALUE }
    val i = sorted.indexOfFirst { it.id == aid }
    if (i < 0) return null
    val current = sorted[i]
    return SeriesNav(
        sid = sid,
        idx = current.idx.takeIf { it > 0 } ?: (i + 1),
        total = maxOf(total, sorted.size),
        title = current.title,
        prevAid = sorted.getOrNull(i - 1)?.id,
        nextAid = sorted.getOrNull(i + 1)?.id,
    )
}

