package com.nekotoon.app.data.api.dto

import kotlinx.serialization.Serializable

/**
 * `act=login` / `act=me` 的 `data`。
 *
 * 字段取自官方 1.2.5 bundle 的 `setUser`（`uid` / `username` / `account` / `avatar` / `psign` / `sex`），
 * 未发实盘请求 —— 登录响应与 `me` 是否完全同形尚未真机确认，所以**全部字段带默认值**，
 * 陌生字段由 `Json.ignoreUnknownKeys` 忽略。
 *
 * [avatar] 是相对路径（`userpic/…`），展示前要经 `resolveApiAsset` 补成绝对 URL。
 */
@Serializable
data class AccountData(
    @Serializable(with = FlexibleLongSerializer::class)
    val uid: Long = 0,
    val username: String = "",
    val account: String = "",
    val avatar: String = "",
    /**
     * 当前账号是否处于中国大陆环境。仅 `act=me` 返回，登录响应不返回 ——
     * 商城页判断「能否买直连包」要用（见 `docs/api.md` §2.17）。
     */
    @Serializable(with = FlexibleIntSerializer::class)
    val is_cn: Int = 0,
    /** 登录接口返回的会话凭据，后续 `ctl=api` 请求经 `X-Pwa-Auth` 头携带。 */
    val pwa_auth: String = "",
)

/**
 * `act=logout` 的 `data`。
 *
 * 没有约定内容，也**不读**它 —— 登出以本地清凭据为准，服务端失败不影响结果。
 */
@Serializable
data class EmptyData(val ok: Int = 0)
