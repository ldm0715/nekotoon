package com.wnacgreader.app.data.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 期望值全部来自 **2026-09-17 的实测**，不是构造出来的。
 *
 * 最关键的一条：`aid=384990` 第 1 页换成 `img5.qy0.ru` 后实测返回
 * `HTTP 200 / image/webp / 572788 字节`。
 */
class ImageHostMapperTest {

    private val verify = "1789624800-Wg1ylDk8YNCk"

    // ---- 基本替换：换基域，保留 subdomain ----

    @Test
    fun `保留 subdomain 只换基域`() {
        val raw = "//img5.wnacg.download/data/3849/90/001.webp?verify=$verify"

        assertEquals(
            "https://img5.qy0.ru/data/3849/90/001.webp?verify=$verify",
            ImageHostMapper.map(raw, "qy0.ru"),
        )
    }

    @Test
    fun `wnimg 裸域名必须与 subdomain 拼接`() {
        // 裸 wnimg1.cfd 解析失败；img1.wnimg1.cfd 实测可达且与 img5.qy0.ru 字节数一致
        val raw = "//img1.wnacg.download/data/3849/90/001.webp?verify=$verify"

        val mapped = ImageHostMapper.map(raw, "wnimg1.cfd")

        assertEquals("https://img1.wnimg1.cfd/data/3849/90/001.webp?verify=$verify", mapped)
        assertNotEquals("裸域名不能直接当 host", "https://wnimg1.cfd/data/3849/90/001.webp", mapped)
    }

    @Test
    fun `低画质 lq 的 webp subdomain 同样保留`() {
        val raw = "//webp.wnacg.download/data/3849/90/001.webp.w1280.webp?verify=$verify"

        assertEquals(
            "https://webp.qy0.ru/data/3849/90/001.webp.w1280.webp?verify=$verify",
            ImageHostMapper.map(raw, "qy0.ru"),
        )
    }

    @Test
    fun `封面用的 t4 subdomain 同样处理`() {
        val raw = "//t4.wnacg.download/data/t/3854/14/1789580958058801.webp"

        assertEquals(
            "https://t4.qy0.ru/data/t/3854/14/1789580958058801.webp",
            ImageHostMapper.map(raw, "qy0.ru"),
        )
    }

    // ---- 边界 ----

    @Test
    fun `页号位数原样保留 绝不做正则抠取`() {
        // 4 位（aid=385414）与 3 位（aid=384990）两种样本都不能被改写
        val fourDigit = ImageHostMapper.map("//img5.wnacg.download/data/3854/14/0001.webp", "qy0.ru")
        val threeDigit = ImageHostMapper.map("//img5.wnacg.download/data/3849/90/001.webp", "qy0.ru")

        assertTrue(fourDigit.endsWith("/data/3854/14/0001.webp"))
        assertTrue(threeDigit.endsWith("/data/3849/90/001.webp"))
    }

    @Test
    fun `verify 签名原样保留`() {
        val raw = "//img5.wnacg.download/data/3849/90/001.webp?verify=$verify"

        assertTrue(ImageHostMapper.map(raw, "qy0.ru").endsWith("?verify=$verify"))
    }

    @Test
    fun `domains_img 带 https 前缀时也能处理`() {
        val raw = "//img5.wnacg.download/data/3849/90/001.webp"

        assertEquals(
            ImageHostMapper.map(raw, "qy0.ru"),
            ImageHostMapper.map(raw, "https://qy0.ru"),
        )
    }

    @Test
    fun `裸 wnacg_download 无 subdomain 时直接用图片域名`() {
        assertEquals(
            "https://qy0.ru/data/x.webp",
            ImageHostMapper.map("//wnacg.download/data/x.webp", "qy0.ru"),
        )
    }

    @Test
    fun `已经换过域名的 URL 原样返回 不重复替换`() {
        val already = "https://img5.qy0.ru/data/3849/90/001.webp?verify=$verify"

        assertEquals(already, ImageHostMapper.map(already, "wnimg1.cfd"))
    }

    @Test
    fun `相对路径与其他域名原样返回`() {
        assertEquals("userpic/abc.jpg", ImageHostMapper.map("userpic/abc.jpg", "qy0.ru"))
        assertEquals(
            "https://www.wnacg.com/x.webp",
            ImageHostMapper.map("https://www.wnacg.com/x.webp", "qy0.ru"),
        )
    }

    @Test
    fun `已带协议的 wnacg_download 也能替换`() {
        assertEquals(
            "https://img5.qy0.ru/data/a.webp",
            ImageHostMapper.map("https://img5.wnacg.download/data/a.webp", "qy0.ru"),
        )
    }

    // ---- 候选列表：用于加载失败时逐个域名重试 ----

    @Test
    fun `candidates 每个图片域名各生成一个且不重复`() {
        val raw = "//img5.wnacg.download/data/3849/90/001.webp"
        val domains = listOf("qy0.ru", "wnimg1.cfd", "wnimg2.cfd")

        val urls = ImageHostMapper.candidates(raw, domains)

        assertEquals(
            listOf(
                "https://img5.qy0.ru/data/3849/90/001.webp",
                "https://img5.wnimg1.cfd/data/3849/90/001.webp",
                "https://img5.wnimg2.cfd/data/3849/90/001.webp",
            ),
            urls,
        )
        assertEquals(urls.size, urls.distinct().size)
    }
}
