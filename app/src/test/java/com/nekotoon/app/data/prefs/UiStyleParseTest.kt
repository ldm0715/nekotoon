package com.nekotoon.app.data.prefs

import org.junit.Assert.assertEquals
import org.junit.Test

/** 界面风格字符串的解析。新默认回落 Editorial Glass（简洁档）。 */
class UiStyleParseTest {

    @Test
    fun `两档都能解析`() {
        assertEquals(UiStyle.MATERIAL, parseUiStyle("MATERIAL"))
        assertEquals(UiStyle.CLEAN, parseUiStyle("CLEAN"))
    }

    @Test
    fun `没存过时回落简洁档`() {
        assertEquals(UiStyle.CLEAN, parseUiStyle(null))
    }

    @Test
    fun `无法识别的值回落简洁档`() {
        assertEquals(UiStyle.CLEAN, parseUiStyle(""))
        assertEquals(UiStyle.CLEAN, parseUiStyle("clean"))
        assertEquals(UiStyle.CLEAN, parseUiStyle("SIMPLE"))
    }
}
