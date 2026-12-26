package com.nekotoon.app.data.api.dto

import kotlinx.serialization.Serializable

/**
 * 列表里的相册条目（`home.sections[].items[]` / `albums.list[]` / `ranking.list[]` …）。
 *
 * ⚠️ [cover] 的 host 是 `*.wnacg.download`，**不可达**，必须过 `ImageHostMapper` 替换。
 * ⚠️ `ranking` 的元素会多出 [favs] 和 [rank] 两个字段，其余接口不返回。
 *
 * ## 可空字段 = 「不知道」，不是 0
 *
 * [comments] / [favs] / [rank] 都是可空的，三者的「没值」含义**各不相同**，别混：
 *
 * | 字段 | 列表接口 | 书架（`toBrief()`） |
 * |---|---|---|
 * | [comments] | 真实值，**0 就是没人评论** | `null` —— 本地库里根本没这一列 |
 * | [favs] / [rank] | 只有 `ranking` 有；`albums` / `search` 是 `null` | `null` |
 *
 * 所以渲染端**不能**用 `?: 0` 兜底：`0` 会被读成事实，而它只是「不知道」。
 */
@Serializable
data class AlbumBrief(
    val id: Long,
    val title: String,
    val cover: String,
    val cate_id: Int = 0,
    val category: String = "",
    val pages: Int = 0,
    /**
     * 评论数。列表接口都会返回 —— **真实的 0 也照常显示**「0 评论」。
     * 书架那两页是本地库喂的（[com.nekotoon.app.data.repo.AlbumEntity.toBrief]），
     * 没有这一列，落在 `null` 上，于是不显示。
     */
    val comments: Int? = null,
    val time: String = "",
    /** 仅 `ranking` 返回。分类 / 搜索拿到的是 `null` = 服务端没给，**不是 0 收藏**。 */
    val favs: Int? = null,
    /** 仅 `ranking` 返回 */
    val rank: Int? = null,
    /** 合集。为真时 [pages] 是**话数**，不是页数。 */
    @Serializable(with = FlexibleBooleanSerializer::class)
    val is_series: Boolean = false,
    /** 1 连载中 / 2 完结 / 其余未知 */
    @Serializable(with = FlexibleIntSerializer::class)
    val series_status: Int = 0,
    /** 已有 AI 翻译成品。 */
    @Serializable(with = FlexibleBooleanSerializer::class)
    val has_mtr: Boolean = false,
    /** 已有 AI 上色成品。 */
    @Serializable(with = FlexibleBooleanSerializer::class)
    val has_mcolor: Boolean = false,
    val mcolor_style: String = "",
    @Serializable(with = McolorKeysSerializer::class)
    val mcolor_styles: List<String> = defaultColorStyles(mcolor_style),
    @Serializable(with = FlexibleBooleanSerializer::class)
    val drama: Boolean = false,
    @Serializable(with = FlexibleBooleanSerializer::class)
    val has_drama: Boolean = false,
)

private fun defaultColorStyles(style: String) = listOfNotNull(style.trim().takeIf { it.isNotEmpty() })

/** `user_albums` 响应里的投稿者信息。 */
@Serializable
data class UserBrief(
    val id: Long = 0,
    val name: String = "",
    /** 相对路径（`userpic/…`），展示前要经 `resolveApiAsset` 补成绝对 URL。 */
    val avatar: String = "",
    /** 投稿总数。 */
    val tougao: Int = 0,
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
    /** 登录账号在官方书架的收藏状态。 */
    @Serializable(with = FlexibleBooleanSerializer::class)
    val faved: Boolean = false,
    /** 匿名恒为 0 */
    val following: Int = 0,
    /** 合集。为真时 [pages] 是**话数**，章节走 `act=chapters&sid=`。 */
    @Serializable(with = FlexibleBooleanSerializer::class)
    val is_series: Boolean = false,
    @Serializable(with = FlexibleIntSerializer::class)
    val series_status: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    val chapters_total: Int = 0,
    /** 这一本是某个合集的一话时才有（请求带 `sid` 时返回） */
    val series: SeriesRef? = null,
    /** 是否支持 AI 翻译入口（官方 detail `mtr` 字段）。 */
    @Serializable(with = FlexibleBooleanSerializer::class)
    val mtr: Boolean = false,
    /** 是否支持 AI 上色入口（官方 detail `mcolor` 字段）。 */
    @Serializable(with = FlexibleBooleanSerializer::class)
    val mcolor: Boolean = false,
    /** 已有 AI 翻译成品。 */
    @Serializable(with = FlexibleBooleanSerializer::class)
    val has_mtr: Boolean = false,
    /** 已有 AI 上色成品。 */
    @Serializable(with = FlexibleBooleanSerializer::class)
    val has_mcolor: Boolean = false,
    /** 默认上色风格。旧响应可能只包含这一项。 */
    val mcolor_style: String = "",
    @Serializable(with = McolorKeysSerializer::class)
    val mcolor_styles: List<String> = defaultColorStyles(mcolor_style),
    @Serializable(with = FlexibleBooleanSerializer::class)
    val drama: Boolean = false,
    @Serializable(with = FlexibleBooleanSerializer::class)
    val has_drama: Boolean = false,
    @Serializable(with = FlexibleBooleanSerializer::class)
    val can_tag_edit: Boolean = false,
    @Serializable(with = FlexibleBooleanSerializer::class)
    val is_tag_priv: Boolean = false,
    @Serializable(with = FlexibleBooleanSerializer::class)
    val author_blocked: Boolean = false,
    val blocked_tags: List<String> = emptyList(),
) {
    /** 合集的话数：优先 `chapters_total`，没给就用 [pages]（官方卡片也是读 `pages`） */
    val chapterCount: Int get() = if (chapters_total > 0) chapters_total else pages
}
