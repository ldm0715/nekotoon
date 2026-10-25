package com.nekotoon.app.ui.search

import com.nekotoon.app.data.api.dto.AlbumBrief

/**
 * 列表的**客户端**筛选：按类型 / 语言两维收窄已加载的那批结果。
 * 搜索页与投稿者页共用 —— 两处的服务端接口都不支持筛选参数。
 *
 * 之所以是客户端的：`act=search` 只接 `kw` + `page`，服务端**静默忽略**未知参数
 * （见 `docs/reader-api.md` §3.4 与 `docs/api.md` §2.10）。所以维度只能从列表项
 * 自带的 `category` 字段里拆 —— 实测样本 `"同人誌／漢化"`，全角斜杠分两段。
 *
 * ⚠️ 第二段**不总是语言**：同人誌下有「CG畫集」、3D&漫畫下有「其他」，
 * 而寫真&Cosplay / AI圖集 根本没有第二段。取值一律照实列，不套语言白名单。
 *
 * 全是纯函数，理由同 `ui/shelf/ShelfFilter.kt`：过滤要碰 `album.category`，
 * 不该长在 `SearchScreen.kt` 里。也**不要**把这个文件挪回去。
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

/** 一个取值 + 在当前统计口径下的条数。 */
data class FacetOption(val label: String, val count: Int)

/**
 * 一维的全部选项，外加「全部」那一行的条数。
 *
 * ⚠️ [total] **不等于** `options.sumOf { it.count }` —— 语言维就是那个反例：
 * 没有第二段的条目（寫真&Cosplay / AI圖集）不进选项，但选「全部」时它们是看得见的。
 */
data class FacetGroup(
    val options: List<FacetOption> = emptyList(),
    val total: Int = 0,
)

/** 两维各自的选项与计数，外加统计口径（已加载的条数）—— 弹层要把口径写给用户看。 */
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
