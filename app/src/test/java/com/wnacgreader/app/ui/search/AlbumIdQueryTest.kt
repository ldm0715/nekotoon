package com.wnacgreader.app.ui.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlbumIdQueryTest {

    @Test
    fun `井号开头才算编号模式`() {
        assertTrue(isIdQuery("#385414"))
        assertTrue(isIdQuery("  #385414"))
        assertTrue(isIdQuery("#"))
        // 不带 # 的纯数字仍是普通关键词，不该被编号直达抢走
        assertFalse(isIdQuery("385414"))
        assertFalse(isIdQuery("wnacg385414"))
        assertFalse(isIdQuery("护士"))
        assertFalse(isIdQuery(""))
    }

    @Test
    fun `纯数字与 wnacg 前缀都能解析`() {
        assertEquals(385414L, parseIdQuery("#385414"))
        assertEquals(385414L, parseIdQuery("#wnacg385414"))
        // 前后与 # 之后、前缀之后的空白都容忍
        assertEquals(385414L, parseIdQuery("  #385414  "))
        assertEquals(385414L, parseIdQuery("# 385414"))
        assertEquals(385414L, parseIdQuery("#wnacg 385414"))
        assertEquals(7L, parseIdQuery("#7"))
        assertEquals(999999999L, parseIdQuery("#999999999"))
    }

    @Test
    fun `格式不对一律 null`() {
        assertNull(parseIdQuery("#"))
        assertNull(parseIdQuery("#abc"))
        assertNull(parseIdQuery("#wnacg"))
        assertNull(parseIdQuery("#385414a"))
        assertNull(parseIdQuery("#wnacg385414a"))
        assertNull(parseIdQuery("#0"))
        assertNull(parseIdQuery("#000"))
        // 10 位：超过站内的位数上限
        assertNull(parseIdQuery("#1234567890"))
        // 前缀只认小写
        assertNull(parseIdQuery("#Wnacg385414"))
    }

    @Test
    fun `不是井号模式的一律 null`() {
        assertNull(parseIdQuery("385414"))
        assertNull(parseIdQuery("wnacg385414"))
        assertNull(parseIdQuery(""))
    }
}
