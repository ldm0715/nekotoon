package com.nekotoon.app.data.prefs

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
        assertEquals(ReaderMode.FIXED_SINGLE, parseReaderMode("FIXED_SINGLE"))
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

    @Test
    fun `翻页方向的现行名字都能解析`() {
        assertEquals(ReaderDirection.LTR, parseReaderDirection("LTR"))
        assertEquals(ReaderDirection.RTL, parseReaderDirection("RTL"))
    }

    /**
     * 方向是**新键**，存量设备上一定读不到 —— 回落必须是从左往右，
     * 否则老用户升级完发现翻页方向反了。
     */
    @Test
    fun `方向没存过或认不出时回落从左往右`() {
        assertEquals(ReaderDirection.LTR, parseReaderDirection(null))
        assertEquals(ReaderDirection.LTR, parseReaderDirection(""))
        assertEquals(ReaderDirection.LTR, parseReaderDirection("rtl"))
    }

    @Test
    fun `三个启动页都能解析`() {
        assertEquals(StartTab.HOME, parseStartTab("home"))
        assertEquals(StartTab.SHELF, parseStartTab("shelf"))
        assertEquals(StartTab.DOWNLOADS, parseStartTab("downloads"))
    }

    /**
     * ⚠️ `"settings"` 必须落 [StartTab.HOME]：本枚举**刻意不含设置页**
     * （把设置页当启动页没有意义），而 `TABS` 里确实存在这个 key ——
     * 两者对不上时不能崩，也不能把用户丢到一个不存在的档位上。
     */
    @Test
    fun `认不出的启动页回落首页`() {
        assertEquals(StartTab.HOME, parseStartTab(null))
        assertEquals(StartTab.HOME, parseStartTab(""))
        assertEquals(StartTab.HOME, parseStartTab("settings"))
    }

    @Test
    fun `三档自动滚动速度都能解析`() {
        assertEquals(AutoSpeed.SLOW, parseAutoSpeed("SLOW"))
        assertEquals(AutoSpeed.NORMAL, parseAutoSpeed("NORMAL"))
        assertEquals(AutoSpeed.FAST, parseAutoSpeed("FAST"))
    }

    /** 与方向同理：新键在存量设备上读不到，回落必须是「中」那一档。 */
    @Test
    fun `自动速度没存过或认不出时回落中速`() {
        assertEquals(AutoSpeed.NORMAL, parseAutoSpeed(null))
        assertEquals(AutoSpeed.NORMAL, parseAutoSpeed(""))
        assertEquals(AutoSpeed.NORMAL, parseAutoSpeed("slow"))
    }

    /**
     * 三档必须**按秒数严格递减**。
     *
     * 滚动的位移是 `视口高 / secondsPerScreen`，所以「秒/屏」越大越慢 ——
     * 有人把它当成「速度值」直接乘上去的话，档位就整个反了，而且不会有任何报错。
     */
    @Test
    fun `档位按秒数严格递减`() {
        val seconds = AutoSpeed.entries.map { it.secondsPerScreen }
        assertEquals(seconds.sortedDescending(), seconds)
        assertEquals(seconds.distinct(), seconds)
    }
}
