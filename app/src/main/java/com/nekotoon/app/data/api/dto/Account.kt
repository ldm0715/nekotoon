package com.nekotoon.app.data.api.dto

import kotlinx.serialization.Serializable

/**
 * `act=login` / `act=me` 的 `data`。
 *
 * 字段取自官方 1.2.5 bundle 的 `setUser`（`uid` / `username` / `account` / `avatar` / `psign` / `sex`）。
 * [avatar] 是相对路径（`userpic/…`），展示前要经 `resolveApiAsset` 补成绝对 URL。
 */
@Serializable
data class AccountData(
    @Serializable(with = FlexibleLongSerializer::class)
    val uid: Long = 0,
    val username: String = "",
    val account: String = "",
    val avatar: String = "",
    /** 个人签名（`act=me` 返回）。 */
    val psign: String = "",
    /** 性别编码：1 男 / 2 女 / 3 保密（默认）。 */
    @Serializable(with = FlexibleIntSerializer::class)
    val sex: Int = UserSex.SECRET.code,
    /** 当前账号是否处于中国大陆环境（仅 `act=me` 返回）。 */
    @Serializable(with = FlexibleIntSerializer::class)
    val is_cn: Int = 0,
    /** 登录接口返回的会话凭据，后续 `ctl=api` 请求经 `X-Pwa-Auth` 头携带。 */
    val pwa_auth: String = "",
)

/** 用户性别（编码对齐官方 1.2.5 客户端 `u_sex`）。 */
enum class UserSex(val code: Int, val label: String) {
    MALE(1, "男"),
    FEMALE(2, "女"),
    SECRET(3, "保密"),
    ;

    companion object {
        fun fromCode(code: Int): UserSex = entries.firstOrNull { it.code == code } ?: SECRET
    }
}

/** `act=upload_avatar` 的 `data`。 */
@Serializable
data class UploadAvatarData(
    val url: String = "",
)

/**
 * `act=logout` 的 `data`。
 *
 * 没有约定内容，也**不读**它 —— 登出以本地清凭据为准，服务端失败不影响结果。
 */
@Serializable
data class EmptyData(val ok: Int = 0)
