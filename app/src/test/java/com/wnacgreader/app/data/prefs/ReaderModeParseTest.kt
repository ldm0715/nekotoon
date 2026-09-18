package com.wnacgreader.app.data.prefs

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 阅读模式字符串的解析。
 *
 * 最要紧的一条是 `HORIZONTAL` 的迁移：那是 `SINGLE` 的**旧名字**。
 * 改名之后如果用 `runCatching { valueOf(raw) }.getOrDefault(VERTICAL)` 去读，
 * 老用户的存量偏好会被**静默重置**成上下滚动 —— 用户没动过任何设置，
 * 阅读方式却变了。这类 bug 不报错、不崩溃，只是「感觉不对」。
 */
class ReaderModeParseTest {

    @Test
    fun `三种模式的现行名字都能解析`() {
        assertEquals(ReaderMode.VERTICAL, parseReaderMode("VERTICAL"))
        assertEquals(ReaderMode.SINGLE, parseReaderMode("SINGLE"))
        assertEquals(ReaderMode.DOUBLE, parseReaderMode("DOUBLE"))
    }

    @Test
    fun `旧名字 HORIZONTAL 迁移成单页而不是重置`() {
        assertEquals(ReaderMode.SINGLE, parseReaderMode("HORIZONTAL"))
    }

    @Test
    fun `没存过时回落上下滚动`() {
        assertEquals(ReaderMode.VERTICAL, parseReaderMode(null))
    }

    @Test
    fun `无法识别的值回落上下滚动`() {
        assertEquals(ReaderMode.VERTICAL, parseReaderMode(""))
        assertEquals(ReaderMode.VERTICAL, parseReaderMode("horizontal"))
        assertEquals(ReaderMode.VERTICAL, parseReaderMode("SMART_FOLD"))
    }
}
