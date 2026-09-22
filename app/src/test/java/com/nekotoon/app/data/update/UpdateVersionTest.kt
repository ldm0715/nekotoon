package com.nekotoon.app.data.update

import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 版本比较与「今日」的边界。纯函数，显式传时区，所以断言在哪台机器上都成立。 */
class UpdateVersionTest {

    // ---- compareVersions ----

    @Test
    fun `第一个参数更大时为正数`() {
        assertTrue(compareVersions("0.2.0", "0.1.0") > 0)
        assertTrue(compareVersions("0.1.0", "0.2.0") < 0)
    }

    /** 字典序会在这里出错：`"0.10.0" < "0.9.0"`，但版本号上显然不是。 */
    @Test
    fun `两位数的段不比一位数小按字典序比`() {
        assertTrue(compareVersions("0.10.0", "0.9.0") > 0)
        assertTrue(compareVersions("0.9.0", "0.10.0") < 0)
    }

    @Test
    fun `v 前缀不影响比较`() {
        assertEquals(0, compareVersions("0.2.0", "v0.2.0"))
        assertEquals(0, compareVersions("v0.2.0", "0.2.0"))
        assertTrue(isNewerVersion("v0.1.0", "v0.2.0"))
    }

    @Test
    fun `段数不等时缺的补零`() {
        assertEquals(0, compareVersions("0.2", "0.2.0"))
        assertEquals(0, compareVersions("0.2.0", "0.2"))
        assertTrue(compareVersions("0.2.1", "0.2") > 0)
    }

    @Test
    fun `预发布后缀不参与比较`() {
        assertEquals(0, compareVersions("0.2.0", "0.2.0-rc1"))
        assertEquals(0, compareVersions("0.2.0-rc1", "0.2.0"))
    }

    @Test
    fun `非数字段当零，不抛异常`() {
        assertEquals(0, compareVersions("abc", "0.0.0"))
        assertFalse(isNewerVersion("0.1.0", "beta"))
    }

    @Test
    fun `相等不算新版`() {
        assertFalse(isNewerVersion("0.2.0", "0.2.0"))
        // 本机更新时也不该提示
        assertFalse(isNewerVersion("0.3.0", "0.2.0"))
        // 反过来要提示 —— 这个方向写反过一次，两个方向都钉住
        assertTrue(isNewerVersion("0.2.0", "0.3.0"))
    }

    @Test
    fun `前后空白被忽略`() {
        assertEquals(0, compareVersions(" 0.2.0 ", "v0.2.0\n"))
    }

    // ---- endOfLocalDay ----

    /** 「今日不再提醒」压的是**本地当天**：2026-09-22 的截止时刻是 09-23T00:00 本地。 */
    @Test
    fun `今日截止在次日零点`() {
        val zone: ZoneId = ZoneOffset.UTC
        val now = Instant.parse("2026-09-22T10:00:00Z").toEpochMilli()
        assertEquals(
            Instant.parse("2026-09-23T00:00:00Z").toEpochMilli(),
            endOfLocalDay(now, zone),
        )
    }

    /** 过了零点就是新的一天，截止时刻要跟着往后挪 —— 不能是「此刻 + 24 小时」。 */
    @Test
    fun `临近零点时仍然是当天末尾而不是整整一天`() {
        val zone: ZoneId = ZoneOffset.UTC
        val late = Instant.parse("2026-09-22T23:59:00Z").toEpochMilli()
        val deadline = endOfLocalDay(late, zone)
        assertEquals(Instant.parse("2026-09-23T00:00:00Z").toEpochMilli(), deadline)
        assertEquals(60_000L, deadline - late)
    }

    @Test
    fun `时区参与计算`() {
        val now = Instant.parse("2026-09-22T10:00:00Z").toEpochMilli()
        val shanghai = endOfLocalDay(now, ZoneId.of("Asia/Shanghai"))
        // 东八区的当天末尾比 UTC 的早 8 小时
        assertEquals(
            Instant.parse("2026-09-23T00:00:00+08:00").toEpochMilli(),
            shanghai,
        )
    }
}
