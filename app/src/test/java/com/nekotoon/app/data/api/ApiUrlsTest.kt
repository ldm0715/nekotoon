package com.nekotoon.app.data.api

import com.nekotoon.app.data.api.dto.AiMod
import com.nekotoon.app.data.api.dto.RankingType
import com.nekotoon.app.data.api.dto.SearchSort
import com.nekotoon.app.data.repo.HOME_EXTRA_SECTION_LIMIT
import com.nekotoon.app.data.repo.SearchTerms
import com.nekotoon.app.data.repo.albumsQuery
import com.nekotoon.app.data.repo.categoryFeedQuery
import com.nekotoon.app.data.repo.rankingQuery
import com.nekotoon.app.data.repo.recommendQuery
import com.nekotoon.app.data.repo.relatedRecommendQuery
import com.nekotoon.app.data.repo.searchQuery
import com.nekotoon.app.data.repo.userAlbumsQuery
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApiUrlsTest {

    private val base = "https://api.wnacgapp1.date"

    @Test
    fun `基本形状`() {
        assertEquals(
            "https://api.wnacgapp1.date/?ctl=api&act=home",
            apiUrl(base, "home"),
        )
    }

    @Test
    fun `搜索参数名必须是 kw 而不是 q`() {
        val url = apiUrl(base, "search", mapOf("kw" to "nurse", "page" to "2"))

        assertTrue("必须带 kw", url.contains("kw=nurse"))
        assertTrue("必须带 page", url.contains("page=2"))
        // ⚠️ 用 q= 会返回 openresty 404；响应体里那个 "q":"" 是误导字段
        assertFalse("不能用 q", url.contains("q=nurse"))
    }

    @Test
    fun `中文关键词会被 URL 编码`() {
        val url = apiUrl(base, "search", mapOf("kw" to "漢化"))

        assertFalse("不能把原始中文塞进 URL", url.contains("漢化"))
        assertTrue(url.contains("kw="))
    }

    @Test
    fun `分类参数名必须是 cate_id 而不是 cate`() {
        val url = apiUrl(base, "albums", mapOf("cate_id" to "5", "page" to "1"))

        assertTrue("必须带 cate_id", url.contains("cate_id=5"))
        assertTrue("必须带 page", url.contains("page=1"))
        // ⚠️ 服务端静默忽略未知参数：cate=5 / cate=0 / 不带参数返回**同一份全量列表**
        // （pages 都是 24910），不报错也不返回空。
        // 症状是「点任何分类列表都不变」——所以这条必须钉死。
        assertFalse("不能用 cate", url.contains("cate=5"))
    }

    @Test
    fun `推荐位参数名必须是 rand 加 pool 加 limit`() {
        val url = apiUrl(base, "ranking", recommendQuery(cateId = 5, rand = 42))

        assertTrue("必须带 rand", url.contains("rand=42"))
        assertTrue("必须带 pool=200", url.contains("pool=200"))
        assertTrue("必须带 limit=12", url.contains("limit=12"))
        assertTrue("必须带 cate_id", url.contains("cate_id=5"))
        // ⚠️ 官方那次调用没传 type。传了的话「参数被忽略就退化成默认榜」这条下限就不成立了 ——
        // 反而会明确锁死在某个榜上。
        assertFalse("不能带 type", url.contains("type="))
    }

    @Test
    fun `新推荐区块参数必须是 aid 加 limit`() {
        // also_read / tag_rec 共用同一份参数；服务端对未知参数静默忽略，名字错了不会报错
        val url = apiUrl(base, "also_read", relatedRecommendQuery(aid = 385414))

        assertTrue("必须带 aid", url.contains("aid=385414"))
        assertTrue("必须带 limit=12", url.contains("limit=12"))
        assertFalse("不能带 cate_id", url.contains("cate_id"))
    }

    @Test
    fun `投稿者列表首页带 uid 和 limit 不带 cursor`() {
        val url = apiUrl(base, "user_albums", userAlbumsQuery(uid = 3, cursor = null))

        assertTrue("必须带 act=user_albums", url.contains("act=user_albums"))
        assertTrue("必须带 uid", url.contains("uid=3"))
        assertTrue("必须带 limit=24", url.contains("limit=24"))
        // 首页不带游标 —— 这个接口不是 page 翻页
        assertFalse("首页不能带 cursor", url.contains("cursor"))
        assertFalse("不能用 page 翻页", url.contains("page="))
    }

    @Test
    fun `投稿者列表翻页带 cursor`() {
        val url = apiUrl(base, "user_albums", userAlbumsQuery(uid = 3, cursor = 120))

        assertTrue(url.contains("uid=3"))
        assertTrue(url.contains("cursor=120"))
        assertTrue(url.contains("limit=24"))
    }

    @Test
    fun `cate_id 为 0 时不传`() {
        val url = apiUrl(base, "ranking", recommendQuery(cateId = 0, rand = 42))

        assertTrue(url.contains("rand=42"))
        // 0 是「未分类」，传过去等于把池子抽空
        assertFalse("未分类不能传 cate_id", url.contains("cate_id"))
    }

    @Test
    fun `null 参数被忽略`() {
        val url = apiUrl(base, "albums", mapOf("cate_id" to "5", "page" to null))

        assertTrue(url.contains("cate_id=5"))
        assertFalse(url.contains("page"))
    }

    @Test
    fun `base 带结尾斜杠不会产生双斜杠`() {
        assertEquals(
            apiUrl(base, "home"),
            apiUrl("$base/", "home"),
        )
    }

    @Test
    fun `服务端下发的 base 带 https 前缀可直接使用`() {
        // app_config 的 domains.api 是带协议的；domains.img 才是裸域名
        val url = apiUrl("https://api.wnapi3.cfd", "detail", mapOf("aid" to "385414"))

        assertTrue(url.startsWith("https://api.wnapi3.cfd/?"))
        assertTrue(url.contains("aid=385414"))
    }

    @Test
    fun `unwrap 在 code 非 0 时抛 ApiException`() {
        val envelope = com.nekotoon.app.data.api.dto.ApiEnvelope<Int>(code = 404, msg = "作品不存在")

        val error = runCatching { envelope.unwrap() }.exceptionOrNull()

        assertTrue(error is ApiException)
        assertEquals(404, (error as ApiException).code)
        assertTrue(error.isNotFound)
    }

    @Test
    fun `unwrap 在 code 为 0 时返回 data`() {
        val envelope = com.nekotoon.app.data.api.dto.ApiEnvelope(code = 0, data = "ok")

        assertEquals("ok", envelope.unwrap())
    }

    @Test
    fun searchQueryDefaults() {
        val url = apiUrl(base, "search", searchQuery(keyword = "nurse", page = 1))

        assertTrue(url.contains("kw=nurse"))
        assertTrue(url.contains("page=1"))
        assertTrue(url.contains("sort=new"))
        assertFalse(url.contains("cate="))
        assertFalse(url.contains("ai="))
        assertFalse(url.contains("&c="))
        assertEquals(setOf("ctl", "act", "kw", "page", "sort"), url.toHttpUrl().queryParameterNames)
    }

    @Test
    fun searchTermsAreEncodedOnceAndRetainedOnNextPage() {
        val terms = SearchTerms(
            uploaders = listOf("A + B", "12345"),
            excludedUploaders = listOf("甲&乙"),
            tags = listOf("CG", "黑 白"),
            excludedTags = listOf("3D", "A#B"),
        )
        for ((page, cursor) in listOf(1 to null, 2 to "a+b=")) {
            val query = searchQuery(
                keyword = "test", page = page, sort = SearchSort.HEAT_DAY, cateIds = listOf(9, 10),
                cursor = cursor, ai = setOf(AiMod.MTR), terms = terms,
            )
            val url = apiUrl(base, "search", query).toHttpUrl()
            assertEquals("test", url.queryParameter("kw"))
            assertEquals("heat_day", url.queryParameter("sort"))
            assertEquals("9,10", url.queryParameter("cate"))
            assertEquals("mtr", url.queryParameter("ai"))
            assertEquals("A + B,12345", url.queryParameter("u"))
            assertEquals("甲&乙", url.queryParameter("xu"))
            assertEquals("CG,黑 白", url.queryParameter("tag"))
            assertEquals("3D,A#B", url.queryParameter("xtag"))
            assertEquals(cursor, url.queryParameter("c"))
            assertEquals(page.toString(), url.queryParameter("page"))
        }
    }

    @Test
    fun onlySelectedTermFieldsAreSent() {
        val baseline = searchQuery("key", 1)
        val terms = SearchTerms(tags = listOf("tag one", "tag two"))
        assertEquals(baseline + ("tag" to "tag one,tag two"), searchQuery("key", 1, terms = terms))
    }

    @Test
    fun searchAiFiltersCanBeUsedIndividually() {
        val color = searchQuery("test", 1, ai = setOf(AiMod.MCOLOR))
        val translation = searchQuery("test", 1, ai = setOf(AiMod.MTR))

        assertEquals("mcolor", color["ai"])
        assertEquals("mtr", translation["ai"])
        assertFalse(color.containsKey("cate"))
    }

    @Test
    fun searchQueryWithSortCateAndCursor() {
        val url = apiUrl(
            base,
            "search",
            searchQuery(
                keyword = "nurse",
                page = 2,
                sort = SearchSort.HEAT_WEEK,
                cateIds = listOf(1, 9, 10),
                cursor = "abc123",
                ai = setOf(AiMod.MCOLOR, AiMod.MTR),
            ),
        )

        assertTrue(url.contains("kw=nurse"))
        assertTrue(url.contains("page=2"))
        assertTrue(url.contains("sort=heat_week"))
        assertTrue(url.contains("cate=1%2C9%2C10") || url.contains("cate=1,9,10"))
        assertTrue(url.contains("ai=mtr%2Cmcolor") || url.contains("ai=mtr,mcolor"))
        assertTrue(url.contains("c=abc123"))
    }

    @Test
    fun categoryAndRankingFeedsReplacePageWithCursor() {
        assertEquals(
            mapOf("cate_id" to "7", "page" to "1", "limit" to "24"),
            categoryFeedQuery(7, 1, null),
        )
        assertEquals(
            mapOf("cate_id" to "7", "cursor" to "42", "limit" to "24"),
            categoryFeedQuery(7, 2, 42L),
        )
        assertEquals(
            mapOf("type" to "week", "page" to "1", "limit" to "20"),
            rankingQuery(RankingType.WEEK, 1, null),
        )
        assertEquals(
            mapOf("type" to "week", "cursor" to "4294967297", "limit" to "20"),
            rankingQuery(RankingType.WEEK, 2, 4294967297L),
        )
    }

    @Test
    fun homeSupplementUsesNumberedPaginationWithAStablePageSize() {
        val plain = apiUrl(base, "albums", albumsQuery(cateId = 7, page = 2))
        assertTrue(plain.contains("cate_id=7"))
        assertTrue(plain.contains("page=2"))
        assertTrue(plain.contains("paged=1"))
        assertTrue(plain.contains("limit=24"))
        assertFalse(plain.contains("cate=7"))

        val limited = apiUrl(base, "albums", albumsQuery(cateId = 22, page = 1, limit = HOME_EXTRA_SECTION_LIMIT))
        assertTrue(limited.contains("cate_id=22"))
        assertTrue(limited.contains("page=1"))
        assertTrue(limited.contains("limit=$HOME_EXTRA_SECTION_LIMIT"))
    }
}
