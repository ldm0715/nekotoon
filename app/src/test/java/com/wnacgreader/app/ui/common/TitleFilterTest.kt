package com.wnacgreader.app.ui.common

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** `titleMatches` 是纯函数，书架两列和「全选」都依赖它的语义。 */
class TitleFilterTest {

    @Test
    fun `空串与全空白表示不过滤`() {
        assertTrue(titleMatches("任意标题", ""))
        assertTrue(titleMatches("任意标题", "   "))
        assertTrue(titleMatches("任意标题", "\t\n"))
    }

    @Test
    fun `空白包围的词按去掉空白后匹配`() {
        assertTrue(titleMatches("任意标题", "  任意  "))
        assertFalse(titleMatches("任意标题", "  别的  "))
    }

    @Test
    fun `子串匹配而不是前缀匹配`() {
        assertTrue(titleMatches("[漢化] 恋雨", "恋雨"))
        assertFalse(titleMatches("[漢化] 恋雨", "漢化组"))
    }

    @Test
    fun `大小写不敏感`() {
        assertTrue(titleMatches("LOVE Plus", "love"))
        assertTrue(titleMatches("love plus", "PLUS"))
        assertTrue(titleMatches("Love Plus", "LoVe pLuS"))
    }

    @Test
    fun `匹配不上就是匹配不上`() {
        assertFalse(titleMatches("恋雨", "晴天"))
        assertFalse(titleMatches("", "任意"))
    }

    /** 空标题只有在「不筛」时才命中，否则每一行空标题都会混进搜索结果。 */
    @Test
    fun `空标题只在不过滤时命中`() {
        assertTrue(titleMatches("", ""))
        assertFalse(titleMatches("", "任意"))
    }
}
