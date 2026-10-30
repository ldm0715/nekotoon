package com.nekotoon.app.ui.common

/**
 * 合集整体进度 `0f..1f`：把「读到第几话」和「这一话读到第几页」折成整部的一个比例。
 *
 * 卡片上的进度条表示**整部合集**（与普通作品的「整本」同义），不是本话百分比 ——
 * 网格卡没有第二行文字位，进度条必须自己说得清。
 *
 * 本话页码未知时按「这一话读完」算，等价于旧的 `话序 / 总话数`。
 */
fun seriesReadProgress(
    chapterIdx: Int,
    chapterPageIndex: Int?,
    chapterPageCount: Int?,
    totalChapters: Int,
): Float? {
    if (chapterIdx <= 0 || totalChapters <= 0) return null
    val withinChapter = if (chapterPageIndex != null && chapterPageCount != null && chapterPageCount > 0) {
        (chapterPageIndex + 1).toFloat() / chapterPageCount
    } else {
        1f
    }
    return ((chapterIdx - 1 + withinChapter) / totalChapters).coerceIn(0f, 1f)
}
