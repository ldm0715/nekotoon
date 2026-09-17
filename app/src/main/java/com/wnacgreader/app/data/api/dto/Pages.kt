package com.wnacgreader.app.data.api.dto

import kotlinx.serialization.Serializable

/** `act=pages&aid=` 的 `data`。阅读器的核心数据。 */
@Serializable
data class PagesData(
    val pages: List<PageImage> = emptyList(),
    val count: Int = 0,
    /** 含义未知，实测样本恒为 0；先忽略 */
    val seamless: Int = 0,
)

/**
 * 单页图片。
 *
 * ⚠️ [url] / [lq] 的 host 是 `*.wnacg.download`（**DNS 下不存在，NXDOMAIN**），
 * 必须过 `ImageHostMapper` 替换。
 * ⚠️ 两者都**自带 verify 签名**，去掉会返回 403。签名是纯时效的（当天 UTC 零点轮换），
 * 所以**每次进阅读器都要重新拉 `act=pages`**，URL 不可长期缓存；图片文件本身可以缓存。
 */
@Serializable
data class PageImage(
    /** 原图（含 verify） */
    val url: String,
    /** 低画质版（`*.w1280.webp`，含 verify），用于高速模式 */
    val lq: String = "",
    /** 原始宽度，建议用来预分配占位避免布局跳动 */
    val w: Int = 0,
    /** 原始高度 */
    val h: Int = 0,
) {
    /**
     * 页号**一律用数组下标**，绝不从 URL 里正则抠。
     *
     * 页号位数不固定：`aid=385414` 是 `/data/3854/14/0001.webp`（4 位），
     * `aid=384990` 是 `/data/3849/90/001.webp`（3 位）。
     */
    fun isLandscape(): Boolean = w > h
}
