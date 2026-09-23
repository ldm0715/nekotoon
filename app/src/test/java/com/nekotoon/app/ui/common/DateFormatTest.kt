package com.nekotoon.app.ui.common

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId

/**
 * `formatDate` 是纯函数，时区走参数 —— 所以这些断言在任何机器上都稳定，
 * 不依赖跑测试那台机器的时区设置。
 */
class DateFormatTest {

    private val shanghai = ZoneId.of("Asia/Shanghai")
    private val utc = ZoneId.of("UTC")

    /** 2024-09-17T00:00:00+08:00 */
    private val midnightInShanghai = 1726502400000L

    /** 2024-01-05T00:00:00Z */
    private val earlyJanuary = 1704412800000L

    @Test
    fun `输出 ISO 日期`() {
        assertEquals("2024-09-17", formatDate(midnightInShanghai, shanghai))
    }

    /**
     * 月和日要补零。
     *
     * 不补的话「2024-1-5」和列表里另一个日期「2024-11-05」长短不一，
     * 一列扫下来参差不齐。
     */
    @Test
    fun `月和日补零到两位`() {
        assertEquals("2024-01-05", formatDate(earlyJanuary, utc))
    }

    /**
     * 同一个时刻、不同时区，**可以落在不同的日期上**。
     *
     * 这条是「时区必须是参数」的理由本身：写死 `ZoneId.systemDefault()` 的话，
     * 同一本作品在东八区收藏是 9 月 18 号、在 UTC 是 9 月 17 号 ——
     * 那不是 bug，但意味着**这个函数的行为必须能被测试钉住**，
     * 所以它不能依赖全局状态。
     */
    @Test
    fun `同一时刻在不同时区可以落在不同的日期`() {
        // 2024-09-18T00:30:00+08:00（= 2024-09-17T16:30:00Z）
        val millis = 1726590600000L

        assertEquals("2024-09-18", formatDate(millis, shanghai))
        assertEquals("2024-09-17", formatDate(millis, utc))
    }

    /**
     * 用的是 ISO-8601，不是 `SimpleDateFormat` 那种跟 `Locale` 走的格式。
     *
     * 某些区域（泰国、民国纪年等）下默认格式会输出当地纪年 ——
     * 那既不是这个应用要的，也不该由系统的区域设置决定。
     */
    @Test
    fun `输出的是公历年份而不是当地纪年`() {
        assertEquals("2024-01-05", formatDate(earlyJanuary, shanghai))
    }

    @Test
    fun `时刻是 24 小时制并补零`() {
        // 2024-09-17T21:34:00+08:00
        val evening = 1726580040000L
        assertEquals("21:34", formatClock(evening, shanghai))
        // 21:34+08:00 = 13:34Z
        assertEquals("13:34", formatClock(evening, utc))
    }

    /**
     * 零点与个位数分钟。
     *
     * `HH:mm` 的 24 小时制意味着**凌晨 0 点写「00:34」而不是「12:34 AM」** ——
     * 用 `SimpleDateFormat("hh:mm")` 会得到后者，那是 12 小时制的读法。
     */
    @Test
    fun `凌晨是 00 点而不是 12 点`() {
        // 2024-09-18T00:04:00+08:00
        val justAfterMidnight = 1726589040000L
        assertEquals("00:04", formatClock(justAfterMidnight, shanghai))
    }
}
