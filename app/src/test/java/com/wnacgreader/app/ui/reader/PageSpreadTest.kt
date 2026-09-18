package com.wnacgreader.app.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 双页配对的索引换算。规则是**首屏独占**：
 * spread 0 是第 1 页单独一屏，之后才是 2-3、4-5…
 *
 * 这张表把「首屏独占」写成可执行的，因为它是这组下标运算里最容易写错的一处
 * （写成 `pageCount / 2` 会少一屏，`(pageIndex + 1) / 2` 漏掉 `- 1` 会让整本偏移一页），
 * 而且错了以后表现只是「跨页图左右对调」这种很难一眼看出的毛病。
 */
class PageSpreadTest {

    @Test
    fun `spreadCount 是首屏独占的两页分组`() {
        assertEquals(0, spreadCount(0))
        assertEquals(1, spreadCount(1))   // [0]
        assertEquals(2, spreadCount(2))   // [0] [1]
        assertEquals(2, spreadCount(3))   // [0] [1,2]
        assertEquals(3, spreadCount(4))   // [0] [1,2] [3]
        assertEquals(3, spreadCount(5))   // [0] [1,2] [3,4]
        assertEquals(4, spreadCount(6))   // [0] [1,2] [3,4] [5]
    }

    @Test
    fun `跨页内容就是首屏独占的分组`() {
        val pageCount = 6
        val layout = (0 until spreadCount(pageCount)).map { spread ->
            listOfNotNull(firstPageOfSpread(spread), secondPageOfSpread(spread, pageCount))
        }
        assertEquals(listOf(listOf(0), listOf(1, 2), listOf(3, 4), listOf(5)), layout)
    }

    @Test
    fun `首屏没有右半页`() {
        assertNull(secondPageOfSpread(0, 10))
    }

    @Test
    fun `末屏页数为奇数时没有右半页`() {
        // 4 页：[0] [1,2] [3] —— 最后一屏只剩第 4 页
        assertNull(secondPageOfSpread(spreadCount(4) - 1, 4))
        // 3 页：[0] [1,2] —— 最后一屏是满的
        assertEquals(2, secondPageOfSpread(spreadCount(3) - 1, 3))
    }

    @Test
    fun `单页作品只有一屏且无右半页`() {
        assertEquals(1, spreadCount(1))
        assertNull(secondPageOfSpread(0, 1))
        assertEquals(0, firstPageOfSpread(0))
    }

    @Test
    fun `spreadOf 与 firstPageOfSpread 互为逆运算`() {
        for (count in 1..20) {
            for (page in 0 until count) {
                val spread = spreadOf(page)
                assertEquals(spread, spreadOf(firstPageOfSpread(spread)))
            }
        }
    }

    @Test
    fun `每页都落在自己所在屏的左半页或其右邻页上`() {
        for (count in 1..20) {
            for (page in 0 until count) {
                val first = firstPageOfSpread(spreadOf(page))
                val offset = page - first
                assertTrue("第 $page 页（共 $count 页）落到了不相邻的位置 $first", offset == 0 || offset == 1)
            }
        }
    }

    @Test
    fun `每个跨页号的两页都在范围内且紧挨着`() {
        for (count in 1..20) {
            for (spread in 0 until spreadCount(count)) {
                val first = firstPageOfSpread(spread)
                assertTrue("第 $spread 屏的左半页 $first 越界（共 $count 页）", first in 0 until count)
                secondPageOfSpread(spread, count)?.let { right ->
                    assertTrue("第 $spread 屏的右半页 $right 越界（共 $count 页）", right in 0 until count)
                    assertEquals("右半页应当紧挨左半页", first + 1, right)
                }
            }
        }
    }
}
