package com.nekotoon.app.ui.search

import com.nekotoon.app.data.api.dto.AiMod
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.data.api.dto.CategoryNode
import com.nekotoon.app.data.api.dto.ContentBlocks
import com.nekotoon.app.data.api.dto.SearchSort
import com.nekotoon.app.data.repo.SearchTerms

/**
 * 列表筛选纯函数（类型 / 语言两维相乘）。
 *
 * - 搜索页走**服务端筛选**：把 `SearchFilter` 经 `category_tree` 映射成 `cate=` 分类 ID 列表，
 *   由 `act=search` 直接返回过滤后的结果与全量 `facets` 计数（[resolveCateIds] / [serverSearchFacets]）。
 * - 投稿者页（`act=user_albums`）服务端无筛选参数，仍走客户端过滤（[matchesFilter] / [searchFacets]）。
 */

/** 分类的分隔符。站点用的是全角（实测 `"同人誌／漢化"`），半角顺带吃。 */
private const val SEPARATOR = '／'
private const val SEPARATOR_ASCII = '/'

/** 空分类的回落文案，与 `AlbumGrid` 封面右上角那枚胶囊取的是同一个词。 */
private const val UNCATEGORIZED = "未分类"

/**
 * 筛选条件。两个都是 `null` = 不过滤 ——「全部」是**一个取值**，不是「没选」，
 * 所以它由 `null` 表示，而不是空串（同 `titleMatches` 对「没有条件」的处理）。
 */
data class SearchFilter(val type: String? = null, val variant: String? = null) {
    val active: Boolean get() = type != null || variant != null
}

internal val SearchSort.filterLabel: String
    get() = if (this == SearchSort.NEW) "最新" else label + "热门"

/** 面板一次提交全部条件，分类和语言共用同一份分类统计。 */
internal data class SearchCriteria(
    val sort: SearchSort = SearchSort.NEW,
    val category: SearchFilter = SearchFilter(),
    val ai: Set<AiMod> = emptySet(),
    val terms: SearchTerms = SearchTerms(),
) {
    val generalLabels: List<String> = buildList {
        if (sort != SearchSort.NEW) add(sort.filterLabel)
        category.type?.let { add(it) }
        category.variant?.let { add(it) }
        if (ai.isNotEmpty()) add(ai.sorted().joinToString(" / ") { it.label })
    }

    val generalCount: Int get() = generalLabels.size

    val termCount: Int get() = with(terms) {
        listOf(uploaders, excludedUploaders, tags, excludedTags).count { it.isNotEmpty() }
    }

    val activeCount: Int get() = generalCount + termCount

    fun sameFacetScope(other: SearchCriteria): Boolean =
        sort == other.sort && ai == other.ai && terms == other.terms

    /** 显式提交开启新搜索，翻页和刷新沿用原条件。 */
    fun forNewSearch(sameKeyword: Boolean): SearchCriteria =
        if (sameKeyword) copy(terms = terms.copy(excludedUploaders = emptyList(), excludedTags = emptyList()))
        else SearchCriteria()
}

internal fun splitSearchTerms(input: String): List<String> =
    input.split(',', '，', '、', '\n', '\r').map { it.trim() }.filter { it.isNotEmpty() }.distinct()

private fun ContentBlocks.hasUploader(term: String): Boolean = uploaders.any {
    it.name.trim() == term || (it.uid > 0L && it.uid.toString() == term)
}

internal fun SearchTerms.withoutAccountBlocks(rules: ContentBlocks): SearchTerms = copy(
    excludedUploaders = excludedUploaders.filterNot { rules.hasUploader(it) },
    excludedTags = excludedTags.filterNot { it in rules.tags },
)

internal fun SearchTerms.appendExclusions(uploaders: String, tags: String, rules: ContentBlocks): SearchTerms =
    copy(
        excludedUploaders = (excludedUploaders + splitSearchTerms(uploaders)).distinct(),
        excludedTags = (excludedTags + splitSearchTerms(tags)).distinct(),
    ).withoutAccountBlocks(rules)

internal fun SearchTerms.conflictMessage(rules: ContentBlocks = ContentBlocks()): String? {
    if (uploaders.any { rules.hasUploader(it) }) return "只看的投稿者已被账号屏蔽，请先在设置中解除"
    if (tags.any { it in rules.tags }) return "只看的标签已被账号屏蔽，请先在设置中解除"
    val uploader = uploaders.firstOrNull { it in excludedUploaders }
    if (uploader != null) return "投稿者「$uploader」不能同时只看和屏蔽"
    val tag = tags.firstOrNull { it in excludedTags }
    if (tag != null) return "标签「$tag」不能同时只看和屏蔽"
    return null
}

/** 一个取值 + 在当前统计口径下的条数（服务端未下发 facets 时可为 null）。 */
data class FacetOption(val label: String, val count: Int?)

/**
 * 一维的全部选项，外加「全部」那一行的条数。
 *
 * ⚠️ [total] **不等于** `options.sumOf { it.count }` —— 语言维就是那个反例：
 * 没有第二段的条目（寫真&Cosplay / AI圖集）不进选项，但选「全部」时它们是看得见的。
 */
data class FacetGroup(
    val options: List<FacetOption> = emptyList(),
    val total: Int? = null,
)

/** 两维各自的选项与计数，外加统计口径（客户端筛选时为已加载条数，服务端筛选时为全量条数）。 */
data class SearchFacets(
    val types: FacetGroup = FacetGroup(),
    val variants: FacetGroup = FacetGroup(),
    val loaded: Int = 0,
)

/**
 * 把 `category` 拆成「类型 to 语言」。
 *
 * - 空串 → `未分类 to ""`；没有分隔符 → 整串就是类型，语言为空
 *   （寫真&Cosplay / AI圖集 走这条）。
 * - 语言为空的条目**在选了语言时一律不命中** —— 那一类作品本来就没有语言可言。
 */
fun albumFacets(category: String): Pair<String, String> {
    val trimmed = category.trim()
    if (trimmed.isEmpty()) return UNCATEGORIZED to ""
    val at = trimmed.indexOfFirst { it == SEPARATOR || it == SEPARATOR_ASCII }
    if (at < 0) return trimmed to ""
    val type = trimmed.substring(0, at).trim()
    return (type.ifEmpty { UNCATEGORIZED }) to trimmed.substring(at + 1).trim()
}

/** 两维**相乘**。两维都为 `null` 时全命中。 */
fun matchesFilter(album: AlbumBrief, filter: SearchFilter): Boolean =
    matchesType(album, filter.type) && matchesVariant(album, filter.variant)

private fun matchesType(album: AlbumBrief, type: String?): Boolean =
    type == null || albumFacets(album.category).first == type

private fun matchesVariant(album: AlbumBrief, variant: String?): Boolean =
    variant == null || albumFacets(album.category).second == variant

/**
 * 两维各自的选项与条数。
 *
 * ⚠️ 每维的口径是**另一维已选的值**（标准 facet 计数）：选着「漢化」时打开类型弹层，
 * 只列得出漢化的那些类型 —— 于是不存在「点了 0 结果」的死选项。
 * 自己那一维的当前取值**照样列出来**，好让用户看到它还在、并且能换掉。
 */
fun searchFacets(albums: List<AlbumBrief>, filter: SearchFilter): SearchFacets {
    val forTypes = albums.filter { matchesVariant(it, filter.variant) }
    val forVariants = albums.filter { matchesType(it, filter.type) }
    return SearchFacets(
        types = FacetGroup(tally(forTypes) { it.first }, forTypes.size),
        variants = FacetGroup(tally(forVariants) { it.second }, forVariants.size),
        loaded = albums.size,
    )
}

/** 去重计数 + 按条数降序（同数按名称），空段不列。 */
private fun tally(
    albums: List<AlbumBrief>,
    pick: (Pair<String, String>) -> String,
): List<FacetOption> = albums.asSequence()
    .map { pick(albumFacets(it.category)) }
    .filter { it.isNotEmpty() }
    .groupingBy { it }
    .eachCount()
    .map { FacetOption(it.key, it.value) }
    .sortedWith(compareByDescending<FacetOption> { it.count }.thenBy { it.label })

// ---- 服务端搜索筛选（`category_tree` + `act=search` 的 `facets`）----

/** 过滤掉 `id == 0`（「全部分類」）的有效顶级分类。 */
private fun validTopNodes(tree: List<CategoryNode>): List<CategoryNode> =
    tree.filter { it.id > 0 }

/**
 * 把 [filter] 经 [tree] 映射成发给 `act=search` 的 `cate=` 分类 ID 列表。
 *
 * - 只选类型：传该顶级分类自身的 ID（服务端支持顶级 ID 匹配旗下全部子类）。
 * - 只选语言：收集所有顶级分类下同名的子分类 ID，逗号拼接给 `cate=`。
 * - 同时选类型与语言：只传该顶级分类下对应子分类 ID。
 */
fun resolveCateIds(tree: List<CategoryNode>, filter: SearchFilter): List<Int> {
    if (!filter.active) return emptyList()
    val tops = validTopNodes(tree)
    val type = filter.type
    val variant = filter.variant
    return when {
        type != null && variant == null ->
            tops.filter { it.name == type }.map { it.id }

        type != null && variant != null ->
            tops.asSequence()
                .filter { it.name == type }
                .flatMap { it.subs.asSequence() }
                .filter { it.name == variant }
                .map { it.id }
                .distinct()
                .toList()

        variant != null ->
            tops.asSequence()
                .flatMap { it.subs.asSequence() }
                .filter { it.name == variant }
                .map { it.id }
                .distinct()
                .toList()

        else -> emptyList()
    }
}

/** 当前 [filter] 覆盖到的全部分类 ID（顶级分类展开包含其全部子分类），用于校验 `facets` 范围。 */
fun coveredCateIds(tree: List<CategoryNode>, filter: SearchFilter): Set<Int> {
    if (!filter.active) return emptySet()
    val tops = validTopNodes(tree)
    val type = filter.type
    val variant = filter.variant
    return when {
        type != null && variant == null -> buildSet {
            tops.filter { it.name == type }.forEach { top ->
                add(top.id)
                top.subs.forEach { add(it.id) }
            }
        }

        else -> resolveCateIds(tree, filter).toSet()
    }
}

/** 选定一维后，如果另一维在 [tree] 里不再共存，则自动清掉另一维，避免拼出空 `cate`。 */
fun coerceFilterForTree(
    tree: List<CategoryNode>,
    filter: SearchFilter,
    changed: FacetKind,
): SearchFilter {
    val type = filter.type ?: return filter
    val variant = filter.variant ?: return filter
    val tops = validTopNodes(tree)
    if (tops.isEmpty()) return filter
    val compatible = tops.any { top ->
        top.name == type && top.subs.any { it.name == variant }
    }
    if (compatible) return filter
    return when (changed) {
        FacetKind.TYPE -> filter.copy(variant = null)
        FacetKind.VARIANT -> filter.copy(type = null)
    }
}

/** 判断服务端返回的 [facets] 是否包含 [covered] 之外且篇数大于 0 的分类。 */
fun hasOtherCategoryFacets(facets: Map<String, Int>, covered: Set<Int>): Boolean =
    facets.any { (key, count) ->
        count > 0 && (key.toIntOrNull()?.let { it !in covered } ?: false)
    }

/**
 * 基于 `category_tree` 与服务端 `facets` 计算搜索页的类型 / 语言两维选项与全量篇数。
 *
 * - 每个顶级分类的篇数 = `facets[top.id] + sum(facets[sub.id])`（对齐官方 `FilterPanel`）。
 * - 每维按另一维的当前取值做交叉统计；自己那一维始终保留全量选项以便切换。
 * - [facets] 为 `null` 时（未下发或已失效），退回按 [tree] 列出全部选项，条数留空。
 */
fun serverSearchFacets(
    tree: List<CategoryNode>,
    facets: Map<String, Int>?,
    filter: SearchFilter,
    totalCount: Int? = null,
): SearchFacets {
    val tops = validTopNodes(tree)
    if (tops.isEmpty()) return SearchFacets()

    if (facets == null) {
        val typeOptions = tops
            .filter { top ->
                filter.variant == null ||
                    top.name == filter.type ||
                    top.subs.any { it.name == filter.variant }
            }
            .map { FacetOption(it.name, null) }
            .distinctBy { it.label }

        val variantSource = if (filter.type == null) tops else tops.filter { it.name == filter.type }
        val variantOptions = variantSource
            .flatMap { it.subs }
            .map { it.name }
            .distinct()
            .map { FacetOption(it, null) }

        return SearchFacets(
            types = FacetGroup(options = typeOptions, total = null),
            variants = FacetGroup(options = variantOptions, total = null),
            loaded = 0,
        )
    }

    fun countOf(id: Int): Int = facets[id.toString()] ?: 0
    fun topTotal(top: CategoryNode): Int = countOf(top.id) + top.subs.sumOf { countOf(it.id) }

    val allTotal = totalCount ?: tops.sumOf(::topTotal)

    // 类型维：按已选语言交叉收敛
    val typeCounts = LinkedHashMap<String, Int>()
    tops.forEach { top ->
        val count = if (filter.variant == null) {
            topTotal(top)
        } else {
            top.subs.filter { it.name == filter.variant }.sumOf { countOf(it.id) }
        }
        if (count > 0 || top.name == filter.type) {
            typeCounts[top.name] = (typeCounts[top.name] ?: 0) + count
        }
    }
    val typeOptions = typeCounts
        .map { FacetOption(it.key, it.value) }
        .sortedWith(compareByDescending<FacetOption> { it.count ?: 0 }.thenBy { it.label })
    val typesTotal = if (filter.variant == null) allTotal else typeCounts.values.sum()

    // 语言维：按已选类型交叉收敛；没有子类的作品不进选项，但「全部」仍算上它们
    val variantSource = if (filter.type == null) tops else tops.filter { it.name == filter.type }
    val variantCounts = LinkedHashMap<String, Int>()
    variantSource.forEach { top ->
        top.subs.forEach { sub ->
            val count = countOf(sub.id)
            if (count > 0 || sub.name == filter.variant) {
                variantCounts[sub.name] = (variantCounts[sub.name] ?: 0) + count
            }
        }
    }
    val variantOptions = variantCounts
        .map { FacetOption(it.key, it.value) }
        .sortedWith(compareByDescending<FacetOption> { it.count ?: 0 }.thenBy { it.label })
    val variantsTotal = if (filter.type == null) allTotal else variantSource.sumOf(::topTotal)

    return SearchFacets(
        types = FacetGroup(options = typeOptions, total = typesTotal),
        variants = FacetGroup(options = variantOptions, total = variantsTotal),
        loaded = allTotal,
    )
}
