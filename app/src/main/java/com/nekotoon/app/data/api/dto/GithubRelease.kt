package com.nekotoon.app.data.api.dto

import kotlinx.serialization.Serializable

/**
 * GitHub 的 release 响应（`/repos/{owner}/{repo}/releases/latest`）。
 *
 * 只取用得到的字段，其余靠 `Json { ignoreUnknownKeys = true }` 忽略 ——
 * GitHub 的响应字段很多，跟着它增减是本末倒置。
 */
@Serializable
data class GithubRelease(
    /** 形如 `v0.2.0`。**这是版本号的权威来源**，`name` 可能是人写的标题。 */
    val tag_name: String = "",
    val name: String = "",
    /** release 说明，**Markdown 原文**。 */
    val body: String = "",
    /** 给人看的 release 页面地址，「前往下载」跳它。 */
    val html_url: String = "",
    /** 发布时间，ISO-8601（`2026-09-21T12:34:56Z`）。弹层标题后面那个日期用它。 */
    val published_at: String = "",
    val assets: List<GithubAsset> = emptyList(),
)

/** release 里附的一个文件。本项目只会传一个 APK。 */
@Serializable
data class GithubAsset(
    val name: String = "",
    /** 直链。**会 302 到 `objects.githubusercontent.com`**，下载客户端必须跟随重定向。 */
    val browser_download_url: String = "",
    val size: Long = 0,
)
