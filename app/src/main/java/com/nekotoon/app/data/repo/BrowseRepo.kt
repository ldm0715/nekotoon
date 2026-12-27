package com.nekotoon.app.data.repo

import com.nekotoon.app.data.api.WnacgService
import com.nekotoon.app.data.api.apiUrl
import com.nekotoon.app.data.api.dto.AiMod
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.data.api.dto.AlbumDetail
import com.nekotoon.app.data.api.dto.AlbumListData
import com.nekotoon.app.data.api.dto.CategoryNode
import com.nekotoon.app.data.api.dto.CategoryTreeData
import com.nekotoon.app.data.api.dto.ChapterBrief
import com.nekotoon.app.data.api.dto.ChaptersData
import com.nekotoon.app.data.api.dto.HomeData
import com.nekotoon.app.data.api.dto.HomeSection
import com.nekotoon.app.data.api.dto.RankingType
import com.nekotoon.app.data.api.dto.SearchSort
import com.nekotoon.app.data.api.dto.SuggestData
import com.nekotoon.app.data.api.unwrap
import com.nekotoon.app.data.net.LineManager
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlin.random.Random

/** 官方包里「热门推荐」的池子大小。**取值来自反编译产物，未经真机实锤**，见 [BrowseRepo.recommend]。 */
private const val RECOMMEND_POOL = 200

/** `user_albums` 每页条数。官方客户端不传时默认 24（反编译产物），这里显式传同一个值。 */
internal const val USER_ALBUMS_LIMIT = 24

private const val CATEGORY_PAGE_SIZE = 24
private const val RANKING_PAGE_SIZE = 20

/**
 * 详情页每块推荐**最多**画几张。三块（看过这本的人也看了 / 相似标签推荐 / 热门推荐）
 * 共用这一个值 —— 新接口的客户端默认值也是 12。
 *
 * ⚠️ **`internal` 是有意的**：详情页渲染时还要拿它再 `take()` 一次兜底
 * （服务端不认 `limit` 就会返回自己的默认条数）。两处各写一个数字迟早会漂 ——
 * 请求 12 张却渲染 20 张这种事不该靠人对齐。
 */
internal const val RECOMMEND_LIMIT = 12

/**
 * 浏览相关的全部接口。
 *
 * 每个方法都经 [LineManager.withLine] 执行 —— 它只把当前的线路 base 交给调用方，
 * **不重试、不切换**。换线路只有用户在设置页点某一行、或点顶栏 ↻ 测速这两条路。
 */
class BrowseRepo(
    private val service: WnacgService,
    private val lines: LineManager,
) {

    suspend fun home(): HomeData = lines.withLine { base ->
        service.home(apiUrl(base, "home")).unwrap()
    }

    internal fun homeCategoryPages(pageSize: Int) = HomeCategoryPages(pageSize) { cateId, page, limit ->
        albums(cateId, page, limit)
    }

    /** 并发获取首页和额外分类，保留原始分组供手机和轮播使用。 */
    internal suspend fun homeSections(categories: HomeCategoryPages): HomeData = coroutineScope {
        val baseDeferred = async { home() }
        val extraDeferreds = HOME_EXTRA_SECTIONS.map { spec ->
            async {
                val items = categories.firstPage(spec.cateId).take(HOME_EXTRA_SECTION_LIMIT)
                if (items.isEmpty()) {
                    null
                } else {
                    val title = cachedTree
                        ?.firstOrNull { it.id == spec.cateId }
                        ?.name
                        ?.takeIf { it.isNotBlank() }
                        ?: spec.title
                    HomeSection(title = title, cate_id = spec.cateId, items = items)
                }
            }
        }
        val base = baseDeferred.await()
        val extras = extraDeferreds.awaitAll().filterNotNull()
        HomeData(sections = mergeHomeSections(base.sections, extras))
    }

    /**
     * 取一个**原始封面 URL** 当图片域名测速的样本。
     *
     * 封面 URL 不带 `verify`，可以持久化；页图 URL 不行（签名按 6 小时轮换）。
     * 返回的是 `//t4.wnacg.download/...` 这种原样值 —— **不要拿去喂 Coil**，
     * 它是 NXDOMAIN，只用来提取 subdomain。
     */
    suspend fun firstCoverSample(): String? = home()
        .sections.asSequence()
        .flatMap { it.items.asSequence() }
        .map { it.cover }
        .firstOrNull { it.isNotBlank() }

    @Volatile
    private var cachedTree: List<CategoryNode>? = null

    /** 分类可能增减，**动态取树**而不是写死 ID 表。成功后写入进程内缓存供搜索筛选复用。 */
    suspend fun categoryTree(): CategoryTreeData = lines.withLine { base ->
        service.categoryTree(apiUrl(base, "category_tree")).unwrap().also { data ->
            if (data.tree.isNotEmpty()) cachedTree = data.tree
        }
    }

    /** 优先返回内存缓存的分类树，避免搜索页每次进入重复请求 `category_tree`。 */
    suspend fun categoryTreeCached(): List<CategoryNode> =
        cachedTree ?: categoryTree().tree

    /**
     * 分类下的相册列表。
     *
     * ⚠️ 参数名是 **`cate_id`**，不是 `cate`。实测（2026-09-18）：
     *
     * | 参数 | pages | 返回列表 |
     * |---|---|---|
     * | 不带 / `cate=0` / `cate=5` / `cate=19` | 24910 | **完全相同** |
     * | `cate_id=0` | 24910 | 全部 |
     * | `cate_id=5` | 17590 | 同人誌（含全部子类） |
     *
     * 服务端**静默忽略未知参数** —— 不报错、不返回空，只是照常给全量列表。
     * 所以写错参数名的症状是「点任何分类列表都不变」，且没有任何报错可循。
     *
     * 顶级 id 和子类 id **都有效**（`cate_id=5` 返回 5 旗下全部子类的作品），
     * 不需要先降到叶子分类。
     *
     * ⚠️ `albums` **不支持排序** —— 固定按最新优先（id 倒序）。
     * 不要做「按图片数排序」这类功能，API 没有对应能力。
     */
    suspend fun albums(cateId: Int, page: Int, limit: Int = CATEGORY_PAGE_SIZE): AlbumListData = lines.withLine { base ->
        service.albums(
            apiUrl(base, "albums", albumsQuery(cateId, page, limit)),
        ).unwrap().withCategoryPageCount(limit)
    }

    /** 分类列表使用无限滚动，首页推荐补齐仍通过 [albums] 按页读取。 */
    suspend fun categoryFeed(cateId: Int, page: Int, cursor: Long?): AlbumListData = lines.withLine { base ->
        service.albums(apiUrl(base, "albums", categoryFeedQuery(cateId, page, cursor))).unwrap()
    }

    /**
     * 搜索。排序、分类、AI、投稿者与标签条件在所有分页请求中保持一致。
     *
     * ⚠️ 参数名是 **`kw`**，不是 `q` —— 用 `q=` 会返回 openresty 的 HTTP 404。
     * 响应体里那个 `"q":""` 是**误导字段**，不是查询词。
     */
    suspend fun search(
        keyword: String,
        page: Int,
        sort: SearchSort = SearchSort.NEW,
        cateIds: List<Int> = emptyList(),
        cursor: String? = null,
        ai: Set<AiMod> = emptySet(),
        terms: SearchTerms = SearchTerms(),
    ): AlbumListData = lines.withLine { base ->
        service.search(
            apiUrl(base, "search", searchQuery(keyword, page, sort, cateIds, cursor, ai, terms)),
        ).unwrap()
    }

    /** 搜索联想，同样是 `kw`。 */
    suspend fun suggest(keyword: String): SuggestData = lines.withLine { base ->
        service.suggest(apiUrl(base, "suggest", mapOf("kw" to keyword))).unwrap()
    }

    /**
     * 排行榜。
     *
     * ⚠️ [type] 传错值服务端会**静默回退**到默认榜，不报错 —— 别指望通过报错发现问题。
     */
    suspend fun ranking(type: RankingType, page: Int, cursor: Long?): AlbumListData = lines.withLine { base ->
        service.ranking(apiUrl(base, "ranking", rankingQuery(type, page, cursor))).unwrap()
    }

    /**
     * 详情页「热门推荐」—— 从热门池里随机抽几本。
     *
     * 走的是同一个 `act=ranking`，但**不是排行榜**：它多带三个只有官方「推荐位」才用的参数
     * （全包里 `pool` / `rand` 各自只出现在这一处调用，不在别的地方）。
     *
     * ## ⚠️ 参数取自官方包反编译，**未经真机实锤**
     *
     * 官方那次调用形如 `api('ranking', { rand, pool: 200, limit: 12 })`，
     * 详情页那条轨道具体传什么值没能追到。服务端**静默忽略未知参数**
     * （本项目已有两次实证，见 [albums] 与 `search` 的注释），所以最坏情况是
     * 退化成一个普通榜单 —— 不报错、也不返回空。
     *
     * 验收判据：两本**不同分类**的作品拿到的推荐应该是两组不同作品；
     * 若完全相同且恰好是周榜前几本，说明这几个参数被忽略了。
     *
     * ## 两个刻意的选择
     *
     * - **不传 `type`** —— 官方那次也没传。若参数全部被忽略，拿到的就是默认榜（周榜），
     *   这是本功能可接受的下限。
     * - `rand` 取 `[1, pool - limit]` 的随机整数。它的真实语义（随机种子 / 抽样偏移 /
     *   开关真值）没能确证，而这个区间在三种解释下都成立：非零（开关为真）、
     *   落在池子范围内（偏移合法）、每次不同（种子）。确证之后改这一行即可，调用方无感。
     *
     * [cateId] 为 0（「未分类」）时**不传** —— 传 0 等于把池子抽空。
     */
    suspend fun recommend(cateId: Int): List<AlbumBrief> = lines.withLine { base ->
        service.ranking(
            apiUrl(
                base,
                "ranking",
                recommendQuery(cateId, Random.nextInt(1, RECOMMEND_POOL - RECOMMEND_LIMIT + 1)),
            ),
        ).unwrap().list
    }

    /**
     * 详情页「看过这本的人也看了」。
     *
     * ⚠️ 接口取自官方 OTA bundle（2026-10-23），**未经真机验证**。服务端若不认这个
     * action，会返回 openresty 的 404 HTML，由调用方按失败处理。
     */
    suspend fun alsoRead(aid: Long): List<AlbumBrief> = lines.withLine { base ->
        service.alsoRead(apiUrl(base, "also_read", relatedRecommendQuery(aid))).unwrap().list
    }

    /** 详情页「相似标签推荐」，来源与验证状态同 [alsoRead]。 */
    suspend fun tagRec(aid: Long): List<AlbumBrief> = lines.withLine { base ->
        service.tagRec(apiUrl(base, "tag_rec", relatedRecommendQuery(aid))).unwrap().list
    }

    /**
     * 某个投稿者的作品。**cursor 分页**：首页传 `null`，之后传上一页响应的
     * [AlbumListData.nextCursor]。
     *
     * ⚠️ `uid` 是**投稿者**（常是汉化组 / 搬运号），不是原作者 —— 本站没有原作者维度。
     * 匿名能否调用**未实测**：只验证过这个 action 存在（用不存在的 action 做对照时不返回 404）。
     */
    suspend fun userAlbums(uid: Long, cursor: Long?): AlbumListData = lines.withLine { base ->
        service.userAlbums(apiUrl(base, "user_albums", userAlbumsQuery(uid, cursor))).unwrap()
            .let { data ->
                // 头像和封面不是一回事：它是 API 域名下的相对路径（`userpic/…`），
                // 不走 `domains.img`。规则照官方 detail 映射器，见 resolveApiAsset。
                data.copy(user = data.user?.let { user ->
                    user.copy(avatar = resolveApiAsset(base, user.avatar))
                })
            }
    }
}

/**
 * 把 API 返回的相对资源路径补成绝对 URL。规则照官方 detail 映射器：
 * `http…` 原样、`//` 补 `https:`、`/` 开头直接拼 base、其余 `base + "/" + path`。
 *
 * 目前只用于投稿者头像（`userpic/…`）—— 封面走的是另一套 `ImageHostMapper`。
 */
internal fun resolveApiAsset(base: String, path: String): String {
    if (path.isBlank()) return ""
    val root = base.trimEnd('/')
    return when {
        path.startsWith("http://") || path.startsWith("https://") -> path
        path.startsWith("//") -> "https:$path"
        path.startsWith("/") -> root + path
        else -> "$root/$path"
    }
}

/** 首页补拉分组每组条数上限（兼容宽屏 5 列 x 2 行）。 */
internal const val HOME_EXTRA_SECTION_LIMIT = 10

internal data class HomeExtraSectionSpec(val cateId: Int, val title: String)

/** 官方客户端 1.2.5 首页推荐额外补拉的三个分类分组。 */
internal val HOME_EXTRA_SECTIONS: List<HomeExtraSectionSpec> = listOf(
    HomeExtraSectionSpec(cateId = 7, title = "雜誌&短篇"),
    HomeExtraSectionSpec(cateId = 22, title = "3D&漫畫"),
    HomeExtraSectionSpec(cateId = 37, title = "AI圖集"),
)

/** 官方首页推荐分组展示顺序（与 `category_tree` 顶级分类一致）。 */
private val HOME_SECTION_ORDER: List<Int> = listOf(0, 5, 6, 7, 3, 19, 22, 37)

/** 合并 `act=home` 基础分组与补拉分组，按 `cate_id` 去重并按官方顺序稳定排序。 */
internal fun mergeHomeSections(
    base: List<HomeSection>,
    extras: List<HomeSection>,
): List<HomeSection> {
    val validExtras = extras.filter { it.items.isNotEmpty() }
    if (validExtras.isEmpty()) return sortHomeSections(base)

    val extraByCate = validExtras.associateBy { it.cate_id }
    val coveredCateIds = HashSet<Int>(base.size)
    val merged = ArrayList<HomeSection>(base.size + validExtras.size)

    for (section in base) {
        val replacement = if (section.items.isEmpty()) extraByCate[section.cate_id] else null
        if (replacement != null) {
            merged += replacement
            coveredCateIds += replacement.cate_id
        } else {
            merged += section
            if (section.items.isNotEmpty()) coveredCateIds += section.cate_id
        }
    }

    for (extra in validExtras) {
        if (extra.cate_id !in coveredCateIds) {
            merged += extra
            coveredCateIds += extra.cate_id
        }
    }

    return sortHomeSections(merged)
}

private fun sortHomeSections(sections: List<HomeSection>): List<HomeSection> =
    sections.sortedBy { section ->
        val idx = HOME_SECTION_ORDER.indexOf(section.cate_id)
        if (idx >= 0) idx else Int.MAX_VALUE
    }

/** [BrowseRepo.albums] 的查询参数，独立成函数便于测试校验参数名。 */
internal fun albumsQuery(
    cateId: Int,
    page: Int,
    limit: Int = CATEGORY_PAGE_SIZE,
): Map<String, String> = buildMap {
    put("cate_id", cateId.toString())
    put("page", page.toString())
    put("paged", "1")
    put("limit", limit.toString())
}

/** 页码模式下缺少总页数时按请求的每页条数换算。 */
internal fun AlbumListData.withCategoryPageCount(limit: Int): AlbumListData {
    if ((pages ?: 0) > 0 || total == null || total <= 0 || limit <= 0 || has_more != null || ended) return this
    return copy(pages = (total - 1) / limit + 1)
}

/** 官方无限滚动在收到正数游标后只发送 cursor，旧线路没有游标时继续发送 page。 */
private fun feedQuery(filter: Pair<String, String>, page: Int, cursor: Long?, limit: Int) = buildMap {
    put(filter.first, filter.second)
    if (cursor != null && cursor > 0) put("cursor", cursor.toString()) else put("page", page.toString())
    put("limit", limit.toString())
}

internal fun categoryFeedQuery(cateId: Int, page: Int, cursor: Long?) =
    feedQuery("cate_id" to cateId.toString(), page, cursor, CATEGORY_PAGE_SIZE)

internal fun rankingQuery(type: RankingType, page: Int, cursor: Long?) =
    feedQuery("type" to type.value, page, cursor, RANKING_PAGE_SIZE)

/**
 * [BrowseRepo.recommend] 的查询参数。**独立成函数是为了让 `ApiUrlsTest` 能钉住真实的那个 map** ——
 * 在测试里重抄一遍参数表只能证明 `apiUrl` 没坏，证明不了这里没写错名字
 * （`cate` / `cate_id` 那次就是这么栽的：服务端静默忽略，没有任何报错可循）。
 */
internal fun recommendQuery(cateId: Int, rand: Int): Map<String, String?> = mapOf(
    "rand" to rand.toString(),
    "pool" to RECOMMEND_POOL.toString(),
    "limit" to RECOMMEND_LIMIT.toString(),
    // cateId = 0 是「未分类」，传 0 等于把池子抽空 —— 这种情况不传
    "cate_id" to cateId.takeIf { it > 0 }?.toString(),
)

/**
 * 新推荐区块（`also_read` / `tag_rec`）的查询参数。
 *
 * 独立成函数是为了让 `ApiUrlsTest` 能钉住真实的那个 map —— 理由同 [recommendQuery]：
 * 服务端对未知参数是**静默忽略**，写错名字不会有任何报错。
 */
internal fun relatedRecommendQuery(aid: Long): Map<String, String> = mapOf(
    "aid" to aid.toString(),
    "limit" to RECOMMEND_LIMIT.toString(),
)

/** 仅对当前搜索生效，不修改账号屏蔽规则。 */
data class SearchTerms(
    val uploaders: List<String> = emptyList(),
    val excludedUploaders: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val excludedTags: List<String> = emptyList(),
)

/**
 * [BrowseRepo.search] 的查询参数，独立成函数便于 `ApiUrlsTest` 钉死参数名。
 * `cate` 非空时以逗号拼接；`c` 为上一页返回的 `next` 游标，空串或 null 时不传。
 */
internal fun searchQuery(
    keyword: String,
    page: Int,
    sort: SearchSort = SearchSort.NEW,
    cateIds: List<Int> = emptyList(),
    cursor: String? = null,
    ai: Set<AiMod> = emptySet(),
    terms: SearchTerms = SearchTerms(),
): Map<String, String> = buildMap {
    put("kw", keyword)
    put("page", page.toString())
    put("sort", sort.value)
    if (cateIds.isNotEmpty()) put("cate", cateIds.joinToString(","))
    if (terms.uploaders.isNotEmpty()) put("u", terms.uploaders.joinToString(","))
    if (terms.excludedUploaders.isNotEmpty()) put("xu", terms.excludedUploaders.joinToString(","))
    if (terms.tags.isNotEmpty()) put("tag", terms.tags.joinToString(","))
    if (terms.excludedTags.isNotEmpty()) put("xtag", terms.excludedTags.joinToString(","))
    if (ai.isNotEmpty()) put("ai", ai.sorted().joinToString(",") { it.api })
    if (!cursor.isNullOrBlank()) put("c", cursor)
}

/**
 * [BrowseRepo.userAlbums] 的查询参数。`cursor` 为 null / 0 时不带 —— 首页本来就不带。
 *
 * 独立成函数为了 `ApiUrlsTest` 能钉住真实的那个 map，理由同 [recommendQuery]。
 */
internal fun userAlbumsQuery(uid: Long, cursor: Long?): Map<String, String> = buildMap {
    put("uid", uid.toString())
    if (cursor != null && cursor > 0) put("cursor", cursor.toString())
    put("limit", USER_ALBUMS_LIMIT.toString())
}

/** 章节列表每页条数，同官方目录弹层。 */
internal const val CHAPTERS_PAGE_LIMIT = 100

/** 章节列表最多翻几页，同官方（100 × 20 = 2000 话）。 */
internal const val CHAPTERS_MAX_PAGES = 20

/** 详情。 */
class DetailRepo(
    private val service: WnacgService,
    private val lines: LineManager,
) {
    /**
     * 相册不存在时服务端返回 `code=404`，[unwrap] 会抛 `ApiException` 且 `isNotFound` 为 true。
     * 打开合集的某一话时带上 [sid]，响应才有 `series`。
     */
    suspend fun detail(aid: Long, sid: Long? = null): AlbumDetail = lines.withLine { base ->
        service.detail(apiUrl(base, "detail", detailQuery(aid, sid))).unwrap()
    }

    /** 合集的一页章节。 */
    suspend fun chapters(sid: Long, page: Int, limit: Int = CHAPTERS_PAGE_LIMIT, desc: Boolean = false): ChaptersData =
        lines.withLine { base ->
            service.chapters(apiUrl(base, "chapters", chaptersQuery(sid, page, limit, desc))).unwrap()
        }

    /** 合集的全部章节（正序）。按 `total` 翻页，封顶 [CHAPTERS_MAX_PAGES] 页。 */
    suspend fun allChapters(sid: Long): List<ChapterBrief> {
        val all = mutableListOf<ChapterBrief>()
        for (page in 1..CHAPTERS_MAX_PAGES) {
            val data = chapters(sid, page)
            all += data.list
            if (data.list.isEmpty() || all.size >= data.total) break
        }
        return all.distinctBy { it.id }
    }
}

/** [DetailRepo.detail] 的查询参数，独立成函数理由同 [recommendQuery]。 */
internal fun detailQuery(aid: Long, sid: Long?): Map<String, String?> = mapOf(
    "aid" to aid.toString(),
    "sid" to sid?.takeIf { it > 0 }?.toString(),
)

/** [DetailRepo.chapters] 的查询参数，独立成函数理由同 [recommendQuery]。 */
internal fun chaptersQuery(sid: Long, page: Int, limit: Int, desc: Boolean): Map<String, String> = mapOf(
    "sid" to sid.toString(),
    "page" to page.toString(),
    "limit" to limit.toString(),
    "order" to if (desc) "desc" else "asc",
)
