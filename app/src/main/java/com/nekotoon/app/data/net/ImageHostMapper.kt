package com.nekotoon.app.data.net

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * 把 API 返回的图片 URL 换成可达的域名。
 *
 * ## 规则：换**基域**，保留 **subdomain**
 *
 * ```
 * //img5.wnacg.download/data/3849/90/001.webp?verify=…
 *   └sub┘└──── base ────┘
 * → https://img5.qy0.ru/data/3849/90/001.webp?verify=…      ✅ 200 / 572788B
 * ```
 *
 * ⚠️ 实测要点（2026-09-17）：
 * 1. `*.wnacg.download` 在干净解析器下是 **NXDOMAIN** —— 不是被污染成假 IP，是**根本不存在**。
 *    所以「靠 DoH 绕过」对图片域名无效，**必须换成 `domains.img` 里的域名**。
 * 2. `app_config.domains.img` 里是**裸域名**（`qy0.ru` / `wnimg1.cfd`），
 *    **不能直接当 host 用** —— 裸 `wnimg1.cfd` 解析失败。
 *    必须拼成 `{原subdomain}.{裸域名}`，实测 `img1.wnimg1.cfd` ✅ 与 `img5.qy0.ru` 返回同样字节数。
 * 3. verify 签名**跨域名通用**，换 host 后 path/query 原样保留即可。
 *
 * ## 换哪个域名由用户决定，这里只负责「拼一次」
 *
 * 全 App 只有**一个**全局图片域名（设置页选的那个）。调用方在拿到页图列表时
 * 调**一次** [map] 把 URL 定死，之后不再改。
 *
 * **不要在下游做「失败了换下一个域名重试」** —— 这条链 2026-09-18 已删除：
 * 选哪个域名是用户的决定，程序自作主张会让用户固定的域名形同虚设。
 *
 * ⚠️ **绝不从 URL 里正则抠页号。** 页号位数不固定
 * （`aid=385414` 是 `0001.webp`，`aid=384990` 是 `001.webp`），页号一律用数组下标。
 */
object ImageHostMapper {

    /** API 下发图片 URL 的原始基域。 */
    const val ORIGIN_BASE = "wnacg.download"

    /**
     * 按 [imgDomain] 替换 host。若原 URL 不在 [ORIGIN_BASE] 下则原样返回。
     *
     * @param raw API 原样返回的 URL，通常是协议相对形式（`//` 开头）
     * @param imgDomain `app_config.domains.img` 里的**裸域名**，如 `qy0.ru`
     */
    fun map(raw: String, imgDomain: String): String {
        val url = toAbsoluteUrl(raw) ?: return raw
        val sub = subdomainOf(url.host) ?: return raw
        val bare = imgDomain.removePrefix("https://").removePrefix("http://").trimEnd('/')
        val host = if (sub.isEmpty()) bare else "$sub.$bare"
        return url.newBuilder().scheme("https").host(host).build().toString()
    }


    /**
     * 图片的**稳定标识** —— 官方 `imgCacheKey` 的等价实现（`office/work/wnacg.js` L599765）。
     *
     * ```
     * 官方原式：/^(https?:)?\/\/((?:t|img)\d+|webp)\.[^/]+(\/.*)?$/i
     *           → 子域名去掉尾随数字，路径去掉 query，两者拼接
     * ```
     *
     * **域名和 query 都不进 key**，因为这两段都是易变的传输细节：
     * - 域名：换线路 / 失败降级都会换，但换的是同一份字节（实测 `img1.wnimg1.cfd`
     *   与 `img5.qy0.ru` 返回同样字节数）；
     * - query：`verify` 签名走 **6 小时 UTC 网格**轮换，一天变 4 次。
     *
     * 所以用完整 URL 当 key 等于**每 6 小时把整个磁盘缓存作废一次**，
     * 重读同一本书要整本重下。官方把图片的「身份」定义为 `(子域名, 路径)`，
     * 域名和 query 用 `reDeriveImg()` 重新推导 —— 那个函数用的是**同一个正则**。
     *
     * ```
     * https://img5.qy0.ru/data/3854/14/0001.webp?verify=1789603200-uFsuj…  → img/data/3854/14/0001.webp
     * //t4.wnacg.download/data/t/3370/28/17666028909263.gif                → t/data/t/3370/28/17666028909263.gif
     * //webp.wnacg.download/data/3854/14/0001.webp.w1280.webp?verify=…     → webp/data/3854/14/0001.webp.w1280.webp
     * ```
     *
     * 原图与 `lq` 的路径本身就不同，所以两者天然是两个 key，不会串味。
     *
     * 匹配不上时**原样返回**（与官方一致）—— 非 wnacg 图床的 URL 不做任何假设。
     */
    fun cacheKey(url: String): String {
        val direct = DIRECT_IMG_URL_PATTERN.matchEntire(url)
        if (direct != null) {
            val sub = direct.groupValues[1].lowercase().replace(TRAILING_DIGITS, "")
            return sub + direct.groupValues[2].substringBefore('?')
        }
        val m = IMG_URL_PATTERN.matchEntire(url) ?: return url
        val sub = m.groupValues[1].replace(TRAILING_DIGITS, "")
        return sub + m.groupValues[2].substringBefore('?')
    }

    /** 官方 1.2.5 OTA 的直连图片缓存 key 正则，保证直连与普通线路命中同一份缓存。 */
    private val DIRECT_IMG_URL_PATTERN =
        Regex("""^https?://[^/]+/(?:dl/)?((?:t|img)[1-5]|webp)(/data/.*)$""", RegexOption.IGNORE_CASE)

    /** 官方那一条正则，原样搬过来。 */
    private val IMG_URL_PATTERN =
        Regex("""^(?:https?:)?//((?:t|img)\d+|webp)\.[^/]+(/.*)?$""", RegexOption.IGNORE_CASE)

    private val TRAILING_DIGITS = Regex("""\d+$""")

    /**
     * 取出 subdomain；返回 `null` 表示这条 URL 不归本类管（host 不在 [ORIGIN_BASE] 下）。
     *
     * ```
     * img5.wnacg.download → "img5"
     * wnacg.download      → ""      （裸域，无 subdomain）
     * img5.qy0.ru         → null    （已经换过了，别再动）
     * ```
     */
    private fun subdomainOf(host: String): String? = when {
        host == ORIGIN_BASE -> ""
        host.endsWith(".$ORIGIN_BASE") -> host.removeSuffix(".$ORIGIN_BASE")
        else -> null
    }

    /** 把协议相对 URL（`//host/path`）补成绝对 URL。解析不了返回 `null`。 */
    private fun toAbsoluteUrl(raw: String): HttpUrl? {
        val absolute = when {
            raw.startsWith("//") -> "https:$raw"
            raw.startsWith("http://") || raw.startsWith("https://") -> raw
            else -> return null
        }
        return runCatching { absolute.toHttpUrl() }.getOrNull()
    }
}
