package com.nekotoon.app.data.log

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 错误日志的纯函数层。
 *
 * 文件 IO 不在这里测 —— 目录列举与读写就是 `File` 的几行调用，真正会写错的是
 * 「从文件名解析」和「该删哪些」这两件纯逻辑，它们才是回归风险所在。
 */
class ErrorLogTest {

    private fun crash(at: Long, pid: Int = 1) = "crash_${at}_$pid.txt"
    private fun error(at: Long, pid: Int = 1) = "error_${at}_$pid.txt"

    @Test
    fun `从文件名认出时刻与类型`() {
        val entry = parseEntryName(crash(1_758_873_600_000))
        assertEquals(1_758_873_600_000L, entry?.at)
        assertEquals(ErrorLogKind.CRASH, entry?.kind)
        assertEquals(ErrorLogKind.ERROR, parseEntryName(error(1))?.kind)
    }

    @Test
    fun `不是记录的文件一律不认`() {
        // 写到一半留下的临时文件 —— `list()` 必须看不见它，否则会读到半截内容
        assertNull(parseEntryName("crash_1_1.txt.part"))
        assertNull(parseEntryName("meta.json"))
        assertNull(parseEntryName("crash_abc_1.txt"))
        assertNull(parseEntryName("crash_1_1"))
        assertNull(parseEntryName("用户的文件.txt"))
    }

    @Test
    fun `列表按时间倒序`() {
        val names = listOf(crash(100), error(300), crash(200))
        assertEquals(listOf(300L, 200L, 100L), entriesOf(names).map { it.at })
    }

    @Test
    fun `裁剪只删最旧的 保留最近 N 条`() {
        val names = (1..5).map { crash(it * 100L) } + "meta.json"
        assertEquals(
            listOf("crash_100_1.txt", "crash_200_1.txt"),
            prunePlan(names, keep = 3).sorted(),
        )
    }

    @Test
    fun `没超上限时一条都不删`() {
        assertTrue(prunePlan((1..3).map { crash(it * 100L) }, keep = 5).isEmpty())
    }

    @Test
    fun `签名参数打码 其余原样`() {
        assertEquals(
            "https://img.wnacg.download/data/t/123.jpg?verify=***&t=99",
            redact("https://img.wnacg.download/data/t/123.jpg?verify=abc123&t=99"),
        )
        // 不含签名时一个字都不动
        assertEquals("HTTP 429 请求太频繁", redact("HTTP 429 请求太频繁"))
    }

    @Test
    fun `记录三块齐全`() {
        val text = formatText(
            kind = ErrorLogKind.CRASH,
            at = 1_758_873_600_000,
            threadName = "main",
            error = IllegalStateException("boom"),
            note = null,
            deviceInfo = "------- DEVICE INFO -------\nmodel: PKG110\n",
            appInfo = "------- APP INFO -------\nversion: 0.4.0\n",
            stack = "java.lang.IllegalStateException: boom\n\tat A.b(C.kt:1)",
        )
        assertTrue(text.contains("------- CRASH -------"))
        // 裸毫秒，人类可读的渲染留给 UI 层（`ErrorLogScreen.displayText`）
        assertTrue(text.contains("time: 1758873600000"))
        assertTrue(text.contains("------- DEVICE INFO -------"))
        assertTrue(text.contains("------- APP INFO -------"))
        assertTrue(text.contains("exception: java.lang.IllegalStateException"))
        assertTrue(text.contains("at A.b(C.kt:1)"))
    }

    @Test
    fun `拿不到 Throwable 时如实写 不冒充 JDK 异常`() {
        val text = formatText(
            kind = ErrorLogKind.CRASH,
            at = 1,
            threadName = "native 崩溃",
            error = IllegalStateException("native 崩溃"),
            note = null,
            deviceInfo = "",
            appInfo = "",
            stack = "tombstone",
            exceptionName = "系统记录（无 Throwable）",
        )
        // 这一行的作用是告诉读的人「这是什么异常」，填一个 JDK 名字会让人以为真发生过
        assertTrue(text.contains("exception: 系统记录（无 Throwable）"))
    }

    @Test
    fun `note 与 message 都会过打码`() {
        val text = formatText(
            kind = ErrorLogKind.ERROR,
            at = 1,
            threadName = "t",
            error = IllegalStateException("GET /x?verify=deadbeef"),
            note = "fallback https://a.b/c?verify=cafe",
            deviceInfo = "",
            appInfo = "",
            stack = "",
        )
        assertTrue(text.contains("verify=***"))
        assertTrue(!text.contains("deadbeef") && !text.contains("cafe"))
    }
}
