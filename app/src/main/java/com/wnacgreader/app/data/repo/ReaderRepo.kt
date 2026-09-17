package com.wnacgreader.app.data.repo

import com.wnacgreader.app.data.api.WnacgService
import com.wnacgreader.app.data.api.apiUrl
import com.wnacgreader.app.data.api.dto.PagesData
import com.wnacgreader.app.data.api.unwrap
import com.wnacgreader.app.data.net.ImageHostMapper
import com.wnacgreader.app.data.net.LineManager

/** 阅读器要用的一页。URL 已经换过域名，可直接喂给 Coil。 */
data class ReaderPage(
    val index: Int,
    /** 原图，已换域名 */
    val url: String,
    /** 低画质版，已换域名；可能为空 */
    val lowQualityUrl: String?,
    val width: Int,
    val height: Int,
) {
    /**
     * [index] **一律来自数组下标**，绝不从 URL 里正则抠。
     * 页号位数不固定（`0001.webp` vs `001.webp`），正则必然失配。
     */
    val displayNumber: Int get() = index + 1

    /** 高速模式下优先用 `lq`；没有 `lq` 就退回原图。 */
    fun urlFor(highSpeed: Boolean): String =
        if (highSpeed && !lowQualityUrl.isNullOrBlank()) lowQualityUrl else url
}

class ReaderRepo(
    private val service: WnacgService,
    private val lines: LineManager,
) {
    /**
     * 拉取整本的页图列表。
     *
     * ⚠️ **每次进阅读器都要重新调用**。
     * `verify` 是纯时效签名（时间戳 = 当天 UTC 零点，按天轮换），URL 不可长期缓存；
     * 图片文件本身可以缓存。
     *
     * 换域名后加载失败时的降级由调用方用 [ImageHostMapper.candidates] 处理。
     */
    suspend fun pages(aid: Long): List<ReaderPage> {
        val data: PagesData = lines.withLine { base ->
            service.pages(apiUrl(base, "pages", mapOf("aid" to aid.toString()))).unwrap()
        }
        val imgDomains = lines.imgDomains
        val primary = imgDomains.firstOrNull()

        return data.pages.mapIndexed { index, page ->
            ReaderPage(
                index = index,
                url = primary?.let { ImageHostMapper.map(page.url, it) } ?: page.url,
                lowQualityUrl = page.lq
                    .takeIf { it.isNotBlank() }
                    ?.let { lq -> primary?.let { ImageHostMapper.map(lq, it) } ?: lq },
                width = page.w,
                height = page.h,
            )
        }
    }
}
