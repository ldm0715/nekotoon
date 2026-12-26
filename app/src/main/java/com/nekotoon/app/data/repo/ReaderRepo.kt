package com.nekotoon.app.data.repo

import com.nekotoon.app.data.api.WnacgService
import com.nekotoon.app.data.api.apiUrl
import com.nekotoon.app.data.api.dto.PagesData
import com.nekotoon.app.data.api.unwrap
import com.nekotoon.app.data.net.ImageHostMapper
import com.nekotoon.app.data.net.LineManager

/**
 * 阅读器要用的一页。
 *
 * **图片域名在 `ReaderRepo.pages()` 里一次性定死**（用全局那一个，见下），
 * 喂给 Coil 的就是最终 URL —— 这里不再保留原始 URL，也不提供任何换域名的候选。
 */
data class ReaderPage(
    val index: Int,
    /** 已按**全局图片域名**换好，可直接喂给 Coil */
    val url: String,
    /** 低画质版，同样已换好；可能为空 */
    val lowQualityUrl: String?,
    val width: Int,
    val height: Int,
    /**
     * 非空表示本地已有下载好的副本 —— 离线优先用它。
     *
     * 类型是 `Any` 而不是 `File`：**内容是 `File` 还是 `android.net.Uri` 取决于下载位置**
     * （见 `DownloadStore`）。Coil 两种 model 都直接吃，所以这里不必再分叉。
     *
     * ⚠️ **绝不能塞 `String`。** `buildWorkSafeRequest` 对 `data is String` 会走
     * `ImageHostMapper.cacheKey`（两次正则），一个 `content://…` 串会算出个垃圾 key，
     * 还可能和远程那条撞上。SAF 下必须传 `android.net.Uri` 而不是它的字符串。
     */
    val localModel: Any? = null,
    /** 本地页没有远程 URL，只保留用于匹配译文和上色结果的路径。 */
    val pageKey: String = "",
) {
    /**
     * [index] **一律来自数组下标**，绝不从 URL 里正则抠。
     * 页号位数不固定（`0001.webp` vs `001.webp`），正则必然失配。
     */
    val displayNumber: Int get() = index + 1

    /** 本地有副本。三处判空（`PageImage` / `ReaderPageImage` / `ReaderPrefetch`）统一走它。 */
    val isLocal: Boolean get() = localModel != null

    /** 高速模式下优先用 `lq`；没有 `lq` 就退回原图。 */
    fun urlFor(highSpeed: Boolean): String =
        if (highSpeed && !lowQualityUrl.isNullOrBlank()) lowQualityUrl else url

    /** 喂给 Coil 的 model：**本地优先**，否则远程 URL。 */
    fun dataFor(highSpeed: Boolean): Any = localModel ?: urlFor(highSpeed)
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
     * ## 图片域名在这里一次性定死
     *
     * 用**全局的那一个**（[LineManager.imgDomains] 的首位，由设置页决定），
     * 在这里就把 `*.wnacg.download` 换成可达域名，产出的 URL 直接喂 Coil。
     *
     * **不允许在下游再换域名** —— 加载失败就报失败，由用户去设置页改。
     * 自动换域名是 2026-09-18 删掉的机制：选哪个域名是用户的决定，
     * 程序自作主张会让「线路」「域名」两处状态互相打架。
     */
    suspend fun pages(aid: Long): List<ReaderPage> {
        val data: PagesData = lines.withLine { base ->
            service.pages(apiUrl(base, "pages", mapOf("aid" to aid.toString()))).unwrap()
        }
        val domain = lines.imgDomains.firstOrNull()

        return data.pages.mapIndexed { index, page ->
            val lq = page.lq.takeIf { it.isNotBlank() }
            ReaderPage(
                index = index,
                url = domain?.let { ImageHostMapper.map(page.url, it) } ?: page.url,
                lowQualityUrl = lq?.let { raw -> domain?.let { ImageHostMapper.map(raw, it) } ?: raw },
                width = page.w,
                height = page.h,
            )
        }
    }
}
