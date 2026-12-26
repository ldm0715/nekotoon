package com.nekotoon.app.data.repo

import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.data.api.dto.AlbumListData
import com.nekotoon.app.data.api.dto.HomeSection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import java.io.IOException

class HomeCategoryPagesTest {
    private fun albums(range: IntRange) = range.map { AlbumBrief(it.toLong(), "Book $it", "") }

    @Test
    fun fillsSixNineAndTenItemSectionsToFourteenWithoutRepeatingExtraRequests() = runBlocking {
        val calls = mutableListOf<Int>()
        val categories = HomeCategoryPages(14) { id, page, limit ->
            calls += id
            assertEquals(1, page)
            assertEquals(14, limit)
            AlbumListData(list = albums(1..limit))
        }
        val extra = categories.firstPage(37).take(HOME_EXTRA_SECTION_LIMIT)
        val sections = listOf(
            HomeSection("最近更新", cate_id = 0, items = albums(1..9)),
            HomeSection("同人誌", cate_id = 5, items = albums(1..6)),
            HomeSection("單行本", cate_id = 6, items = albums(1..6)),
            HomeSection("AI圖集", cate_id = 37, items = extra),
        )
        val filled = sections.map { categories.fill(it, 14) }
        assertEquals(listOf(37, 0, 5, 6), calls)
        assertEquals(sections.map { it.cate_id }, filled.map { it.cate_id })
        filled.forEach { assertEquals(albums(1..14), it.items) }
        assertEquals(listOf(9, 6, 6, 10), sections.map { it.items.size })
    }

    @Test
    fun keepsOriginalRecommendationsFirstAndDeduplicatesAcrossPages() = runBlocking {
        val original = AlbumBrief(3, "Original", "")
        val section = HomeSection(cate_id = 5, items = listOf(original, original) + albums(1..2))
        val categories = HomeCategoryPages(10) { _, page, _ ->
            AlbumListData(list = if (page == 1) albums(1..3) else albums(3..9), pages = 2)
        }
        val filled = categories.fill(section, 6)
        assertSame(original, filled.items.first())
        assertEquals(listOf(3L, 1L, 2L, 4L, 5L, 6L), filled.items.map { it.id })
    }

    @Test
    fun shrinkingAndExpandingReusePagesAndKeepPageSizeStable() = runBlocking {
        val calls = mutableListOf<Int>()
        val categories = HomeCategoryPages(10) { _, page, limit ->
            calls += page
            assertEquals(10, limit)
            AlbumListData(list = albums((page - 1) * limit + 1..page * limit), pages = 5)
        }
        val section = HomeSection(cate_id = 6, items = albums(1..6))
        categories.fill(section, 6)
        assertEquals(emptyList<Int>(), calls)
        for (target in listOf(8, 14, 8, 14, 20)) {
            assertEquals(albums(1..target), categories.fill(section, target).items)
        }
        assertEquals(listOf(1, 2), calls)
    }

    @Test
    fun aFailedPageKeepsEarlierResultsAndOtherSections() = runBlocking {
        val categories = HomeCategoryPages(14) { id, page, _ ->
            if (page > 1) throw IOException("offline")
            AlbumListData(list = albums(1..if (id == 5) 8 else 14), pages = 2)
        }
        val section = HomeSection(cate_id = 5, items = albums(1..6))
        assertEquals(albums(1..8), categories.fill(section, 14).items)
        assertEquals(albums(1..14), categories.fill(section.copy(cate_id = 6), 14).items)
    }

    @Test
    fun shortCategoryStopsAtLastPageWithoutRepeatingEntries() = runBlocking {
        val categories = HomeCategoryPages(14) { _, page, _ ->
            assertEquals(1, page)
            AlbumListData(list = albums(1..7), pages = 1)
        }
        val section = HomeSection(cate_id = 5, items = albums(1..6))
        assertEquals(albums(1..7), categories.fill(section, 14).items)
    }

    @Test(expected = CancellationException::class)
    fun cancellationIsNotTreatedAsAnEmptyPage() {
        runBlocking {
            val categories = HomeCategoryPages(10) { _, _, _ -> throw CancellationException() }
            categories.fill(HomeSection(cate_id = 0), 14)
        }
    }
}
