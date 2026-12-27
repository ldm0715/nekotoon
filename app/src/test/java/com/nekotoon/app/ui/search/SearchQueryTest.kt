package com.nekotoon.app.ui.search

import com.nekotoon.app.data.api.apiUrl
import com.nekotoon.app.data.repo.searchQuery
import com.nekotoon.app.ui.common.isIdQuery
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchQueryTest {
    @Test
    fun examplesReachKeywordSearchWithoutLosingOperators() {
        for (example in searchExamples) {
            assertFalse(isIdQuery(example.query))
            val params = searchQuery(example.query, page = 1)
            val url = apiUrl("https://example.org", "search", params).toHttpUrl()
            assertEquals(example.query, url.queryParameter("kw"))
        }
    }

    @Test
    fun examplesCoverFieldPrefixesAndCombinedExpressions() {
        val queries = searchExamples.map { it.query }
        for (prefix in listOf("title:", "tags:", "uid:")) {
            assertTrue(prefix, queries.any { prefix in it })
        }
        assertTrue(queries.any { it.startsWith('"') && it.endsWith('"') })
        assertTrue(queries.any { "(" in it && " OR " in it && ")" in it && " -" in it })
    }
}
