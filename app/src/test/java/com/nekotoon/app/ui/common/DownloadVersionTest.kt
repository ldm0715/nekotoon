package com.nekotoon.app.ui.common

import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.data.api.dto.AlbumDetail
import com.nekotoon.app.data.api.dto.ChapterBrief
import com.nekotoon.app.data.db.DownloadEntity
import com.nekotoon.app.data.db.DownloadStatus
import com.nekotoon.app.data.db.DownloadVersion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadVersionTest {
    @Test
    fun listDetailAndChapterSupportTheSameFourChoices() {
        val styles = listOf("default", "lighting")
        val list = AlbumBrief(1, "", "", has_mtr = true, mcolor_styles = styles).downloadSource()
        val detail = AlbumDetail(1, "", "", has_mtr = true, mcolor_styles = styles).downloadSource()
        val chapter = ChapterBrief(1, has_mtr = true, mcolor_styles = styles).downloadSource()
        assertEquals(list, detail)
        assertEquals(detail, chapter)
        for (translated in listOf(false, true)) {
            for (style in listOf(null, "default", "lighting")) {
                val choice = DownloadVersion(translated, style)
                assertEquals(choice, list.resolve(choice))
            }
        }
    }

    @Test
    fun mixedChaptersKeepOnlyCompletedAssetsAndNeverChangeStyles() {
        val chosen = DownloadVersion(true, "lighting")
        val original = ChapterBrief(1).downloadSource()
        val textOnly = ChapterBrief(2, has_mtr = true, has_mcolor = true).downloadSource()
        val colorOnly = ChapterBrief(3, has_mcolor = true, mcolor_style = "lighting").downloadSource()
        assertEquals(DownloadVersion(), original.resolve(chosen))
        assertEquals(listOf("default"), textOnly.styles)
        assertEquals(DownloadVersion(true), textOnly.resolve(chosen))
        assertEquals(DownloadVersion(false, "lighting"), colorOnly.resolve(chosen))
        val unmade = AlbumDetail(4, "", "", mtr = true, mcolor = true).downloadSource()
        assertEquals(DownloadVersion(), unmade.resolve(chosen))
    }

    @Test
    fun fallbackOnlyMentionsTheMissingPartOfTheSelection() {
        val chapters = listOf(
            ChapterBrief(1, has_mtr = true, has_mcolor = true).downloadSource(),
            ChapterBrief(2, has_mtr = true).downloadSource(),
            ChapterBrief(3).downloadSource(),
        )
        assertNull(chapters.fallbackMessage(DownloadVersion()))
        assertNull(chapters.take(1).fallbackMessage(DownloadVersion(true, "default")))
        assertEquals("2 话没有厚涂，使用原画", chapters.fallbackMessage(DownloadVersion(colorStyle = "default")))
        assertEquals("1 话没有译文，使用原文", chapters.fallbackMessage(DownloadVersion(translated = true)))
        assertEquals("2 话缺少部分版本，用原画或原文补齐", chapters.fallbackMessage(DownloadVersion(true, "default")))
    }

    @Test
    fun missingColorAndTextAcrossDifferentChaptersCountEachChapterOnce() {
        val chapters = listOf(
            ChapterBrief(1, has_mtr = true).downloadSource(),
            ChapterBrief(2, mcolor_styles = listOf("lighting")).downloadSource(),
        )
        assertEquals("2 话缺少部分版本，用原画或原文补齐", chapters.fallbackMessage(DownloadVersion(true, "lighting")))
    }

    @Test
    fun legacyEntriesKeepTheirStatusAndAiDownloadsShowTheSelectedVersion() {
        val row = DownloadEntity(1, "", "", 12, 0, DownloadStatus.PAUSED)
        assertEquals("等待下载", row.statusText())
        val pending = row.copy(version = DownloadVersion(true, "lighting"))
        assertTrue(pending.statusText().contains("上色 · 光影 / AI 翻译"))
        val saving = pending.copy(status = DownloadStatus.RUNNING, doneCount = 12)
        assertTrue(saving.savingAi)
        assertTrue(saving.statusText().startsWith("正在保存 AI 版本"))
    }
}
