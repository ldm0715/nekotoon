package com.wnacgreader.app.data.api.dto

import kotlinx.serialization.Serializable

/**
 * 列表里的相册条目（`home.sections[].items[]` / `albums.list[]` / `ranking.list[]` …）。
 *
 * ⚠️ [cover] 的 host 是 `*.wnacg.download`，**不可达**，必须过 `ImageHostMapper` 替换。
 * ⚠️ `ranking` 的元素会多出 [favs] 和 [rank] 两个字段，其余接口不返回。
 */
@Serializable
data class AlbumBrief(
    val id: Long,
    val title: String,
    val cover: String,
    val cate_id: Int = 0,
    val category: String = "",
    val pages: Int = 0,
    val comments: Int = 0,
    val time: String = "",
    /** 仅 `ranking` 返回 */
    val favs: Int? = null,
    /** 仅 `ranking` 返回 */
    val rank: Int? = null,
)

/** `act=detail&aid=` 的 `data`。 */
@Serializable
data class AlbumDetail(
    val id: Long,
    val title: String,
    val cover: String,
    val cate_id: Int = 0,
    val category: String = "",
    val pages: Int = 0,
    val comments: Int = 0,
    val time: String = "",
    /** 可能为空串 */
    val desc: String = "",
    /** 可能为空数组，也可能有值 */
    val tags: List<String> = emptyList(),
    val author: String = "",
    /** 可能是空串 */
    val author_avatar: String = "",
    val author_tougao: Int = 0,
    val uid: Long = 0,
    /** 匿名恒为 0 */
    val faved: Int = 0,
    /** 匿名恒为 0 */
    val following: Int = 0,
)
