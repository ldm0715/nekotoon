package com.nekotoon.app.ui.search

import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.data.api.dto.CategoryNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** `category` 的拆段、两维的计数口径、以及相乘的匹配。全是纯函数。 */
class SearchFacetTest {

    private fun album(category: String, id: Long = 1) =
        AlbumBrief(id = id, title = "t", cover = "c", category = category)

    @Test
    fun `全角斜杠拆成类型与语言`() {
        assertEquals("同人誌" to "漢化", albumFacets("同人誌／漢化"))
        assertEquals("雜誌&短篇" to "English", albumFacets("雜誌&短篇／English"))
    }

    @Test
    fun `半角斜杠与两侧空白一样能吃`() {
        assertEquals("單行本" to "日語", albumFacets("單行本/日語"))
        assertEquals("同人誌" to "漢化", albumFacets(" 同人誌 ／ 漢化 "))
    }

    /** 寫真&Cosplay / AI圖集 这一档只有类型，没有第二段。 */
    @Test
    fun `没有分隔符时整串就是类型`() {
        assertEquals("寫真&Cosplay" to "", albumFacets("寫真&Cosplay"))
        assertEquals("AI圖集" to "", albumFacets("AI圖集"))
    }

    @Test
    fun `空分类回落成未分类`() {
        assertEquals("未分类" to "", albumFacets(""))
        assertEquals("未分类" to "", albumFacets("   "))
    }

    @Test
    fun `两维都为null时全命中`() {
        assertTrue(matchesFilter(album("同人誌／漢化"), SearchFilter()))
    }

    @Test
    fun `两维相乘`() {
        val filter = SearchFilter(type = "同人誌", variant = "漢化")
        assertTrue(matchesFilter(album("同人誌／漢化"), filter))
        assertFalse(matchesFilter(album("同人誌／日語"), filter))
        assertFalse(matchesFilter(album("單行本／漢化"), filter))
    }

    /** 选了语言之后，没有语言的那一档（寫真&Cosplay 之类）一律不命中。 */
    @Test
    fun `语言为空的条目在选了语言时不命中`() {
        val filter = SearchFilter(variant = "漢化")
        assertFalse(matchesFilter(album("寫真&Cosplay"), filter))
        assertTrue(matchesFilter(album("寫真&Cosplay"), SearchFilter(type = "寫真&Cosplay")))
    }

    @Test
    fun `选项按条数降序`() {
        val albums = listOf(
            album("同人誌／漢化"),
            album("同人誌／漢化"),
            album("單行本／日語"),
        )
        val facets = searchFacets(albums, SearchFilter())

        assertEquals(
            listOf(FacetOption("同人誌", 2), FacetOption("單行本", 1)),
            facets.types.options,
        )
        assertEquals(
            listOf(FacetOption("漢化", 2), FacetOption("日語", 1)),
            facets.variants.options,
        )
        assertEquals(3, facets.types.total)
        assertEquals(3, facets.variants.total)
        assertEquals(3, facets.loaded)
    }

    /** 标准 facet 计数：每维的条数按**另一维已选的值**统计。 */
    @Test
    fun `选了语言之后类型只列得出共存的那几种`() {
        val albums = listOf(
            album("同人誌／漢化"),
            album("單行本／漢化"),
            album("單行本／日語"),
            album("寫真&Cosplay", id = 2),
        )
        val facets = searchFacets(albums, SearchFilter(variant = "漢化"))

        assertEquals(
            listOf(FacetOption("同人誌", 1), FacetOption("單行本", 1)),
            facets.types.options,
        )
        assertEquals(2, facets.types.total)
        // 语言那一维自己不受约束：取值照旧列全，好让用户能换掉当前那个。
        assertEquals(
            listOf(FacetOption("漢化", 2), FacetOption("日語", 1)),
            facets.variants.options,
        )
    }

    @Test
    fun `没有第二段的取值不进语言维`() {
        val facets = searchFacets(listOf(album("寫真&Cosplay"), album("AI圖集", id = 2)), SearchFilter())
        assertTrue(facets.variants.options.isEmpty())
        assertEquals(2, facets.types.options.size)
        assertEquals(2, facets.types.total)
    }

    /**
     * 「全部」的条数**不等于**选项之和：没有第二段的条目不进语言维，但选「全部」时
     * 它们是看得见的。写成 `options.sumOf { it.count }` 会把这两个数算岔。
     */
    @Test
    fun `语言维的全部要把没有第二段的条目也算进去`() {
        val facets = searchFacets(
            listOf(album("同人誌／漢化"), album("寫真&Cosplay", id = 2), album("AI圖集", id = 3)),
            SearchFilter(),
        )
        assertEquals(listOf(FacetOption("漢化", 1)), facets.variants.options)
        assertEquals(3, facets.variants.total)
    }

    /** 选了类型之后，「全部」的条数收窄到与该类型共存的那些。 */
    @Test
    fun `全部那一行的条数跟着另一维走`() {
        val albums = listOf(
            album("同人誌／漢化"),
            album("同人誌／日語", id = 2),
            album("單行本／日語", id = 3),
        )
        val facets = searchFacets(albums, SearchFilter(type = "同人誌"))

        assertEquals(2, facets.variants.total)
        // 条数打平时按名称（码点序）排，所以「日語」在「漢化」前面。
        assertEquals(listOf(FacetOption("日語", 1), FacetOption("漢化", 1)), facets.variants.options)
        assertEquals(3, facets.types.total)
    }

    private fun sampleTree(): List<CategoryNode> = listOf(
        CategoryNode(0, "全部分類"),
        CategoryNode(
            5,
            "同人誌",
            listOf(CategoryNode(1, "漢化"), CategoryNode(12, "日語"), CategoryNode(2, "CG畫集")),
        ),
        CategoryNode(
            6,
            "單行本",
            listOf(CategoryNode(9, "漢化"), CategoryNode(13, "日語")),
        ),
        CategoryNode(3, "寫真&Cosplay"),
    )

    @Test
    fun resolveCateIdsCoversTypeVariantAndCombination() {
        val tree = sampleTree()

        assertEquals(emptyList<Int>(), resolveCateIds(tree, SearchFilter()))
        assertEquals(listOf(5), resolveCateIds(tree, SearchFilter(type = "同人誌")))
        assertEquals(listOf(1, 9), resolveCateIds(tree, SearchFilter(variant = "漢化")))
        assertEquals(listOf(1), resolveCateIds(tree, SearchFilter(type = "同人誌", variant = "漢化")))
    }

    @Test
    fun coerceFilterForTreeClearsIncompatibleDimension() {
        val tree = sampleTree()

        val afterType = coerceFilterForTree(
            tree,
            SearchFilter(type = "寫真&Cosplay", variant = "漢化"),
            FacetKind.TYPE,
        )
        assertEquals(SearchFilter(type = "寫真&Cosplay", variant = null), afterType)

        val afterVariant = coerceFilterForTree(
            tree,
            SearchFilter(type = "單行本", variant = "CG畫集"),
            FacetKind.VARIANT,
        )
        assertEquals(SearchFilter(type = null, variant = "CG畫集"), afterVariant)
    }

    @Test
    fun serverSearchFacetsAggregatesFullCountsAndCrossFilters() {
        val tree = sampleTree()
        val raw = mapOf("5" to 2, "1" to 30, "12" to 10, "9" to 15, "3" to 5)

        val all = serverSearchFacets(tree, raw, SearchFilter(), totalCount = 62)
        assertEquals(62, all.types.total)
        assertEquals(
            listOf(
                FacetOption("同人誌", 42),
                FacetOption("單行本", 15),
                FacetOption("寫真&Cosplay", 5),
            ),
            all.types.options,
        )
        assertEquals(62, all.variants.total)
        assertEquals(
            listOf(FacetOption("漢化", 45), FacetOption("日語", 10)),
            all.variants.options,
        )

        val cnOnly = serverSearchFacets(tree, raw, SearchFilter(variant = "漢化"), totalCount = 62)
        assertEquals(45, cnOnly.types.total)
        assertEquals(
            listOf(FacetOption("同人誌", 30), FacetOption("單行本", 15)),
            cnOnly.types.options,
        )
        assertEquals(62, cnOnly.variants.total)

        val doujinOnly = serverSearchFacets(tree, raw, SearchFilter(type = "同人誌"), totalCount = 62)
        assertEquals(42, doujinOnly.variants.total)
        assertEquals(
            listOf(FacetOption("漢化", 30), FacetOption("日語", 10)),
            doujinOnly.variants.options,
        )
    }

    @Test
    fun serverSearchFacetsFallsBackToTreeWhenFacetsNull() {
        val tree = sampleTree()
        val res = serverSearchFacets(tree, facets = null, filter = SearchFilter())

        assertNull(res.types.total)
        assertEquals(listOf("同人誌", "單行本", "寫真&Cosplay"), res.types.options.map { it.label })
        assertTrue(res.types.options.all { it.count == null })
        assertEquals(listOf("漢化", "日語", "CG畫集"), res.variants.options.map { it.label })
    }

    @Test
    fun hasOtherCategoryFacetsDetectsCrossCategoryStats() {
        val tree = sampleTree()
        val covered = coveredCateIds(tree, SearchFilter(type = "同人誌"))
        assertEquals(setOf(5, 1, 12, 2), covered)

        assertFalse(hasOtherCategoryFacets(mapOf("1" to 10, "12" to 5), covered))
        assertTrue(hasOtherCategoryFacets(mapOf("1" to 10, "9" to 3), covered))
    }
}
