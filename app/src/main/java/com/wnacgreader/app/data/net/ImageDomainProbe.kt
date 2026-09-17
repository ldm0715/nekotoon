package com.wnacgreader.app.data.net

import com.wnacgreader.app.data.prefs.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 图片域名测速。
 *
 * ## 为什么需要一个「样本 URL」
 *
 * `app_config.domains.img` 里是**裸域名**（`qy0.ru`），不能直接当 host 用 ——
 * 必须拼成 `{原subdomain}.{裸域名}`（`img5.qy0.ru`）。而 subdomain 只有从
 * 一张真实的图片 URL 上才知道。所以探测前必须先拿到一个样本。
 *
 * 样本来自「最近一次见到的原始封面 URL」（持久化，零请求），
 * 没有就现拉一次 `act=home`。封面 URL **不带 verify**，可以放心存。
 *
 * ⚠️ **`map()` 的输入必须是原始 URL。** 拿一个已经换过域名的 URL 再换一次，
 * `subdomainOf` 会返回 null 让它原样返回 —— 六个域名会测出同一个 URL，结果全等。
 *
 * @param client 用 `HttpClients.probe` —— 无限速、不复用连接、5s 超时。
 * @param fetchSample 持久化样本缺失时的兜底获取方式。
 */
class ImageDomainProbe(
    private val client: OkHttpClient,
    private val settings: SettingsStore,
    private val fetchSample: suspend () -> String?,
) {

    /** 取一个原始（`*.wnacg.download`）图片 URL 作为探测样本。拿不到返回 `null`。 */
    suspend fun sample(): String? {
        runCatching { settings.lastCoverSample.first() }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?.let { return it }

        val fetched = runCatching { fetchSample() }.getOrNull()?.takeIf { it.isNotBlank() }
        if (fetched != null) runCatching { settings.setLastCoverSample(fetched) }
        return fetched
    }

    /**
     * 并发测每个域名，返回 `域名 -> TTFB(ms)`。失败的域名不出现在结果里。
     *
     * 只读到响应头就 `close()`，**不读 body** —— 要测的就是首字节延迟，
     * 而丢下一个未读完的响应会让 OkHttp 直接丢弃连接，正好是探测想要的行为
     * （不污染连接池、也不会真去下几百 KB 的图）。
     *
     * 不用 HEAD：openresty / Cloudflare 对 HEAD 的支持不确定，
     * 405 会让「测不到」和「不支持」混在一起没法解释。
     */
    suspend fun probeAll(raw: String, domains: List<String>): Map<String, Long> = coroutineScope {
        domains.map { domain ->
            async(Dispatchers.IO) { domain to measure(raw, domain) }
        }.awaitAll()
            .mapNotNull { (domain, ms) -> ms?.let { domain to it } }
            .toMap()
    }

    private suspend fun measure(raw: String, domain: String): Long? = withContext(Dispatchers.IO) {
        val url = runCatching { ImageHostMapper.map(raw, domain) }.getOrNull() ?: return@withContext null
        val start = System.nanoTime()
        runCatching {
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (response.isSuccessful) (System.nanoTime() - start) / 1_000_000 else null
            }
        }.getOrNull()
    }
}
