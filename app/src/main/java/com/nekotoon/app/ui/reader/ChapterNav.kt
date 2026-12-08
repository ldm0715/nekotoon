package com.nekotoon.app.ui.reader

import com.nekotoon.app.data.api.dto.ChapterBrief
import com.nekotoon.app.data.db.DownloadEntity
import com.nekotoon.app.data.db.DownloadStatus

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
    /** 上一话/下一话的话序（> 0 时有效，用于识别不连续跳话） */
    val prevIdx: Int? = null,
    val nextIdx: Int? = null,
    /** 当前导航链是否仅基于本地已缓存章节 */
    val localOnly: Boolean = false,
) {
    val hasPrevGap: Boolean
        get() = prevIdx != null && prevIdx > 0 && idx > 0 && idx - prevIdx > 1

    val hasNextGap: Boolean
        get() = nextIdx != null && nextIdx > 0 && idx > 0 && nextIdx - idx > 1
}

/**
 * 从章节列表推出 [aid] 的位置与相邻两话。列表不在里面时返回 `null`。
 *
 * 按话序排；话序缺失（0）的保持原顺序排在后面。离线或缓存模式下列表只有已缓存的几话，
 * 相邻就是相邻的已缓存章节，并带上真实话序供跳话提示。
 */
internal fun seriesNavOf(
    sid: Long,
    chapters: List<ChapterBrief>,
    aid: Long,
    total: Int = 0,
    localOnly: Boolean = false,
): SeriesNav? {
    val sorted = chapters.sortedBy { if (it.idx > 0) it.idx else Int.MAX_VALUE }
    val i = sorted.indexOfFirst { it.id == aid }
    if (i < 0) return null
    val current = sorted[i]
    val prev = sorted.getOrNull(i - 1)
    val next = sorted.getOrNull(i + 1)
    return SeriesNav(
        sid = sid,
        idx = current.idx.takeIf { it > 0 } ?: (i + 1),
        total = maxOf(total, sorted.size),
        title = current.title,
        prevAid = prev?.id,
        nextAid = next?.id,
        prevIdx = prev?.idx?.takeIf { it > 0 },
        nextIdx = next?.idx?.takeIf { it > 0 },
        localOnly = localOnly,
    )
}

/**
 * 计算两话之间未缓存的缺口文案；连续或话序无效时返回 `null`。
 * 支持正序与倒序传入（内部按较小/较大话序归一）。
 */
internal fun chapterGapLabel(aIdx: Int, bIdx: Int): String? {
    if (aIdx <= 0 || bIdx <= 0) return null
    val low = minOf(aIdx, bIdx)
    val high = maxOf(aIdx, bIdx)
    val missingStart = low + 1
    val missingEnd = high - 1
    return when {
        missingStart > missingEnd -> null
        missingStart == missingEnd -> "第 $missingStart 话未下载"
        else -> "第 $missingStart-$missingEnd 话未下载"
    }
}

/** 拉动切话提示文案：不连续时直接报目标话序，避免静默跳话。 */
internal fun chapterPullHint(nav: SeriesNav?, next: Boolean, armed: Boolean): String {
    val action = if (armed) "松手" else "继续拉动"
    return when {
        next && nav?.hasNextGap == true -> "${action}跳至第 ${nav.nextIdx} 话"
        !next && nav?.hasPrevGap == true -> "${action}跳至第 ${nav.prevIdx} 话"
        next -> "${action}进入下一话"
        else -> "${action}进入上一话"
    }
}

/** 章节结尾卡上一话按钮文案。 */
internal fun chapterEndPrevLabel(nav: SeriesNav): String =
    if (nav.hasPrevGap) "第 ${nav.prevIdx} 话" else "上一话"

/** 章节结尾卡下一话按钮文案。 */
internal fun chapterEndNextLabel(nav: SeriesNav): String =
    if (nav.hasNextGap) "第 ${nav.nextIdx} 话" else "下一话"

/** 章节结尾卡底部提示语：区分连续、跳话、本地缓存末尾与全集最新一话。 */
internal fun chapterEndHint(nav: SeriesNav): String = when {
    nav.nextAid != null && nav.hasNextGap -> {
        val gap = chapterGapLabel(nav.idx, nav.nextIdx!!)
        if (gap != null) "$gap，继续拉动将跳至第 ${nav.nextIdx} 话"
        else "继续拉动跳至第 ${nav.nextIdx} 话"
    }
    nav.nextAid != null -> "继续拉动进入下一话"
    nav.localOnly && nav.total > 0 && nav.idx > 0 && nav.idx < nav.total ->
        "已是最后下载的一话（后续章节未下载）"
    else -> "已是最新一话"
}

/** 阅读器底栏的独立话序标签（不随工作场合模式被脱敏）。 */
internal fun readerChapterBadge(nav: SeriesNav?): String? {
    if (nav == null || nav.idx <= 0) return null
    return if (nav.total > 0) "第 ${nav.idx}/${nav.total} 话" else "第 ${nav.idx} 话"
}

/**
 * 阅读器底栏的作品标题：合集模式下剥掉下载表拼接出的「合集名 · 第 N 话」重复前缀，
 * 避免与 [readerChapterBadge] 拼出重复的话序。
 */
internal fun readerCleanTitle(nav: SeriesNav?, albumTitle: String, seriesTitle: String): String {
    if (nav == null) return albumTitle
    var cleaned = nav.title.ifBlank { albumTitle }.trim()
    val seriesPrefix = seriesTitle.trim()
    if (seriesPrefix.isNotBlank() && cleaned.startsWith("$seriesPrefix · ")) {
        cleaned = cleaned.removePrefix("$seriesPrefix · ").trim()
    }
    if (nav.idx > 0) {
        val chapterPrefix = "第 ${nav.idx} 话"
        if (cleaned.startsWith(chapterPrefix)) {
            cleaned = cleaned.removePrefix(chapterPrefix)
                .trimStart(' ', '·', '・', '-', '：', ':')
                .trim()
        }
    }
    return cleaned.ifBlank { seriesPrefix.ifBlank { albumTitle } }
}

/**
 * 离线目录兜底：从本地下载表筛出已缓存完成的章节并按话序排好，供阅读器目录与详情页离线态使用。
 */
internal fun offlineChaptersOf(rows: List<DownloadEntity>): List<ChapterBrief> =
    rows.filter { it.status == DownloadStatus.DONE }
        .sortedWith(compareBy({ if (it.chapterIdx > 0) it.chapterIdx else Int.MAX_VALUE }, { it.aid }))
        .map {
            ChapterBrief(
                id = it.aid,
                title = it.title,
                cover = it.cover,
                idx = it.chapterIdx,
                pages = it.pageCount,
            )
        }

