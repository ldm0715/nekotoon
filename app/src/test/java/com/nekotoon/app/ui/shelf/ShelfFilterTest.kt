package com.nekotoon.app.ui.shelf

import com.nekotoon.app.data.db.AlbumEntity
import com.nekotoon.app.data.db.DoneRow
import com.nekotoon.app.data.db.DownloadEntity
import com.nekotoon.app.data.db.DownloadStatus
import com.nekotoon.app.data.db.ShelfRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 书架三列的搜索匹配。纯函数，不碰 Room。
 *
 * 编号语法的解析本身在 `ui/common/AlbumIdQueryTest` 里钉着，这里只钉**书架怎么用它**：
 * `#` 走 aid、不带 `#` 走标题、格式错的谁都不命中。
 */
class ShelfFilterTest {

    private fun row(aid: Long, title: String) = ShelfRow(
        album = AlbumEntity(aid = aid, title = title, cover = "c$aid.jpg"),
    )

    private fun done(aid: Long, title: String) = DoneRow(
        download = DownloadEntity(
            aid = aid,
            title = title,
            cover = "c$aid.jpg",
            pageCount = 10,
            doneCount = 10,
            status = DownloadStatus.DONE,
        ),
    )

    // ---- shelfRowMatches ----

    @Test
    fun `井号编号按 aid 精确命中`() {
        assertTrue(shelfRowMatches("随便什么标题", 385414L, "#385414"))
    }

    @Test
    fun `编号必须整串相等，不是子串`() {
        // 38541 是 385414 的前缀，但它是另一本作品
        assertFalse(shelfRowMatches("随便什么标题", 38541L, "#385414"))
        assertFalse(shelfRowMatches("随便什么标题", 1385414L, "#385414"))
    }

    @Test
    fun `wnacg 前缀与纯数字编号等价`() {
        assertTrue(shelfRowMatches("随便什么标题", 385414L, "#wnacg385414"))
    }

    /** 编号模式**不看标题** —— 标题里恰好含这串数字不是命中理由。 */
    @Test
    fun `编号模式不拿标题凑数`() {
        assertFalse(shelfRowMatches("作品 385414", 999L, "#385414"))
    }

    @Test
    fun `不带井号的纯数字仍按标题搜`() {
        assertTrue(shelfRowMatches("作品 385414", 999L, "385414"))
        assertFalse(shelfRowMatches("无关标题", 385414L, "385414"))
    }

    @Test
    fun `格式错的编号一行都不命中`() {
        assertFalse(shelfRowMatches("标题", 385414L, "#abc"))
        assertFalse(shelfRowMatches("标题", 385414L, "#0"))
        assertFalse(shelfRowMatches("标题", 0L, "#0"))
        assertFalse(shelfRowMatches("标题", 385414L, "#1234567890"))
    }

    @Test
    fun `空白查询不过滤`() {
        assertTrue(shelfRowMatches("标题", 1L, ""))
        assertTrue(shelfRowMatches("标题", 1L, "   "))
    }

    // ---- 三个 filterXxx 的编号分支 ----

    private val rows = listOf(
        row(385414, "恋雨"),
        row(385415, "晴天"),
        row(999, "作品 385414"),
    )

    @Test
    fun `收藏列按编号只留那一本`() {
        assertEquals(listOf(385414L), filterFavorites(rows, "#385414").map { it.album.aid })
    }

    @Test
    fun `浏览记录列按编号只留那一本`() {
        assertEquals(listOf(385414L), filterHistory(rows, "#wnacg385414").map { it.album.aid })
    }

    @Test
    fun `已缓存列按编号只留那一本`() {
        val items = listOf(done(385414, "恋雨"), done(999, "作品 385414"))
        assertEquals(listOf(385414L), filterCached(items, "#385414").map { it.download.aid })
    }

    @Test
    fun `空白查询原样返回，不做无谓的复制`() {
        assertEquals(rows, filterFavorites(rows, ""))
        assertEquals(rows, filterHistory(rows, "  "))
    }

    /** 收窄范围是调用方的事（收藏列喂全集、浏览记录列跳过时间档），这里只确认没顺手筛标题。 */
    @Test
    fun `编号命中与标题无关`() {
        val only = listOf(row(385414, "完全不相干的标题"))
        assertEquals(1, filterFavorites(only, "#385414").size)
    }
}
