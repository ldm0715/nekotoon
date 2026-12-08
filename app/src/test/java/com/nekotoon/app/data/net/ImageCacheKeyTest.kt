package com.nekotoon.app.data.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * 图片缓存 key 的契约。
 *
 * 期望值来自官方 `imgCacheKey`（`office/work/wnacg.js` L599765）的语义，
 * 样例 URL 取自 **2026-09-17 的实测**（见 `docs/reader-api.md`）。
 *
 * 这一层要钉住的核心是：**域名和 `verify` 签名都不进 key**。
 * 它们分别是「换线路 / 失败降级」和「6 小时 UTC 网格轮换」的产物，
 * 进了 key 就等于周期性把整个磁盘缓存作废。
 */
class ImageCacheKeyTest {

    private val verify = "1789624800-Wg1ylDk8YNCk"

    @Test
    fun `原图 key 去掉域名与 verify`() {
        assertEquals(
            "img/data/3849/90/001.webp",
            ImageHostMapper.cacheKey("//img5.wnacg.download/data/3849/90/001.webp?verify=$verify"),
        )
    }

    @Test
    fun `换成可达域名后 key 不变`() {
        // 这是整个改动的意义所在：img5.qy0.ru 与 img1.wnimg1.cfd 是同一份字节，
        // 换域名不该产生第二条缓存
        val original = ImageHostMapper.cacheKey("//img5.wnacg.download/data/3849/90/001.webp?verify=$verify")
        val mapped = ImageHostMapper.cacheKey("https://img5.qy0.ru/data/3849/90/001.webp?verify=$verify")
        val another = ImageHostMapper.cacheKey("https://img1.wnimg1.cfd/data/3849/90/001.webp?verify=$verify")

        assertEquals(original, mapped)
        assertEquals(original, another)
    }

    @Test
    fun `verify 签名轮换后 key 不变`() {
        val a = ImageHostMapper.cacheKey("//img5.wnacg.download/data/3849/90/001.webp?verify=1789603200-aaa")
        val b = ImageHostMapper.cacheKey("//img5.wnacg.download/data/3849/90/001.webp?verify=1789624800-bbb")

        assertEquals(a, b)
    }

    @Test
    fun `subdomain 的尾随数字去掉`() {
        assertEquals(
            "t/data/t/3854/14/1789580958058801.webp",
            ImageHostMapper.cacheKey("//t4.wnacg.download/data/t/3854/14/1789580958058801.webp"),
        )
    }

    @Test
    fun `低画质版的 webp subdomain 不含数字 原样保留`() {
        assertEquals(
            "webp/data/3849/90/001.webp.w1280.webp",
            ImageHostMapper.cacheKey("//webp.wnacg.download/data/3849/90/001.webp.w1280.webp?verify=$verify"),
        )
    }

    @Test
    fun `原图与低画质版是两个 key`() {
        // 路径本身就不同，天然区分 —— 不能因为「同一页」就共用一个 key
        val original = ImageHostMapper.cacheKey("//img5.wnacg.download/data/3849/90/001.webp?verify=$verify")
        val lowQuality = ImageHostMapper.cacheKey("//webp.wnacg.download/data/3849/90/001.webp.w1280.webp?verify=$verify")

        assertNotEquals(original, lowQuality)
    }

    @Test
    fun `不同页是两个 key`() {
        assertNotEquals(
            ImageHostMapper.cacheKey("//img5.wnacg.download/data/3849/90/001.webp?verify=$verify"),
            ImageHostMapper.cacheKey("//img5.wnacg.download/data/3849/90/002.webp?verify=$verify"),
        )
    }

    @Test
    fun `非 wnacg 图床的 URL 原样返回`() {
        // 与官方一致：匹配不上就什么都不做，不对别的图床做假设
        assertEquals("https://example.com/a.png", ImageHostMapper.cacheKey("https://example.com/a.png"))
        assertEquals("//cdn.other.net/x/y.jpg?q=1", ImageHostMapper.cacheKey("//cdn.other.net/x/y.jpg?q=1"))
    }

    @Test
    fun `空串与相对路径不炸`() {
        assertEquals("", ImageHostMapper.cacheKey(""))
        assertEquals("/data/3849/90/001.webp", ImageHostMapper.cacheKey("/data/3849/90/001.webp"))
    }

    @Test
    fun `没有路径时只有 subdomain`() {
        assertEquals("img", ImageHostMapper.cacheKey("//img5.wnacg.download"))
    }

    @Test
    fun `直连加速 URL 与普通图床 URL 命中同一个 key`() {
        val normal = ImageHostMapper.cacheKey("https://img5.qy0.ru/data/3849/90/001.webp?verify=$verify")
        val direct = ImageHostMapper.cacheKey(
            "https://cn.example.net/img5/data/3849/90/001.webp?verify=$verify&vt=v1.1789624800.123.0123456789abcdef0123456789abcdef01234567",
        )
        val directOffline = ImageHostMapper.cacheKey(
            "https://cn.example.net/dl/img5/data/3849/90/001.webp?verify=$verify&vt=v1.1789624800.123.0123456789abcdef0123456789abcdef01234567",
        )
        val thumbNormal = ImageHostMapper.cacheKey("https://t4.qy0.ru/data/t/3854/14/cover.webp")
        val thumbDirect = ImageHostMapper.cacheKey("https://cn.example.net/t4/data/t/3854/14/cover.webp?vt=tok")

        assertEquals(normal, direct)
        assertEquals(normal, directOffline)
        assertEquals(thumbNormal, thumbDirect)
    }
}
