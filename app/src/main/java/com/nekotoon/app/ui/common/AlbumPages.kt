package com.nekotoon.app.ui.common

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.ui.graphics.vector.ImageVector

/** 合集的标识图标。封面胶囊、详情页、章节目录共用这一个。 */
val SeriesIcon: ImageVector get() = Icons.AutoMirrored.Outlined.LibraryBooks

/** 封面左上胶囊的图标：合集才有。 */
fun seriesIconOf(isSeries: Boolean): ImageVector? = if (isSeries) SeriesIcon else null

/**
 * 页数的唯一写法：普通作品 `24P`，合集 `5话`（合集的 `pages` 是话数）。
 * 0 返回 `null`，调用方整块不显示。
 */
fun pagesLabel(pages: Int, isSeries: Boolean): String? = when {
    pages <= 0 -> null
    isSeries -> "${pages}话"
    else -> "${pages}P"
}

/** 合集连载状态。1 连载中 / 2 完结，其余不显示（同官方 `SeriesTags`）。 */
fun seriesStatusLabel(status: Int): String? = when (status) {
    1 -> "连载中"
    2 -> "完结"
    else -> null
}

/** 可以在这些字符后面切开标题：再往后才是每一话自己的那部分 */
private const val TITLE_BREAKS = " 　·・-—_|:：,，、)）]】>》"

/** 标题开头的话序（「第12话」「Ch.12」「#12」「12.」），我们自己会写「第 N 话」，去掉免得重复 */
private val LEADING_CHAPTER_NO = Regex(
    """^\s*(第\s*\d+\s*[话話章回集卷]|[Cc]h(apter)?\.?\s*\d+|#\s*\d+|\d+\s*[.、:：-])\s*""",
)

/**
 * 每一话的「副标题」：章节标题去掉大家共有的那一截（通常就是合集名）和开头的话序。
 *
 * 共有部分取所有章节标题的最长公共前缀，**只在分隔符处切**，免得「第1话」「第10话」
 * 被切成「0话」；合集标题本身是前缀时也一并去掉（只有一话时靠它）。
 * 剩下为空就是空串，调用方整块不显示。
 */
fun chapterSubtitles(titles: Map<Long, String>, seriesTitle: String): Map<Long, String> {
    val all = titles.values.filter { it.isNotBlank() }
    val common = if (all.size >= 2) breakablePrefix(all) else ""
    return titles.mapValues { (_, raw) ->
        var rest = raw
        if (seriesTitle.isNotBlank() && rest.startsWith(seriesTitle)) rest = rest.removePrefix(seriesTitle)
        else if (common.isNotEmpty()) rest = rest.removePrefix(common)
        rest = rest.trimStart { it in TITLE_BREAKS }
        rest = LEADING_CHAPTER_NO.replace(rest, "")
        rest.trim { it in TITLE_BREAKS }
    }
}

/** 最长公共前缀，退到最后一个分隔符为止（含分隔符）。 */
private fun breakablePrefix(titles: List<String>): String {
    val first = titles.first()
    var end = first.length
    titles.drop(1).forEach { t ->
        var i = 0
        while (i < end && i < t.length && t[i] == first[i]) i++
        end = i
    }
    val cut = first.substring(0, end).indexOfLast { it in TITLE_BREAKS }
    return if (cut < 0) "" else first.substring(0, cut + 1)
}

/** 「第 N 话」。话序缺失（0）时写「章节」。 */
fun chapterLabel(idx: Int): String = if (idx > 0) "第 $idx 话" else "章节"
