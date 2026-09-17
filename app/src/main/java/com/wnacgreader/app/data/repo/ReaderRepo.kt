package com.wnacgreader.app.data.repo

import com.wnacgreader.app.data.api.WnacgService
import com.wnacgreader.app.data.api.apiUrl
import com.wnacgreader.app.data.api.dto.PagesData
import com.wnacgreader.app.data.api.unwrap
import com.wnacgreader.app.data.net.ImageHostMapper
import com.wnacgreader.app.data.net.LineManager
import java.io.File

/**
 * 阅读器要用的一页。
 *
 * **同时保留原始 URL 和换过域名的 URL** —— 前者是降级候选的唯一来源
 * （见 [alternates]），后者直接喂 Coil。
 */
data class ReaderPage(
    val index: Int,
    /** API **原样**返回的 URL，host 是 `*.wnacg.download`（NXDOMAIN），含 `verify` */
    val rawUrl: String,
    val rawLowQualityUrl: String?,
    /** 已按当前主域名换过，可直接喂给 Coil */
    val url: String,
    /** 低画质版，已换域名；可能为空 */
    val lowQualityUrl: String?,
    val width: Int,
    val height: Int,
    /** 非空表示本地已有下载好的文件 —— 离线优先用它 */
    val localFile: File? = null,
) {
    /**
     * [index] **一律来自数组下标**，绝不从 URL 里正则抠。
     * 页号位数不固定（`0001.webp` vs `001.webp`），正则必然失配。
     */
    val displayNumber: Int get() = index + 1

    /** 高速模式下优先用 `lq`；没有 `lq` 就退回原图。 */
    fun urlFor(highSpeed: Boolean): String =
        if (highSpeed && !lowQualityUrl.isNullOrBlank()) lowQualityUrl else url

    /** 喂给 Coil 的 model：**本地优先**，否则远程 URL。 */
    fun dataFor(highSpeed: Boolean): Any = localFile ?: urlFor(highSpeed)

    /**
     * 换域名重试的候选（不含当前首选）。
     *
     * ⚠️ **必须从 [rawUrl] / [rawLowQualityUrl] 派生**，不能对已经换过域名的
     * [url] 再调一次 `ImageHostMapper.map()` —— 那时 `subdomainOf` 返回 null，
     * `map()` 原样返回，六个域名会得到同一个 URL，候选链完全是死的。
     */
    fun alternates(highSpeed: Boolean, imgDomains: List<String>): List<String> {
        val raw = if (highSpeed) rawLowQualityUrl ?: rawUrl else rawUrl
        val current = urlFor(highSpeed)
        return ImageHostMapper.candidates(raw, imgDomains).filter { it != current }
    }
}

class ReaderRepo(
    private val service: WnacgService,
    private val lines: LineManager,
) {
    /**
     * 拉取整本的页图列表。
     *
     * ⚠️ **每次进阅读器都要重新调用**。
     * `verify` 是纯时效签名，**实测按 6 小时 UTC 网格轮换**（时间戳是 6 小时整数倍：
     * `1789603200` = 00:00 UTC / `1789624800` = 06:00 UTC），所以单个 URL 的有效期只有
     * 0～6 小时 —— 绝不可缓存 URL，图片文件本身可以缓存。
     *
     * 换域名后加载失败时的降级由调用方用 [ReaderPage.alternates] 处理。
     */
    suspend fun pages(aid: Long): List<ReaderPage> {
        val data: PagesData = lines.withLine { base ->
            service.pages(apiUrl(base, "pages", mapOf("aid" to aid.toString()))).unwrap()
        }
        val primary = lines.imgDomains.firstOrNull()

        return data.pages.mapIndexed { index, page ->
            val rawLq = page.lq.takeIf { it.isNotBlank() }
            ReaderPage(
                index = index,
                rawUrl = page.url,
                rawLowQualityUrl = rawLq,
                url = primary?.let { ImageHostMapper.map(page.url, it) } ?: page.url,
                lowQualityUrl = rawLq?.let { lq -> primary?.let { ImageHostMapper.map(lq, it) } ?: lq },
                width = page.w,
                height = page.h,
            )
        }
    }
}
