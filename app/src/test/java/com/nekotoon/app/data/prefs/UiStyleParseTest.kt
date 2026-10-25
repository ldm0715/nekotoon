package com.nekotoon.app.data.prefs

import org.junit.Assert.assertEquals
import org.junit.Test

/** 界面风格字符串的解析。存量设备读不到这个键，必须回落 Material 3。 */
class UiStyleParseTest {

    @Test
    fun `两档都能解析`() {
        assertEquals(UiStyle.MATERIAL, parseUiStyle("MATERIAL"))
        assertEquals(UiStyle.CLEAN, parseUiStyle("CLEAN"))
    }

    @Test
    fun `没存过时回落 Material 3`() {
        assertEquals(UiStyle.MATERIAL, parseUiStyle(null))
    }

    @Test
    fun `无法识别的值回落 Material 3`() {
        assertEquals(UiStyle.MATERIAL, parseUiStyle(""))
        assertEquals(UiStyle.MATERIAL, parseUiStyle("clean"))
        assertEquals(UiStyle.MATERIAL, parseUiStyle("SIMPLE"))
    }
}
