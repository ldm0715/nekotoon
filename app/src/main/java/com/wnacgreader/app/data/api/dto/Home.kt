package com.wnacgreader.app.data.api.dto

import kotlinx.serialization.Serializable

/** `act=home` 的 `data`。 */
@Serializable
data class HomeData(
    val sections: List<HomeSection> = emptyList(),
)

@Serializable
data class HomeSection(
    val title: String = "",
    val parent: String = "",
    val cate_id: Int = 0,
    val items: List<AlbumBrief> = emptyList(),
)

/** `act=category_tree` 的 `data`。 */
@Serializable
data class CategoryTreeData(
    val tree: List<CategoryNode> = emptyList(),
)

/**
 * 分类节点。
 *
 * ⚠️ 分类**可能增减**，客户端应动态取树而不是写死 ID 表。
 */
@Serializable
data class CategoryNode(
    val id: Int,
    val name: String,
    val subs: List<CategoryNode> = emptyList(),
)

/** `act=ranking` 的榜单类型。传错值服务端会**静默回退**到默认榜，不报错。 */
enum class RankingType(val value: String) {
    DAY("day"),
    WEEK("week"),
    MONTH("month"),
    YEAR("year"),
    ALL("all"),
}
