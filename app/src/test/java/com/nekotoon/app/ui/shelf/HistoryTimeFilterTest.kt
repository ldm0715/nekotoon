package com.nekotoon.app.ui.shelf

import com.nekotoon.app.data.db.AlbumEntity
import com.nekotoon.app.data.db.ShelfRow
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 浏览记录的时间分档。纯函数，时区和「现在」都从参数进，所以这些断言在哪台机器上都成立。
 *
 * 「现在」固定为 **2026-09-22T10:00:00Z**，时区取 UTC —— 于是当天的零点就是
 * 2026-09-22T00:00:00Z，也就是 [now] 往前 10 小时。
 */
class HistoryTimeFilterTest {

    private val now = Instant.parse("2026-09-22T10:00:00Z").toEpochMilli()
    private val zone: ZoneId = ZoneOffset.UTC

    private val minute = 60L * 1000
    private val hour = 60 * minute
    private val day = 24 * hour

    /** 「今天零点」距 [now] 多远。 */
    private val toMidnight = 10 * hour

    private fun at(millisAgo: Long) = now - millisAgo

    // ---- 单条窗口 ----

    @Test
    fun `全部时间不筛，没有时间的行也留下`() {
        assertTrue(inHistoryTimeWindow(null, HistoryTimeFilter.ALL, now, zone))
        assertTrue(inHistoryTimeWindow(at(999 * day), HistoryTimeFilter.ALL, now, zone))
    }

    /** 库里那一列是空的就证明不了它落在窗口里 —— 捞出来是「筛了还多给」。 */
    @Test
    fun `没有时间的行不命中任何具体档`() {
        HistoryTimeFilter.entries.filter { it != HistoryTimeFilter.ALL }.forEach { time ->
            assertFalse(time.name, inHistoryTimeWindow(null, time, now, zone))
        }
    }

    /** 「今天」是**日历日**，不是「最近 24 小时」。 */
    @Test
    fun `今天按日历日算`() {
        assertTrue(inHistoryTimeWindow(at(1 * hour), HistoryTimeFilter.TODAY, now, zone))
        // 零点那一瞬间算今天
        assertTrue(inHistoryTimeWindow(at(toMidnight), HistoryTimeFilter.TODAY, now, zone))
        // 零点前一毫秒就不算了 —— 换成「最近 24 小时」它会命中，这条钉的正是这层差别
        assertFalse(inHistoryTimeWindow(at(toMidnight + minute), HistoryTimeFilter.TODAY, now, zone))
    }

    @Test
    fun `近 7 天是滚动窗口，含今天`() {
        assertTrue(inHistoryTimeWindow(at(1 * hour), HistoryTimeFilter.WEEK, now, zone))
        assertTrue(inHistoryTimeWindow(at(6 * day), HistoryTimeFilter.WEEK, now, zone))
        assertFalse(inHistoryTimeWindow(at(7 * day + minute), HistoryTimeFilter.WEEK, now, zone))
    }

    @Test
    fun `近 30 天是滚动窗口，含今天`() {
        assertTrue(inHistoryTimeWindow(at(29 * day), HistoryTimeFilter.MONTH, now, zone))
        assertFalse(inHistoryTimeWindow(at(30 * day + minute), HistoryTimeFilter.MONTH, now, zone))
    }

    /** 「更早」是 30 天以外那条尾巴，和「近 30 天」**互补**。 */
    @Test
    fun `更早与近 30 天互补`() {
        assertTrue(inHistoryTimeWindow(at(30 * day + minute), HistoryTimeFilter.OLDER, now, zone))
        assertFalse(inHistoryTimeWindow(at(29 * day), HistoryTimeFilter.OLDER, now, zone))
    }

    // ---- 列表 ----

    @Test
    fun `筛完保持原顺序`() {
        val rows = listOf(
            seen(1, at(1 * hour)),
            seen(2, at(20 * day)),
            seen(3, at(40 * day)),
        )

        assertEquals(listOf(1L), filterHistoryByTime(rows, HistoryTimeFilter.WEEK, now, zone).map { it.album.aid })
        assertEquals(listOf(3L), filterHistoryByTime(rows, HistoryTimeFilter.OLDER, now, zone).map { it.album.aid })
        assertEquals(listOf(1L, 2L, 3L), filterHistoryByTime(rows, HistoryTimeFilter.ALL, now, zone).map { it.album.aid })
    }

    /**
     * 窗口算的是 [ShelfRow.lastSeenAt]（进度时间优先），**和这一列的排序表达式同一个** ——
     * 拿 `viewedAt` 筛的话，一本三天前读过、刚刚又打开一次的书会落进「今天」，
     * 而它在列表里的位置（按进度时间排）明明在三天前那一堆里。
     */
    @Test
    fun `读过一页的按进度时间算，没读过的才回落到浏览时间`() {
        val rows = listOf(readThreeDaysAgoOpenedJustNow())

        assertEquals(0, filterHistoryByTime(rows, HistoryTimeFilter.TODAY, now, zone).size)
        assertEquals(1, filterHistoryByTime(rows, HistoryTimeFilter.WEEK, now, zone).size)
    }

    /** `ALL` 原样返回同一个实例，省掉一次 list 复制。 */
    @Test
    fun `全部时间返回同一个实例`() {
        val rows = listOf(seen(1, at(1 * day)))
        assertTrue(rows === filterHistoryByTime(rows, HistoryTimeFilter.ALL, now, zone))
    }

    private fun seen(aid: Long, seenAt: Long) = row(aid, readAt = null, viewedAt = seenAt)

    private fun readThreeDaysAgoOpenedJustNow() = row(1, readAt = at(3 * day), viewedAt = at(1 * hour))

    private fun row(aid: Long, readAt: Long?, viewedAt: Long?) = ShelfRow(
        album = AlbumEntity(aid = aid, title = "作品 $aid", cover = "c$aid.jpg"),
        readAt = readAt,
        viewedAt = viewedAt,
    )
}
