package com.nekotoon.app.ui.detail

import com.nekotoon.app.data.api.dto.ChapterBrief
import com.nekotoon.app.data.repo.ReaderPage
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class ChapterCoverTest {

    private val domains = listOf("example.com")

    @Test
    fun `未选话或非合集使用合集封面`() {
        val result = chapterCoverModel(
            chapter = null,
            seriesCover = "//t4.wnacg.download/series.webp",
            firstPage = null,
            imgDomains = domains,
        )
        assertEquals("https://t4.example.com/series.webp", result)
    }

    @Test
    fun `章节有独立封面时优先使用章节封面`() {
        val chapter = ChapterBrief(id = 10, idx = 2, cover = "//t4.wnacg.download/ch2.webp")
        val firstPage = ReaderPage(
            index = 0,
            url = "https://t4.example.com/page0.webp",
            lowQualityUrl = "https://t4.example.com/page0_lq.webp",
            width = 800,
            height = 1200,
        )
        val result = chapterCoverModel(
            chapter = chapter,
            seriesCover = "//t4.wnacg.download/series.webp",
            firstPage = firstPage,
            imgDomains = domains,
        )
        assertEquals("https://t4.example.com/ch2.webp", result)
    }

    @Test
    fun `章节无独立封面且首图已缓存本地时优先本地文件`() {
        val localFile = File("cached/0001.webp")
        val chapter = ChapterBrief(id = 10, idx = 2, cover = "")
        val firstPage = ReaderPage(
            index = 0,
            url = "",
            lowQualityUrl = null,
            width = 800,
            height = 1200,
            localModel = localFile,
        )
        val result = chapterCoverModel(
            chapter = chapter,
            seriesCover = "//t4.wnacg.download/series.webp",
            firstPage = firstPage,
            imgDomains = domains,
        )
        assertEquals(localFile, result)
    }

    @Test
    fun `章节无独立封面时使用首张预览页高速图`() {
        val chapter = ChapterBrief(id = 10, idx = 2, cover = "")
        val firstPage = ReaderPage(
            index = 0,
            url = "https://t4.example.com/page0.webp",
            lowQualityUrl = "https://t4.example.com/page0_lq.webp",
            width = 800,
            height = 1200,
        )
        val result = chapterCoverModel(
            chapter = chapter,
            seriesCover = "//t4.wnacg.download/series.webp",
            firstPage = firstPage,
            imgDomains = domains,
        )
        assertEquals("https://t4.example.com/page0_lq.webp", result)
    }

    @Test
    fun `章节无独立封面且无预览首图时兜底合集封面`() {
        val chapter = ChapterBrief(id = 10, idx = 2, cover = "")
        val result = chapterCoverModel(
            chapter = chapter,
            seriesCover = "//t4.wnacg.download/series.webp",
            firstPage = null,
            imgDomains = domains,
        )
        assertEquals("https://t4.example.com/series.webp", result)
    }
}
