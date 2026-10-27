package com.nekotoon.app.ui.common

import org.junit.Assert.assertEquals
import org.junit.Test

class ChapterSubtitleTest {

    private fun subs(seriesTitle: String, vararg titles: String): List<String> =
        chapterSubtitles(titles.withIndex().associate { (i, t) -> i.toLong() to t }, seriesTitle)
            .toSortedMap().values.toList()

    @Test
    fun `去掉合集名与开头的话序`() {
        assertEquals(
            listOf("千夏学姐", "你要进军全国大赛啊"),
            subs("青之箱", "青之箱 第1话 千夏学姐", "青之箱 第2话 你要进军全国大赛啊"),
        )
    }

    @Test
    fun `合集名对不上时按公共前缀去掉，只在分隔符处切`() {
        // 「第1话」「第10话」的公共前缀是「第1」，不能切成「0话」
        assertEquals(
            listOf("开端", "转折"),
            subs("", "[汉化] 某作品 第1话 开端", "[汉化] 某作品 第10话 转折"),
        )
    }

    @Test
    fun `标题就是合集名加序号时副标题为空`() {
        assertEquals(listOf("", ""), subs("某作品", "某作品 第1话", "某作品 第2话"))
    }

    @Test
    fun `没有可去的部分时原样保留`() {
        assertEquals(listOf("开端", "转折"), subs("", "开端", "转折"))
    }
}
