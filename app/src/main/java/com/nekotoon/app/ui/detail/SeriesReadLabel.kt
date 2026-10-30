package com.nekotoon.app.ui.detail

import com.nekotoon.app.data.api.dto.ChapterBrief
import com.nekotoon.app.ui.common.chapterLabel

/**
 * 合集主按钮的文案：跟着**当前选中那一话**走，不是「上次读到哪」。
 *
 * 详情页的章节卡切换之后，按钮目标必须一起换 —— 否则换话没有意义。
 */
internal fun seriesReadLabel(
    /** 当前选中的那一话；章节还没加载时为 `null` */
    chapter: ChapterBrief?,
    /** 合集第一话的 id，用来区分「开始」和「继续」 */
    firstChapterId: Long?,
    /** 选中那一话读到的页（0 基）；没读过为 `null` */
    page: Int?,
): String {
    if (chapter == null) return "开始阅读"
    val label = chapterLabel(chapter.idx)
    return when {
        page != null -> "继续阅读 $label · 第 ${page + 1} 页"
        chapter.id == firstChapterId -> "开始阅读 $label"
        else -> "继续阅读 $label"
    }
}
