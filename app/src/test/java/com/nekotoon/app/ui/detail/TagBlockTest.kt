package com.nekotoon.app.ui.detail

import com.nekotoon.app.ui.common.fitInLines
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * [fitInLines] 的单测。
 *
 * 它是「标签块要不要显示『展开』」这个判断的全部依据 —— 算错了要么该出现的不出现，
 * 要么点开发现一个标签都没多出来。而 Compose 侧验不了它（没有 UI 测试基建），
 * 所以把它抽成纯函数在这里测。
 *
 * 数值都是 px，量纲不重要，只要彼此一致。
 */
class TagBlockTest {

    private val gap = 8f
    private val line = 100f

    @Test
    fun `三个短标签两行放得下就返回全部`() {
        // 每行 2 个（30+8+30=68），第三个落到第二行
        assertEquals(3, fitInLines(listOf(30f, 30f, 30f), gap, line, maxLines = 2))
    }

    @Test
    fun `一行装得下就返回全部`() {
        assertEquals(3, fitInLines(listOf(20f, 20f, 20f), gap, line, maxLines = 2))
    }

    @Test
    fun `恰好卡在行宽边界算放得下`() {
        // 30 + 8 + 30 + 8 + 24 = 100，正好等于行宽，不该判为溢出
        assertEquals(3, fitInLines(listOf(30f, 30f, 24f), gap, line, maxLines = 1))
    }

    @Test
    fun `多出一个像素就换行`() {
        assertEquals(2, fitInLines(listOf(30f, 30f, 25f), gap, line, maxLines = 1))
    }

    @Test
    fun `跨到第三行时只返回前两行放下的`() {
        // 每行放两个（30+8+30=68，再加第三个 38 就 106 超了），两行共 4 个
        val widths = listOf(30f, 30f, 30f, 30f, 30f, 30f)
        assertEquals(4, fitInLines(widths, gap, line, maxLines = 2))
    }

    @Test
    fun `单个元素比整行还宽也独占一行`() {
        // 返回 1 而不是 0 —— 返回 0 会让调用方渲染出一个空的标签块
        assertEquals(1, fitInLines(listOf(500f), gap, line, maxLines = 2))
    }

    @Test
    fun `超宽元素在 maxLines 为 1 时仍占住唯一的一行`() {
        // 换行解决不了它超宽，只会把它自己挤掉
        assertEquals(1, fitInLines(listOf(500f), gap, line, maxLines = 1))
    }

    @Test
    fun `超宽元素之后的行仍然继续排`() {
        // 第一个占满一行，第二个开始新的一行
        assertEquals(2, fitInLines(listOf(500f, 20f), gap, line, maxLines = 2))
    }

    @Test
    fun `maxLines 为 0 时返回 0`() {
        assertEquals(0, fitInLines(listOf(20f, 20f), gap, line, maxLines = 0))
    }

    @Test
    fun `可用宽为 0 时返回 0`() {
        assertEquals(0, fitInLines(listOf(20f, 20f), gap, 0f, maxLines = 2))
    }

    @Test
    fun `空列表返回 0`() {
        assertEquals(0, fitInLines(emptyList(), gap, line, maxLines = 2))
    }

    // ---------- reservedOnLastLine：给行尾的「+N」留位 ----------

    @Test
    fun `默认不留位时与改动前完全一致`() {
        assertEquals(2, fitInLines(listOf(30f, 30f, 30f), gap, line, maxLines = 1))
        assertEquals(4, fitInLines(listOf(30f, 30f, 30f, 30f, 30f, 30f), gap, line, maxLines = 2))
    }

    @Test
    fun `最后一行放得下但放不下保留量时少放一个`() {
        // 单行：30 + 8 + 30 = 68 <= 100，本来放得下两个。
        // 留 40 给指示胶囊后只剩 60，第二个塞不进去。
        assertEquals(
            1,
            fitInLines(listOf(30f, 30f, 30f), gap, line, maxLines = 1, reservedOnLastLine = 40f),
        )
    }

    @Test
    fun `保留量只扣最后一行，前面的行不受影响`() {
        // 两行、六个 30：本来每行两个共四个。留位后第二行只能放一个，总共三个。
        assertEquals(
            3,
            fitInLines(
                listOf(30f, 30f, 30f, 30f, 30f, 30f),
                gap,
                line,
                maxLines = 2,
                reservedOnLastLine = 40f,
            ),
        )
    }

    @Test
    fun `最后一行本来就放不下下一个时保留量不改变结果`() {
        // 单行 100：40 + 8 + 70 = 118 > 100，第二个元素本来就没戏。
        // 再扣掉 5 的保留量也还是没戏，结果应该一模一样。
        assertEquals(1, fitInLines(listOf(40f, 70f), gap, line, maxLines = 1))
        assertEquals(
            1,
            fitInLines(listOf(40f, 70f), gap, line, maxLines = 1, reservedOnLastLine = 5f),
        )
    }

    @Test
    fun `保留量比整行还宽也不会退化成 0`() {
        // 每行的第一个元素永远留在该行，不因为超宽而被挤掉 ——
        // 退化成 0 会让调用方渲染出一个空的标签块
        assertEquals(
            1,
            fitInLines(listOf(30f, 30f), gap, line, maxLines = 1, reservedOnLastLine = 500f),
        )
    }

    @Test
    fun `保留量比整行还宽时仍占满前面的行`() {
        // 第一行不受保留量影响，照常放两个；第二行只放得下第一个元素
        assertEquals(
            3,
            fitInLines(
                listOf(30f, 30f, 30f, 30f),
                gap,
                line,
                maxLines = 2,
                reservedOnLastLine = 500f,
            ),
        )
    }

    @Test
    fun `三行折叠时前两行不受留位影响，第三行按留位截断`() {
        // 每行放两个（30+8+30=68），8 个标签排 4 行；maxLines = 3 不留位能放 6 个
        val widths = List(8) { 30f }
        assertEquals(6, fitInLines(widths, gap, line, maxLines = 3))
        // 第三行留 40 给 +N 后只能放 1 个，总共 2 + 2 + 1 = 5 个
        assertEquals(5, fitInLines(widths, gap, line, maxLines = 3, reservedOnLastLine = 40f))
    }
}
