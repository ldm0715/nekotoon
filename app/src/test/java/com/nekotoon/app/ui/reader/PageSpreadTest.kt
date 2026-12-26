package com.nekotoon.app.ui.reader

import com.nekotoon.app.data.prefs.ReaderMode
import com.nekotoon.app.ui.theme.WindowWidth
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

    // ---------- 宽屏下的排版提升 ----------

    @Test
    fun `宽屏下单页自动升为对开`() {
        assertEquals(
            ReaderMode.DOUBLE,
            effectiveReaderMode(ReaderMode.SINGLE, WindowWidth.EXPANDED),
        )
    }

    @Test
    fun `其余档位与其余模式的排版原样不动`() {
        // 窄屏（手机 + 平板竖持）都不提升 —— 逐像素不变。
        assertEquals(ReaderMode.SINGLE, effectiveReaderMode(ReaderMode.SINGLE, WindowWidth.COMPACT))
        // 纵向连续滚动没有左右之分，任何档位都不提升。
        assertEquals(ReaderMode.VERTICAL, effectiveReaderMode(ReaderMode.VERTICAL, WindowWidth.EXPANDED))
        assertEquals(ReaderMode.VERTICAL, effectiveReaderMode(ReaderMode.VERTICAL, WindowWidth.COMPACT))
        // 本来就是对开的，不受影响。
        assertEquals(ReaderMode.DOUBLE, effectiveReaderMode(ReaderMode.DOUBLE, WindowWidth.COMPACT))
        assertEquals(ReaderMode.DOUBLE, effectiveReaderMode(ReaderMode.DOUBLE, WindowWidth.EXPANDED))
    }

    @Test
    fun `升为对开后原来那一页仍然看得见`() {
        // 档位切换（旋转 / 拖窗口）时唯一的用户可见契约：切过去之后不该跳到别的页。
        // 首屏独占那条规则下，「第 0 页单独一屏」正是最容易破坏它的地方。
        for (count in 1..20) {
            for (page in 0 until count) {
                val spread = spreadOf(page)
                val first = firstPageOfSpread(spread)
                val second = secondPageOfSpread(spread, count)
                assertTrue(
                    "第 $page 页（共 $count 页）在对开下不在第 $spread 屏里",
                    page == first || page == second,
                )
            }
        }
    }

    @Test
    fun tabletSinglePageOverrideSurvivesResizing() {
        WindowWidth.entries.forEach { width ->
            assertEquals(ReaderMode.SINGLE, effectiveReaderMode(ReaderMode.FIXED_SINGLE, width))
        }
        assertEquals(ReaderMode.SINGLE, effectiveReaderMode(ReaderMode.SINGLE, WindowWidth.MEDIUM))
    }

    @Test
    fun widePortraitTabletKeepsAutoSingleAndRespectsExplicitModes() {
        for (mode in ReaderMode.entries) {
            val expected = if (mode == ReaderMode.FIXED_SINGLE) ReaderMode.SINGLE else mode
            assertEquals(expected, effectiveReaderMode(mode, WindowWidth.EXPANDED, tabletPortrait = true))
        }
        assertEquals(ReaderMode.DOUBLE, effectiveReaderMode(ReaderMode.SINGLE, WindowWidth.EXPANDED))
    }

    @Test
    fun onlyLandscapeTabletsNarrowTheScrollingColumn() {
        assertEquals(712, verticalPageWidthDp(1138, 712, tablet = true))
        assertEquals(712, verticalPageWidthDp(712, 1138, tablet = true))
        assertEquals(914, verticalPageWidthDp(914, 411, tablet = false))
        assertEquals(411, verticalPageWidthDp(411, 914, tablet = false))
    }

    @Test
    fun centeredCoverRespondsOnlyInsideTheMiddleHalf() {
        for (rtl in listOf(false, true)) {
            fun hit(fraction: Float) = spreadPageAt(fraction, 0, null, rtl, centerSingle = true)
            assertNull(hit(0.24f))
            assertEquals(0, hit(0.25f))
            assertEquals(0, hit(0.51f))
            assertEquals(0, hit(0.75f))
            assertNull(hit(0.76f))
        }
    }

    @Test
    fun pairedPagesAndPhoneCoversRetainTheirReadingDirection() {
        for (rtl in listOf(false, true)) {
            val firstHalf = if (rtl) 0.8f else 0.2f
            val secondHalf = 1f - firstHalf
            assertEquals(0, spreadPageAt(firstHalf, 0, null, rtl, centerSingle = false))
            assertNull(spreadPageAt(secondHalf, 0, null, rtl, centerSingle = false))
            assertEquals(1, spreadPageAt(firstHalf, 1, 2, rtl, centerSingle = false))
            assertEquals(2, spreadPageAt(secondHalf, 1, 2, rtl, centerSingle = false))
        }
    }

    @Test
    fun seekPreviewAndDestinationUseTheSamePage() {
        val single = ReaderPageSteps(48, double = false)
        assertEquals("25 / 48", single.label(single.pageAt(0.5f)))
        val paired = ReaderPageSteps(48, double = true)
        assertEquals("1 / 48", paired.label(paired.pageAt(0f)))
        assertEquals("24–25 / 48", paired.label(paired.pageAt(0.5f)))
        assertEquals("48 / 48", paired.label(paired.pageAt(1f)))
        assertEquals("46–47 / 48", paired.labelSample())
        val odd = ReaderPageSteps(49, double = true)
        assertEquals("48–49 / 49", odd.label(odd.pageAt(1f)))
        assertEquals(1f, odd.fractionOf(47), 0f)
    }

    @Test
    fun sliderRoundTripsThroughEveryVisiblePage() {
        for (count in 1..50) {
            for (double in listOf(false, true)) {
                val steps = ReaderPageSteps(count, double)
                assertEquals(0f, steps.fractionOf(0), 0f)
                assertEquals(0, steps.pageAt(-1f))
                assertEquals(steps.pageAt(1f), steps.pageAt(2f))
                for (page in 0 until count) {
                    val target = steps.pageAt(steps.fractionOf(page))
                    val expected = if (double) firstPageOfSpread(spreadOf(page)) else page
                    assertEquals(expected, target)
                    assertEquals(steps.label(page), steps.label(target))
                }
            }
        }
    }
}
