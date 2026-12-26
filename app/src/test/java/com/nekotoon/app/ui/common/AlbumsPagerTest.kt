package com.nekotoon.app.ui.common

import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.data.api.dto.AlbumListData
import com.nekotoon.app.data.repo.withCategoryPageCount
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 钉住「换条件」的语义。
 *
 * 这条是踩过的坑：分类页点二级子分类**列表不变**，一直停在「全部分類」。
 * 根因是 [AlbumsPager.refresh] 里那句 `if (loading) return` ——
 * 点一级分类时已经发起过一次加载，紧接着点子分类，`loading` 还是 true，
 * 于是换条件的动作被**静默丢掉**。
 *
 * 请求被限速、首屏迟迟不返回时最容易撞上：`loading` 长时间为 true，
 * 结果就是「怎么点都没反应」。首页 / 搜索 / 排行共用这个类，所以影响的是四个页面。
 */
class AlbumsPagerTest {

    private fun album(id: Long) = AlbumBrief(id = id, title = "作品 $id", cover = "")

    @Test
    fun rankingUsesTheReturnedCursorAndKeepsFinalPageWithBlankTotal() = runBlocking {
        val seen = mutableListOf<Pair<Int, Long?>>()
        val pager = AlbumsPager(this, FeedAlbumsSource { page, cursor ->
            seen += page to cursor
            if (page == 1) {
                AlbumListData(list = listOf(album(1)), nextCursor = 99L, pages = 1)
            } else {
                Json.decodeFromString<AlbumListData>(
                    """{"list":[{"id":2,"title":"b","cover":""}],"total":"","nextCursor":0,"ended":1}""",
                )
            }
        })
        pager.refresh()
        yield()
        pager.loadMore()
        yield()
        pager.loadMore()
        yield()
        assertEquals(listOf(1 to null, 2 to 99L), seen)
        assertEquals(listOf(1L, 2L), pager.state.value.albums.map { it.id })
        assertFalse(pager.state.value.hasMore)
        assertEquals(null, pager.state.value.error)
    }

    @Test
    fun feedRetryKeepsCursorAndRefreshClearsIt() = runBlocking {
        val cursors = mutableListOf<Long?>()
        val pager = AlbumsPager(this, FeedAlbumsSource { page, cursor ->
            cursors += cursor
            if (cursors.size == 2) throw java.io.IOException("offline")
            AlbumListData(list = listOf(album(page.toLong())), nextCursor = 42L)
        })
        pager.refresh()
        yield()
        pager.loadMore()
        yield()
        pager.retry()
        yield()
        assertFalse(pager.state.value.hasMore)
        pager.refresh()
        yield()
        assertEquals(listOf(null, 42L, 42L, null), cursors)
        assertEquals(listOf(album(1)), pager.state.value.albums)
    }

    @Test
    fun changingBlockRulesWhileAppendingRestartsCategoryAndDiscardsTheOldPage() = runBlocking {
        var blocked = false
        val gate = CompletableDeferred<Unit>()
        val seen = mutableListOf<Pair<Boolean, Int>>()
        val pager = AlbumsPager(this) { page ->
            seen += blocked to page
            if (!blocked && page == 2) gate.await()
            val items = if (blocked && page == 1) emptyList() else listOf(album(page.toLong()))
            AlbumListData(list = items, pages = 3)
        }
        pager.refresh()
        yield()
        pager.loadMore()
        yield()
        blocked = true
        pager.refresh()
        yield()
        gate.complete(Unit)
        pager.loadMore()
        yield()
        assertEquals(listOf(false to 1, false to 2, true to 1, true to 2, true to 3), seen)
        assertEquals(listOf(album(2), album(3)), pager.state.value.albums)
        assertFalse(pager.state.value.hasMore)
    }

    @Test
    fun categorySkipsFilteredAndOverlappingPagesWithoutLosingThePageNumber() = runBlocking {
        val seen = mutableListOf<Int>()
        val pager = AlbumsPager(this) { page ->
            seen += page
            val items = when (page) {
                1, 3 -> listOf(album(1))
                2 -> emptyList()
                else -> listOf(album(4))
            }
            AlbumListData(list = items, total = 73).withCategoryPageCount(24)
        }
        pager.refresh()
        yield()
        assertTrue(pager.state.value.hasMore)
        pager.loadMore()
        yield()
        assertEquals(listOf(1, 2, 3, 4), seen)
        assertEquals(listOf(album(1), album(4)), pager.state.value.albums)
        assertFalse(pager.state.value.hasMore)
    }

    @Test
    fun categoryStopsAutomaticRequestsAfterConsecutiveEmptyPagesAndCanContinue() = runBlocking {
        val pager = AlbumsPager(this) { page ->
            if (page <= 3) AlbumListData(pages = 4)
            else AlbumListData(list = listOf(album(4)), pages = 4)
        }
        pager.refresh()
        yield()
        assertTrue(pager.state.value.manualContinue)
        assertEquals(3, pager.state.value.page)
        pager.loadMore()
        yield()
        assertEquals(listOf(album(4)), pager.state.value.albums)
        assertFalse(pager.state.value.manualContinue)
        assertFalse(pager.state.value.hasMore)
    }

    @Test
    fun categoryRetryKeepsExistingItemsAndResumesAtTheFailedPage() = runBlocking {
        val seen = mutableListOf<Int>()
        val pager = AlbumsPager(this) { page ->
            seen += page
            if (seen.size == 2) throw java.io.IOException("offline")
            AlbumListData(list = listOf(album(page.toLong())), pages = 2)
        }
        pager.refresh()
        yield()
        pager.loadMore()
        yield()
        assertTrue(pager.state.value.error != null)
        assertEquals(listOf(album(1)), pager.state.value.albums)
        pager.retry()
        yield()
        assertEquals(listOf(1, 2, 2), seen)
        assertEquals(listOf(album(1), album(2)), pager.state.value.albums)
        assertFalse(pager.state.value.hasMore)
    }

    @Test
    fun pullRefreshCannotRaceWithNextPageAndRetryRestartsAtPageOne() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val seen = mutableListOf<Int>()
        val pager = AlbumsPager(this) { page ->
            seen += page
            if (seen.size == 2) {
                gate.await()
                throw java.io.IOException("offline")
            }
            AlbumListData(list = listOf(album(seen.size.toLong())), pages = 5)
        }
        pager.refresh()
        yield()
        pager.pullRefresh()
        pager.loadMore()
        yield()
        gate.complete(Unit)
        yield()
        assertEquals(listOf(1, 1), seen)
        assertEquals(listOf(album(1)), pager.state.value.albums)
        pager.retry()
        yield()
        assertEquals(listOf(1, 1, 1), seen)
        assertEquals(listOf(album(3)), pager.state.value.albums)
    }

    @Test
    fun filteredFirstPageContinuesToTheNextNumberedPage() = runBlocking {
        val seen = mutableListOf<Int>()
        val pager = AlbumsPager(this) { page ->
            seen += page
            if (page == 1) AlbumListData(pages = 2) else AlbumListData(list = listOf(album(2)), pages = 2)
        }
        pager.refresh()
        yield()
        assertEquals(listOf(1, 2), seen)
        assertEquals(listOf(album(2)), pager.state.value.albums)
        assertFalse(pager.state.value.hasMore)
    }

    @Test
    fun searchFollowsCursorThroughFilteredPagesAndRetriesTheFailedPage() = runBlocking {
        val seen = mutableListOf<Pair<Int, String?>>()
        val pager = AlbumsPager(this, SearchAlbumsSource { page, cursor ->
            seen += page to cursor
            when (page) {
                1 -> AlbumListData(list = listOf(album(1)), next = "a")
                2 -> AlbumListData(next = "b")
                else -> {
                    if (seen.size == 3) throw java.io.IOException("offline")
                    AlbumListData(list = listOf(album(3)), ended = true)
                }
            }
        })
        pager.refresh()
        yield()
        pager.loadMore()
        yield()
        assertEquals(listOf(1 to null, 2 to "a", 3 to "b"), seen)
        assertTrue(pager.state.value.error != null)
        assertEquals(listOf(album(1)), pager.state.value.albums)
        pager.retry()
        yield()
        assertEquals(3 to "b", seen.last())
        assertEquals(listOf(album(1), album(3)), pager.state.value.albums)
        assertFalse(pager.state.value.hasMore)
    }

    @Test
    fun shortSearchPageWithoutTotalsCanStillBeFollowedByMoreResults() = runBlocking {
        val pager = AlbumsPager(this, SearchAlbumsSource { page, _ ->
            if (page == 1) AlbumListData(list = listOf(album(1)))
            else AlbumListData(list = listOf(album(2)), ended = true)
        })
        pager.refresh()
        yield()
        pager.loadMore()
        yield()
        assertEquals(listOf(album(1), album(2)), pager.state.value.albums)
        assertFalse(pager.state.value.hasMore)
    }

    @Test
    fun `上一次请求还在飞时换条件 仍然会重新加载`() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        var cateId = 0
        val requested = mutableListOf<Int>()

        val pager = AlbumsPager(this) { _ ->
            requested += cateId
            // 「全部分類」那一次故意卡住不返回 —— 复现限速下首屏迟迟不回来的情形
            if (cateId == 0) gate.await()
            AlbumListData(list = listOf(album(cateId.toLong())), pages = 1)
        }

        pager.refresh() // 条件 0，请求挂起
        yield() // 让它真的跑起来并停在 gate 上
        assertEquals(listOf(0), requested)

        // 用户换到子分类 16 —— 此时上一次请求还在飞
        cateId = 16
        pager.refresh()
        yield()

        // 旧实现在这里会直接 return，requested 停在 [0]
        assertEquals(listOf(0, 16), requested)

        gate.complete(Unit)
        yield()
        yield()

        // 生效的是新条件的结果，那个迟到的旧结果必须被丢掉
        assertEquals(listOf(16L), pager.state.value.albums.map { it.id })
        assertFalse("加载已经结束了", pager.state.value.loading)
    }

    @Test
    fun `换条件会清空上一次的列表`() = runBlocking {
        var cateId = 0
        val pager = AlbumsPager(this) { _ ->
            AlbumListData(list = listOf(album(cateId.toLong())), pages = 1)
        }

        pager.refresh()
        yield()
        yield()
        assertEquals(listOf(0L), pager.state.value.albums.map { it.id })

        cateId = 16
        pager.refresh()
        yield()
        yield()
        assertEquals(listOf(16L), pager.state.value.albums.map { it.id })
    }

    /**
     * 分页接口在「翻页期间有新作品插入」时页边界会整体后移，把同一本重发一次。
     *
     * 列表拿 `id` 当 LazyGrid 的 key —— 重复一次就是整个页面崩掉，
     * 0.4.0 上真实发生过（`Key "386780" was already used`）。
     */
    @Test
    fun `下一页返回重复作品时按 id 去重`() = runBlocking {
        val pager = AlbumsPager(this) { page ->
            when (page) {
                1 -> AlbumListData(list = listOf(album(1), album(2)), pages = 2)
                else -> AlbumListData(list = listOf(album(2), album(3)), pages = 2)
            }
        }

        pager.refresh()
        yield()
        yield()
        assertEquals(listOf(1L, 2L), pager.state.value.albums.map { it.id })

        pager.loadMore()
        yield()
        yield()
        // 2 只留一条，且仍在它首次出现的位置上
        assertEquals(listOf(1L, 2L, 3L), pager.state.value.albums.map { it.id })
    }

    /**
     * 批次号是列表播错峰浮入的唯一信号：只有**整批换新**才推进它。
     *
     * 追加不推 —— 加载更多是滚动触发的，那会儿视口里只露两三条新内容，
     * 再铺开一次读出来是「有点迟」而不是「一行行铺开」。
     */
    @Test
    fun `只有整批换新才推进入场批次`() = runBlocking {
        val pager = AlbumsPager(this) { page ->
            AlbumListData(
                list = if (page == 1) listOf(album(1), album(2)) else listOf(album(3)),
                pages = 2,
            )
        }

        val before = pager.state.value.entryBatch
        pager.refresh()
        yield()
        yield()
        val refreshed = pager.state.value.entryBatch
        assertEquals(before + 1, refreshed)

        pager.loadMore()
        yield()
        yield()
        assertEquals(refreshed, pager.state.value.entryBatch)

        pager.pullRefresh()
        yield()
        yield()
        assertEquals(refreshed + 1, pager.state.value.entryBatch)
    }
}
