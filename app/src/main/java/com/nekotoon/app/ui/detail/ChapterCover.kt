package com.nekotoon.app.ui.detail

import com.nekotoon.app.data.api.coverUrl
import com.nekotoon.app.data.api.dto.ChapterBrief
import com.nekotoon.app.data.repo.ReaderPage

/**
 * 解析详情页与章节卡的封面 model：
 * 优先当前话独立封面，其次该话首张预览页（本地优先，远程走高速图），最后兜底合集封面。
 */
internal fun chapterCoverModel(
    chapter: ChapterBrief?,
    seriesCover: String,
    firstPage: ReaderPage?,
    imgDomains: List<String>,
): Any? = when {
    chapter != null && chapter.cover.isNotBlank() -> coverUrl(chapter.cover, imgDomains)
    chapter != null && firstPage != null -> {
        firstPage.localModel
            ?: firstPage.urlFor(highSpeed = true).takeIf { it.isNotBlank() }
            ?: coverUrl(seriesCover, imgDomains)
    }
    else -> coverUrl(seriesCover, imgDomains)
}
