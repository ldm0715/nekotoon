package com.nekotoon.app.ui.common

import com.nekotoon.app.data.api.dto.AlbumBrief
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlbumListMetaTest {

    private fun brief(
        category: String = "",
        pages: Int = 24,
        comments: Int? = null,
        favs: Int? = null,
        time: String = "",
        isSeries: Boolean = false,
        seriesStatus: Int = 0,
    ) = AlbumBrief(
        id = 1L,
        title = "t",
        cover = "c",
        category = category,
        pages = pages,
        comments = comments,
        favs = favs,
        time = time,
        is_series = isSeries,
        series_status = seriesStatus,
    )

    @Test
    fun rankingAlbumIncludesCategoryFavoritesAndDateWithoutComments() {
        val meta = defaultAlbumRowMeta(
            brief(
                category = "同人誌／日語",
                pages = 24,
                favs = 2734,
                comments = 12,
                time = "2024-09-17",
            ),
        )
        assertEquals(
            AlbumRowMeta(
                tags = listOf(RowTag("同人誌／日語")),
                metrics = listOf(
                    RowMetric(RowMetricIcon.PAGES, "24P"),
                    RowMetric(RowMetricIcon.FAVORITES, "2734"),
                ),
                date = "2024-09-17",
            ),
            meta,
        )
    }

    @Test
    fun commentsAreOmittedFromRowMetrics() {
        val meta = defaultAlbumRowMeta(brief(pages = 24, comments = 0))
        assertEquals(
            listOf(RowMetric(RowMetricIcon.PAGES, "24P")),
            meta.metrics,
        )
    }

    @Test
    fun blankCategoryFallsBackToUncategorized() {
        val meta = defaultAlbumRowMeta(brief(category = "", pages = 10))
        assertEquals(listOf(RowTag("未分类")), meta.tags)
    }

    @Test
    fun seriesIncludesStatusTagAndSeriesIcon() {
        val meta = defaultAlbumRowMeta(
            brief(
                category = "單行本",
                pages = 12,
                comments = 5,
                time = "2025-01-02",
                isSeries = true,
                seriesStatus = 1,
            ),
        )
        assertEquals(
            AlbumRowMeta(
                tags = listOf(RowTag("單行本"), RowTag("连载中")),
                metrics = listOf(RowMetric(RowMetricIcon.SERIES, "12话")),
                date = "2025-01-02",
            ),
            meta,
        )
    }

    @Test
    fun nonSeriesIgnoresSeriesStatus() {
        val meta = defaultAlbumRowMeta(brief(category = "CG", pages = 10, isSeries = false, seriesStatus = 2))
        assertEquals(listOf(RowTag("CG")), meta.tags)
    }

    @Test
    fun menuActionsHasAnyForRespectsSeriesAndFavoriteState() {
        val downloadOnly = AlbumMenuActions(onAddDownload = { _, _ -> })
        assertTrue(downloadOnly.hasAnyFor(brief(isSeries = false), favorite = false))
        assertFalse(downloadOnly.hasAnyFor(brief(isSeries = true), favorite = false))

        val addFavOnly = AlbumMenuActions(onAddFavorite = { _, _ -> })
        assertTrue(addFavOnly.hasAnyFor(brief(), favorite = false))
        assertFalse(addFavOnly.hasAnyFor(brief(), favorite = true))

        val removeFavOnly = AlbumMenuActions(onRemoveFavorite = { _, _ -> })
        assertFalse(removeFavOnly.hasAnyFor(brief(), favorite = false))
        assertTrue(removeFavOnly.hasAnyFor(brief(), favorite = true))

        assertFalse(AlbumMenuActions().hasAnyFor(brief(), favorite = false))
    }
}
