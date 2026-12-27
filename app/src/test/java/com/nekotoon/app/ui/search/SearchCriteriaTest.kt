package com.nekotoon.app.ui.search

import com.nekotoon.app.data.api.dto.AiMod
import com.nekotoon.app.data.api.dto.BlockedUploader
import com.nekotoon.app.data.api.dto.ContentBlocks
import com.nekotoon.app.data.api.dto.SearchSort
import com.nekotoon.app.data.repo.SearchTerms
import com.nekotoon.app.ui.common.fitFilterSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchCriteriaTest {
    private val account = ContentBlocks(
        uploaders = listOf(BlockedUploader(12, "Alice"), BlockedUploader(13)),
        tags = listOf("原有标签"),
    )

    @Test
    fun temporaryBlocksAppendInOrderWithoutDuplicatingAccountRules() {
        val original = SearchTerms(excludedUploaders = listOf("Bob"), excludedTags = listOf("A"))
        val terms = original.appendExclusions("Alice，12,13,Bob, Carol", "B,原有标签,A，C", account)
        assertEquals(listOf("Bob", "Carol"), terms.excludedUploaders)
        assertEquals(listOf("A", "B", "C"), terms.excludedTags)
        assertEquals(listOf("原有标签"), account.tags)
        assertEquals(listOf("Bob"), original.excludedUploaders)
        assertEquals(SearchTerms(), SearchTerms().appendExclusions("", "", account))
    }

    @Test
    fun accountBlocksMatchUploaderNameOrIdAndApplyOnlyToTheirOwnGroup() {
        for (name in listOf("Alice", "12", "13")) {
            assertNotNull(SearchTerms(uploaders = listOf(name)).conflictMessage(account))
        }
        assertNotNull(SearchTerms(tags = listOf("原有标签")).conflictMessage(account))
        assertNull(SearchTerms(tags = listOf("Alice")).conflictMessage(account))
    }

    @Test
    fun startingAnotherSearchClearsTemporaryBlocksEvenForTheSameKeyword() {
        val criteria = SearchCriteria(
            sort = SearchSort.HEAT_MONTH,
            terms = SearchTerms(uploaders = listOf("Bob"), tags = listOf("A")),
        )
        val applied = criteria.copy(terms = criteria.terms.appendExclusions("Carol", "B", account))
        assertEquals(criteria, applied.forNewSearch(sameKeyword = true))
        assertEquals(SearchCriteria(), applied.forNewSearch(sameKeyword = false))
        assertEquals(listOf("B"), applied.terms.excludedTags)
    }

    @Test
    fun termsKeepInternalSpacesAndDiscardEmptyOrDuplicateEntries() {
        assertEquals(
            listOf("A B", "123", "甲", "乙"),
            splitSearchTerms("  A B ， 123, ,甲、乙\r\n123，"),
        )
        assertTrue(splitSearchTerms(" ，, \n ").isEmpty())
    }

    @Test
    fun onlyConflictingRulesWithinOneFieldAreRejected() {
        val rules = SearchTerms(uploaders = listOf("A"), excludedTags = listOf("A"))
        assertNull(rules.conflictMessage())
        assertNotNull(rules.copy(excludedUploaders = listOf("A")).conflictMessage())
        assertNotNull(rules.copy(tags = listOf("B", "A")).conflictMessage())
    }

    @Test
    fun toolbarOnlyShowsAppliedGeneralChoicesInStableOrder() {
        val terms = SearchTerms(listOf("Alice"), listOf("Bob"), listOf("cat"), listOf("dog"))
        val criteria = SearchCriteria(terms = terms)
        assertTrue(criteria.generalLabels.isEmpty())
        assertEquals(4, criteria.activeCount)
        val selected = criteria.copy(
            sort = SearchSort.HEAT_WEEK,
            category = SearchFilter("同人誌", "漢化"),
            ai = linkedSetOf(AiMod.MCOLOR, AiMod.MTR),
        )
        assertEquals(listOf("本周热门", "同人誌", "漢化", "AI 翻译 / AI 上色"), selected.generalLabels)
        assertEquals(listOf("AI 上色"), criteria.copy(ai = setOf(AiMod.MCOLOR)).generalLabels)
        assertTrue(SearchCriteria().generalLabels.isEmpty())
    }

    @Test
    fun summaryFitsWholeChoicesAndReservesRoomForHiddenCount() {
        val labels = listOf("本周热门", "同人誌", "漢化", "AI 翻译")
        assertEquals("本周热门 · 同人誌 · 漢化 · AI 翻译", fitFilterSummary(labels) { true })
        assertEquals("本周热门 · 同人誌  +2", fitFilterSummary(labels) { it.length <= 14 })
        assertEquals("本周热门  +3", fitFilterSummary(labels) { it.length <= 8 })
        assertEquals("+4", fitFilterSummary(labels) { it.length <= 2 })
        assertEquals("同人誌", fitFilterSummary(listOf("同人誌")) { false })
        assertEquals("", fitFilterSummary(emptyList()) { true })
    }

    @Test
    fun countsActiveFieldsIncludingBothTabs() {
        val criteria = SearchCriteria(
            sort = SearchSort.HEAT_WEEK,
            category = SearchFilter("CG", "汉化"),
            ai = AiMod.entries.toSet(),
            terms = SearchTerms(uploaders = listOf("A", "B"), tags = listOf("C")),
        )
        assertEquals(4, criteria.generalCount)
        assertEquals(2, criteria.termCount)
        assertEquals(6, criteria.activeCount)
        assertEquals(0, SearchCriteria().activeCount)
    }

    @Test
    fun facetCountsCanOnlyBeReusedAcrossCategoryChanges() {
        val initial = SearchCriteria()
        assertTrue(initial.sameFacetScope(initial.copy(category = SearchFilter(type = "CG"))))
        assertFalse(initial.sameFacetScope(initial.copy(sort = SearchSort.HEAT_MONTH)))
        assertFalse(initial.sameFacetScope(initial.copy(ai = setOf(AiMod.MCOLOR))))
        assertFalse(initial.sameFacetScope(initial.copy(terms = SearchTerms(excludedTags = listOf("A")))))
        assertFalse(initial.sameFacetScope(initial.copy(terms = SearchTerms(uploaders = listOf("B")))))
    }
}
