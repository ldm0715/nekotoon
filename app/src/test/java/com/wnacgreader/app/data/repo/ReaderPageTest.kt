package com.wnacgreader.app.data.repo

import com.wnacgreader.app.data.net.ImageHostMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [ReaderPage] 的取数契约。
 *
 * ⚠️ 2026-09-18 删掉了 `alternates`（「加载失败换下一个图片域名」的候选链）。
 * 全 App 只有一个全局图片域名，由 `ReaderRepo.pages()` 在**构造 ReaderPage 时**
 * 一次性换好 —— 所以这里钉的就是「换好之后 urlFor / dataFor 怎么选」。
 */
class ReaderPageTest {

    private val verify = "1789624800-Wg1ylDk8YNCk"
    private val raw = "//img5.wnacg.download/data/3854/14/0001.webp?verify=$verify"

    private fun page(
        rawUrl: String = raw,
        rawLq: String? = null,
        domain: String = "qy0.ru",
    ) = ReaderPage(
        index = 0,
        // 真实调用点就是这么构造的：进 ReaderPage 之前域名就已经换好了
        url = ImageHostMapper.map(rawUrl, domain),
        lowQualityUrl = rawLq?.let { ImageHostMapper.map(it, domain) },
        width = 1600,
        height = 1200,
    )

    @Test
    fun `原图与低画质版都已在构造时换好域名`() {
        val rawLq = "//webp.wnacg.download/data/3854/14/0001.webp.w1280.webp?verify=$verify"
        val p = page(rawLq = rawLq)

        assertEquals("https://img5.qy0.ru/data/3854/14/0001.webp?verify=$verify", p.url)
        assertEquals(
            "https://webp.qy0.ru/data/3854/14/0001.webp.w1280.webp?verify=$verify",
            p.lowQualityUrl,
        )
    }

    @Test
    fun `高速模式优先用 lq`() {
        val rawLq = "//webp.wnacg.download/data/3854/14/0001.webp.w1280.webp?verify=$verify"
        val p = page(rawLq = rawLq)

        assertEquals(p.lowQualityUrl, p.urlFor(highSpeed = true))
        assertEquals(p.url, p.urlFor(highSpeed = false))
    }

    @Test
    fun `没有 lq 时高速模式回退到原图`() {
        val p = page(rawLq = null)

        assertEquals(p.url, p.urlFor(highSpeed = true))
        assertEquals(p.url, p.urlFor(highSpeed = false))
    }

    @Test
    fun `dataFor 本地副本优先于远程 URL`() {
        val local = java.io.File("/tmp/page_00000.img")
        val p = page().copy(localModel = local)

        assertEquals(local, p.dataFor(highSpeed = false))
        assertEquals(local, p.dataFor(highSpeed = true))
        assertTrue(p.isLocal)
        // URL 仍然在，联网重载时要用
        assertTrue(p.urlFor(false).startsWith("https://img5.qy0.ru/"))
    }

    @Test
    fun `没有本地副本时 dataFor 给远程 URL`() {
        val p = page()

        assertEquals(p.url, p.dataFor(highSpeed = false))
        assertEquals(false, p.isLocal)
    }

    /**
     * SAF 下载位置下 model 是 `android.net.Uri`，不是 `File`。
     *
     * ⚠️ 这条钉的是「**别把它转成 String 再传**」。`buildWorkSafeRequest` 对
     * `data is String` 会走 `ImageHostMapper.cacheKey`（两次正则），一个
     * `content://…` 串会算出个垃圾 key，还可能和远程那条撞上 —— 表现为「本地明明有，
     * 却加载了别的图」或者干脆空白。
     *
     * 用 String 当替身是因为 `android.net.Uri` 在 JVM 单测里不存在（`isReturnDefaultValues`
     * 只会让它返回 null）。这里要验的是**类型被原样透传**，不是 Uri 本身。
     */
    @Test
    fun `本地 model 原样透传 不做任何转换`() {
        val model: Any = "content://com.android.externalstorage.documents/tree/x/document/y"
        val p = page().copy(localModel = model)

        assertTrue(p.isLocal)
        assertTrue(p.dataFor(highSpeed = false) === model)
    }

    @Test
    fun `页号一律来自数组下标`() {
        assertEquals(1, page().displayNumber)
        assertEquals(42, page().copy(index = 41).displayNumber)
    }
}
