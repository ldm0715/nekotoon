package com.wnacgreader.app.data.repo

import com.wnacgreader.app.data.net.ImageHostMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [ReaderPage.alternates] 是「加载失败换下一个图片域名」的唯一数据来源。
 *
 * 这里锁死的关键陷阱：候选**必须从原始 URL 派生**。对已经换过域名的 URL
 * 再调一次 `ImageHostMapper.map()` 是空操作（`subdomainOf` 返回 null），
 * 六个域名会塌成同一个 URL，降级链直接失效。
 */
class ReaderPageTest {

    private val verify = "1789624800-Wg1ylDk8YNCk"
    private val raw = "//img5.wnacg.download/data/3854/14/0001.webp?verify=$verify"
    private val domains = listOf("qy0.ru", "wnimg1.cfd", "wnimg2.cfd")

    private fun page(
        rawUrl: String = raw,
        rawLq: String? = null,
        primary: String = "qy0.ru",
    ) = ReaderPage(
        index = 0,
        rawUrl = rawUrl,
        rawLowQualityUrl = rawLq,
        url = ImageHostMapper.map(rawUrl, primary),
        lowQualityUrl = rawLq?.let { ImageHostMapper.map(it, primary) },
        width = 1600,
        height = 1200,
    )

    @Test
    fun `alternates 返回除当前首选之外的全部域名候选`() {
        assertEquals(
            listOf(
                "https://img5.wnimg1.cfd/data/3854/14/0001.webp?verify=$verify",
                "https://img5.wnimg2.cfd/data/3854/14/0001.webp?verify=$verify",
            ),
            page().alternates(highSpeed = false, imgDomains = domains),
        )
    }

    @Test
    fun `alternates 绝不包含当前正在用的那个 URL`() {
        val p = page()
        assertTrue(p.alternates(false, domains).none { it == p.url })
    }

    /**
     * 这条是防回归的核心：如果哪天有人把 [ReaderPage.alternates] 改成基于
     * `url`（已换过域名）而不是 `rawUrl` 派生，候选数会从 2 掉到 0。
     */
    @Test
    fun `alternates 必须基于原始 URL 派生 否则降级链会塌掉`() {
        val p = page()

        assertEquals(2, p.alternates(highSpeed = false, imgDomains = domains).size)

        // 陷阱本身：拿已经换过域名的 URL 去生成候选，只会得到它自己
        val stale = ImageHostMapper.candidates(p.url, domains).distinct()
        assertEquals(listOf(p.url), stale)
    }

    @Test
    fun `高速模式下 alternates 走 lq 那一路`() {
        val rawLq = "//webp.wnacg.download/data/3854/14/0001.webp.w1280.webp?verify=$verify"
        val p = page(rawLq = rawLq)

        assertEquals(
            listOf(
                "https://webp.wnimg1.cfd/data/3854/14/0001.webp.w1280.webp?verify=$verify",
                "https://webp.wnimg2.cfd/data/3854/14/0001.webp.w1280.webp?verify=$verify",
            ),
            p.alternates(highSpeed = true, imgDomains = domains),
        )
    }

    @Test
    fun `没有 lq 时高速模式回退到原图 候选也跟着回退`() {
        val p = page(rawLq = null)

        assertEquals(p.url, p.urlFor(highSpeed = true))
        assertEquals(p.alternates(false, domains), p.alternates(true, domains))
    }

    @Test
    fun `只有 qy0_ru 可选时没有候选 但不崩`() {
        assertEquals(emptyList<String>(), page().alternates(highSpeed = false, imgDomains = listOf("qy0.ru")))
    }

    @Test
    fun `dataFor 本地文件优先于远程 URL`() {
        val local = java.io.File("/tmp/page_00000.img")
        val p = page().copy(localFile = local)

        assertEquals(local, p.dataFor(highSpeed = false))
        assertEquals(local, p.dataFor(highSpeed = true))
        // URL 仍然在，联网重载时要用
        assertTrue(p.urlFor(false).startsWith("https://img5.qy0.ru/"))
    }
}
