package com.nekotoon.app.ui.search

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 查询串的记号插入。选区一律用 `(start, end)` 两个 Int 表示，无选中时相等。
 */
class SearchQueryTest {

    @Test
    fun `前缀式有选中就包在后面`() {
        val edit = insertQueryToken("aa 3D", 3, 5, QueryToken.TAGS)
        assertEquals("aa tags:3D", edit.text)
        // 光标停在插入内容之后
        assertEquals("aa tags:3D".length, edit.cursor)
    }

    @Test
    fun `前缀式没选中就只插记号`() {
        val edit = insertQueryToken("aa ", 3, 3, QueryToken.TAGS)
        assertEquals("aa tags:", edit.text)
        assertEquals("aa tags:".length, edit.cursor)
    }

    @Test
    fun `减号走的是同一条前缀式`() {
        val edit = insertQueryToken("aa 3D", 3, 5, QueryToken.EXCLUDE)
        assertEquals("aa -3D", edit.text)
    }

    @Test
    fun `成对式有选中就包起来`() {
        val edit = insertQueryToken("aa 3D", 3, 5, QueryToken.PAREN)
        assertEquals("aa (3D)", edit.text)
        // 光标在右括号之后
        assertEquals("aa (3D)".length, edit.cursor)
    }

    @Test
    fun `引号也是成对式`() {
        val edit = insertQueryToken("作者 x", 3, 4, QueryToken.QUOTE)
        assertEquals("作者 \"x\"", edit.text)
    }

    /** 这是成对式和前缀式的**唯一**差别：没选中时落一对空的，光标得进中间。 */
    @Test
    fun `成对式没选中时落一对空的 光标在中间`() {
        val edit = insertQueryToken("aa ", 3, 3, QueryToken.PAREN)
        assertEquals("aa ()", edit.text)
        assertEquals(4, edit.cursor)
    }

    @Test
    fun `连接词插在选中之后 选中内容保留`() {
        val edit = insertQueryToken("aa bb", 3, 5, QueryToken.OR)
        assertEquals("aa bb OR ", edit.text)
        assertEquals("aa bb OR ".length, edit.cursor)
    }

    /**
     * ⚠️ 原串末尾已经有空格时会出现两个 —— **这是有意的**，不智能合并。
     * 多一个空格在站点语法里无害（空格就是 AND），而猜「要不要补」更容易猜错。
     */
    @Test
    fun `连接词没选中时插在光标处 不合并已有空格`() {
        val edit = insertQueryToken("aa ", 3, 3, QueryToken.OR)
        assertEquals("aa  OR ", edit.text)
        assertEquals(7, edit.cursor)
    }

    /** 插在中间时，原串光标的**前后**都得留着 —— `bb` 不能因为插入而丢。 */
    @Test
    fun `插在串中间不吞掉两边的词`() {
        val edit = insertQueryToken("aa cc", 3, 3, QueryToken.OR)
        // 光标前面那一位本来就是空格，又加上 `OR` 自己的前导空格 —— 两个都不合并
        assertEquals("aa  OR cc", edit.text)
        assertEquals(7, edit.cursor)
    }

    @Test
    fun `越界的选区被夹回串长以内`() {
        val edit = insertQueryToken("aa", 0, 99, QueryToken.EXCLUDE)
        assertEquals("-aa", edit.text)
        assertEquals(3, edit.cursor)
    }

    /** 那排键的顺序就是这里的顺序，别漏掉任何一枚。 */
    @Test
    fun `八枚记号俱全`() {
        assertEquals(
            listOf(
                "空格 且", "- 排除", "OR 或", "( ) 分组",
                "\" \" 严格", "tags: 标签", "title: 标题", "uid: 作者",
            ),
            QueryToken.entries.map { it.label },
        )
    }

    /** 空格和 `OR` 一样是分隔符：插在选区之后、不替换它。 */
    @Test
    fun `空格插在选中之后`() {
        val edit = insertQueryToken("aa bb", 3, 5, QueryToken.SPACE)
        assertEquals("aa bb ", edit.text)
        assertEquals(6, edit.cursor)
    }

    /** ⚠️ 但它**不补两侧空格**（那只有 `OR` 要）—— 否则会变成三个空格。 */
    @Test
    fun `空格不补两侧`() {
        val edit = insertQueryToken("aa", 2, 2, QueryToken.SPACE)
        assertEquals("aa ", edit.text)
    }

    /** 标签带作用说明，插进串里的**只有记号本身** —— 两者不能混。 */
    @Test
    fun `键上的说明不参与拼装`() {
        val edit = insertQueryToken("", 0, 0, QueryToken.TAGS)
        assertEquals("tags:", edit.text)
    }
}
