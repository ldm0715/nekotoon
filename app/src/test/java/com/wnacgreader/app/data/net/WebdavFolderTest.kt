package com.wnacgreader.app.data.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「选择文件夹」那个浏览页依赖的两块纯逻辑：`href` 的还原、以及只留目录的 207 解析。
 *
 * 单独测的理由：浏览是靠**一层层的 `href`** 串起来的，`resolveHref` 错一点点就会
 * 「点进去跳到别的目录、或者跳到一个 404」—— 而那种症状在真机上和「服务器有问题」
 * 长得一模一样，很难往回追。
 */
class WebdavFolderTest {

    private val parent = "https://dav.example.com/dav/"

    private fun document(vararg responses: String) = buildString {
        appendLine("""<?xml version="1.0" encoding="utf-8"?>""")
        appendLine("""<D:multistatus xmlns:D="DAV:">""")
        responses.forEach { appendLine(it) }
        append("</D:multistatus>")
    }

    private fun collection(href: String, displayname: String? = null) = """
        <D:response>
          <D:href>$href</D:href>
          <D:propstat><D:prop>
            ${displayname?.let { "<D:displayname>$it</D:displayname>" }.orEmpty()}
            <D:resourcetype><D:collection/></D:resourcetype>
          </D:prop></D:propstat>
        </D:response>
    """.trimIndent()

    private fun file(href: String, displayname: String) = """
        <D:response>
          <D:href>$href</D:href>
          <D:propstat><D:prop>
            <D:displayname>$displayname</D:displayname>
            <D:resourcetype/>
          </D:prop></D:propstat>
        </D:response>
    """.trimIndent()

    // ---------------- resolveHref ----------------

    @Test
    fun `绝对路径换到父地址的 host 上`() {
        assertEquals(
            "https://dav.example.com/dav/wnacg/",
            resolveHref(parent, "/dav/wnacg/"),
        )
    }

    @Test
    fun `绝对 URL 原样用`() {
        assertEquals(
            "https://other.example.com/x/",
            resolveHref(parent, "https://other.example.com/x/"),
        )
    }

    @Test
    fun `相对路径不猜`() {
        // RFC 允许，但实测极少见；猜错就是往别处写
        assertNull(resolveHref(parent, "wnacg/"))
        assertNull(resolveHref(parent, "../up/"))
    }

    @Test
    fun `空的就算了`() {
        assertNull(resolveHref(parent, ""))
        assertNull(resolveHref(parent, "   "))
    }

    @Test
    fun `父地址本身不合法时返回 null 而不是抛`() {
        assertNull(resolveHref("不是地址", "/dav/"))
    }

    // ---------------- parsePropfindFolders ----------------

    @Test
    fun `只留目录 文件被丢掉`() {
        val xml = document(
            collection("/dav/", "dav"),
            collection("/dav/wnacg/", "wnacg"),
            file("/dav/2026-09-20.json", "2026-09-20.json"),
            file("/dav/notes.txt", "notes.txt"),
        )
        assertEquals(listOf("wnacg"), parsePropfindFolders(xml, parent).map { it.name })
    }

    @Test
    fun `父目录自己被去掉`() {
        // Depth: 1 的响应里一定有父目录自己，不去掉的话页面上会多一个「点进去还是这里」
        val xml = document(collection("/dav/", "dav"))
        assertTrue(parsePropfindFolders(xml, parent).isEmpty())
    }

    @Test
    fun `子目录给出的是可以直接再列举的绝对地址`() {
        val xml = document(collection("/dav/我的备份/", "我的备份"))
        val child = parsePropfindFolders(xml, parent).single()

        // 名字是**解码后**的显示名，地址是**编码后**的规范形式 —— 两者分工不同：
        // 名字给人看，地址直接拿去发下一个 PROPFIND。
        assertEquals("我的备份", child.name)
        assertEquals(
            "https://dav.example.com/dav/%E6%88%91%E7%9A%84%E5%A4%87%E4%BB%BD/",
            child.url,
        )
        // 自洽性：浏览页下一层就是拿它直接列举的
        assertEquals(child.url, collectionUrl(child.url))
    }

    @Test
    fun `href 是 percent-encoded 的 用 displayname 显示`() {
        // 真实服务器上中文目录名就是这个形状：href 编过码、displayname 是原文
        val xml = document(collection("/dav/%E6%88%91%E7%9A%84%E5%A4%87%E4%BB%BD/", "我的备份"))
        val child = parsePropfindFolders(xml, parent).single()
        assertEquals("我的备份", child.name)
    }

    @Test
    fun `没有 displayname 时把 href 解码出来当名字`() {
        val xml = document(collection("/dav/%E6%88%91%E7%9A%84%E5%A4%87%E4%BB%BD/"))
        assertEquals("我的备份", parsePropfindFolders(xml, parent).single().name)
    }

    @Test
    fun `按名字排序`() {
        // 服务器给的顺序各家不一样，不排的话同一次进页面看到的顺序都可能和上一次不同
        val xml = document(
            collection("/dav/c/", "c"),
            collection("/dav/a/", "a"),
            collection("/dav/b/", "b"),
        )
        assertEquals(listOf("a", "b", "c"), parsePropfindFolders(xml, parent).map { it.name })
    }

    @Test
    fun `重复的条目去重`() {
        val xml = document(
            collection("/dav/a/", "a"),
            collection("/dav/a/", "a"),
        )
        assertEquals(1, parsePropfindFolders(xml, parent).size)
    }

    @Test
    fun `空目录`() {
        assertTrue(parsePropfindFolders(document(), parent).isEmpty())
    }

    @Test
    fun `带 BOM 和坏 XML 的处理与备份列表一致`() {
        val body = document(collection("/dav/a/", "a"))
        assertEquals(1, parsePropfindFolders("\uFEFF" + body, parent).size)
        assertTrue(
            runCatching { parsePropfindFolders("<not xml", parent) }.exceptionOrNull()
                is WebdavException,
        )
    }
}
