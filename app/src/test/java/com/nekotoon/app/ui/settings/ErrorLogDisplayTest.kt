package com.nekotoon.app.ui.settings

import com.nekotoon.app.ui.common.formatClock
import com.nekotoon.app.ui.common.formatDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/**
 * 日志正文的展示层渲染。
 *
 * 文件里存的是裸毫秒（`data/` 够不着 `DateFormat.kt`），可读时间只在 UI 层做**一次** ——
 * 所以这里要钉住两件事：时间确实换成了人话，**其余每一行都原样**（堆栈是证据，美化就是改证据）。
 */
class ErrorLogDisplayTest {

    private val zone = ZoneId.of("Asia/Shanghai")
    private val at = 1_758_873_600_000L

    private val raw = """
        ------- CRASH -------
        time: $at
        thread: main
        ------- STACK -------
        java.lang.IllegalStateException: boom
        ${"\t"}at A.b(C.kt:1)
    """.trimIndent()

    @Test
    fun `把裸毫秒换成人话 并留下原始值`() {
        val out = displayText(raw, zone)
        val readable = "${formatDate(at, zone)} ${formatClock(at, zone)}"
        assertTrue("应渲染出可读时间", out.contains("time: $readable"))
        // 原始毫秒留在括号里 —— 和 logcat 对时要用
        assertTrue("应保留原始毫秒", out.contains("($at)"))
    }

    @Test
    fun `其余每一行逐字不动`() {
        val out = displayText(raw, zone)
        val untouched = raw.lineSequence()
            .filterNot { it.startsWith("time: ") }
            .toList()
        assertEquals(untouched, out.lineSequence().filterNot { it.startsWith("time: ") }.toList())
        // 行数也不能变（不能因为渲染多出或少掉一行）
        assertEquals(raw.lines().size, out.lines().size)
    }

    @Test
    fun `没有 time 行时原样返回`() {
        val other = "------- ERROR -------\nexception: X\n"
        assertEquals(other, displayText(other, zone))
    }
}
