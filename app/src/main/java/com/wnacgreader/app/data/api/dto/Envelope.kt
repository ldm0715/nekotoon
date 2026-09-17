package com.wnacgreader.app.data.api.dto

import kotlinx.serialization.Serializable

/**
 * 所有接口的统一信封。
 *
 * ⚠️ 服务端**恒返回 HTTP 200**，错误在 body 的 [code] 里，不要依赖 HTTP 状态码。
 *
 * | code | 含义 |
 * |---|---|
 * | `0` | 成功 |
 * | `1` | 参数错误 |
 * | `401` | 需要登录（阅读器接口不会出现） |
 * | `404` | 作品不存在 |
 */
@Serializable
data class ApiEnvelope<T>(
    val code: Int,
    val msg: String? = null,
    val data: T? = null,
)

/**
 * `app_config` 的 `data`。
 *
 * ⚠️ [payload] 是**一个 JSON 字符串**，不是对象，需要二次解析成 [AppConfigPayload]。
 */
@Serializable
data class AppConfigData(
    val payload: String,
    val sig: String? = null,
)

/**
 * 分页列表的通用 `data`。`albums` / `search` / `ranking` 共用。
 *
 * 字段全部可选：`albums` 给 `total`+`pages`，`search` 给 `count`+`q`，`ranking` 只给 `list`+`page`。
 */
@Serializable
data class AlbumListData(
    val list: List<AlbumBrief> = emptyList(),
    val total: Int? = null,
    val pages: Int? = null,
    val page: Int = 1,
    val count: Int? = null,
    val has_more: Int? = null,
    /** ⚠️ 误导性字段：`search` 恒返回空串，**不代表查询词**。查询词在请求参数 `kw` 里。 */
    val q: String? = null,
)

@Serializable
data class SuggestData(
    val list: List<String> = emptyList(),
    val kw: String = "",
)

@Serializable
data class CommentsData(
    val list: List<Comment> = emptyList(),
    val count: Int = 0,
    val page: Int = 1,
    val has_more: Int = 0,
)

@Serializable
data class Comment(
    val id: Long = 0,
    val content: String = "",
    val time: String = "",
    val author: String = "",
)
