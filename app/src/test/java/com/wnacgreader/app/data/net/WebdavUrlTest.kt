package com.wnacgreader.app.data.net

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 地址规范化。
 *
 * 这一层单独测的理由：**「什么样的地址算合法」只在这里判断一处**，
 * `webdavFileUrl` 只负责拼接。所以把全部边界都压在这个文件上就够。
 */
class WebdavUrlTest {

    private fun value(raw: String): String? = normalizeBase(raw).urlOrNull()

    private fun reason(raw: String): String? =
        (normalizeBase(raw) as? BaseUrl.Invalid)?.reason

    // ---------------- 合法 ----------------

    @Test
    fun `https 是默认那条路`() {
        val base = normalizeBase("https://dav.example.com/dav/wnacg/")
        assertTrue(base is BaseUrl.Https)
        assertEquals("https://dav.example.com/dav/wnacg", base.urlOrNull())
    }

    @Test
    fun `末尾有没有斜杠都接受 结果一样`() {
        assertEquals(
            value("https://dav.example.com/dav/wnacg/"),
            value("https://dav.example.com/dav/wnacg"),
        )
    }

    @Test
    fun `前后空白自动去掉`() {
        assertEquals("https://dav.example.com/x", value("  https://dav.example.com/x  "))
    }

    @Test
    fun `带端口和大小写协议都认`() {
        assertEquals("https://192.168.1.5:5006/dav", value("HTTPS://192.168.1.5:5006/dav/"))
        assertEquals("http://nas.local:5005/dav", value("http://nas.local:5005/dav"))
    }

    @Test
    fun `路径里可以有 at 符号`() {
        // `/` 之后的 `@` 是合法路径字符，不能被当成 userinfo 误伤
        assertEquals("https://dav.example.com/a@b", value("https://dav.example.com/a@b"))
    }

    // ---------------- 不安全的 http ----------------

    @Test
    fun `http 是合法但被标出来的一档`() {
        val base = normalizeBase("http://192.168.1.5:5005/dav")
        assertTrue("http 必须是 InsecureHttp 而不是 Invalid", base is BaseUrl.InsecureHttp)
        assertEquals("http://192.168.1.5:5005/dav", base.urlOrNull())
    }

    // ---------------- 非法 ----------------

    @Test
    fun `空地址`() {
        assertEquals("地址不能为空", reason(""))
        assertEquals("地址不能为空", reason("   "))
    }

    @Test
    fun `没有协议头或者协议不对`() {
        listOf(
            "dav.example.com/dav",
            "ftp://dav.example.com/dav",
            "file:///sdcard/dav",
            "//dav.example.com/dav",
        ).forEach { assertTrue("$it 不该被接受", reason(it) != null) }
    }

    @Test
    fun `没有主机名`() {
        assertTrue(reason("https://") != null)
        assertTrue(reason("https:///dav") != null)
    }

    @Test
    fun `带空格`() {
        assertTrue(reason("https://dav.example.com/my folder") != null)
    }

    @Test
    fun `带查询串或井号`() {
        assertTrue(reason("https://dav.example.com/dav?a=1") != null)
        assertTrue(reason("https://dav.example.com/dav#frag") != null)
    }

    @Test
    fun `地址里写了用户名密码`() {
        // 认证走我们自己的 Authorization 头，地址里再来一份只会打架
        listOf(
            "https://user:pass@dav.example.com/dav",
            "https://user@dav.example.com/dav",
        ).forEach {
            assertTrue("$it 不该被接受", reason(it) != null)
            assertTrue(reason(it)!!.contains("用户名"))
        }
    }

    // ---------------- 拼接 ----------------

    @Test
    fun `拼接就是在目录后面加文件名`() {
        assertEquals(
            "https://dav.example.com/dav/wnacg/2026-09-20.json",
            webdavFileUrl("https://dav.example.com/dav/wnacg", "2026-09-20.json"),
        )
    }

    @Test
    fun `末尾本来就有斜杠也不会拼出两道`() {
        assertEquals(
            "https://dav.example.com/dav/2026-09-20.json",
            webdavFileUrl("https://dav.example.com/dav/", "2026-09-20.json"),
        )
    }

    @Test
    fun `不会像 resolve 那样把最后一段目录当文件名吃掉`() {
        // ⚠️ 这是本文件里最要紧的一条。`base.toHttpUrl().resolve(name)` 在
        // `…/dav/wnacg`（末尾没斜杠）时会给出 `…/dav/2026-09-20.json` ——
        // **凭空丢掉一层目录**，备份就写到别人的文件夹里去了。
        val base = "https://dav.example.com/remote.php/dav/files/me/wnacg"
        assertEquals(
            "https://dav.example.com/remote.php/dav/files/me/wnacg/2026-09-20.json",
            webdavFileUrl(base, "2026-09-20.json"),
        )
    }

    @Test
    fun `空输入给 null 而不是拼出一个坏地址`() {
        assertNull(webdavFileUrl("", "2026-09-20.json"))
        assertNull(webdavFileUrl("https://dav.example.com/dav", ""))
    }

    // ---------------- 目录地址必须有末尾斜杠 ----------------

    @Test
    fun `目录地址补上末尾斜杠`() {
        // ⚠️ 少这一个斜杠，服务端就回 301，而我们不跟随重定向 ——
        // 表现是「账号密码都对，但就是连不上」
        assertEquals("https://dav.example.com/dav/", collectionUrl("https://dav.example.com/dav"))
        assertEquals("https://dav.example.com/dav/", collectionUrl("https://dav.example.com/dav/"))
        assertEquals("https://dav.example.com/", collectionUrl("https://dav.example.com"))
        // 查询串和片段不该被带进来（目录地址上没有它们）
        assertNull(collectionUrl(""))
        assertNull(collectionUrl("不是地址"))
    }

    @Test
    fun `补斜杠不会动主机和端口`() {
        assertEquals("http://192.168.1.5:5005/dav/", collectionUrl("http://192.168.1.5:5005/dav"))
    }

    // ---------------- 子目录地址 ----------------

    @Test
    fun `父目录带不带斜杠都拼得对`() {
        assertEquals("https://dav.example.com/dav/a", childUrl("https://dav.example.com/dav/", "a"))
        assertEquals("https://dav.example.com/dav/a", childUrl("https://dav.example.com/dav", "a"))
    }

    @Test
    fun `不会拼出双斜杠`() {
        // ⚠️ `addPathSegment` 是在路径段列表后面追加，而末尾斜杠**本身就是一个空段** ——
        // 不先把父地址的末尾斜杠去掉，拼出来就是 `/dav//a`。有些服务端忍，有些不忍。
        assertEquals("https://dav.example.com/dav/a", childUrl("https://dav.example.com/dav/", "a"))
        assertTrue(!childUrl("https://dav.example.com/dav/", "a")!!.contains("//a"))
    }

    @Test
    fun `父目录是根时也对`() {
        assertEquals("https://dav.example.com/a", childUrl("https://dav.example.com/", "a"))
    }

    @Test
    fun `名字交给 OkHttp 编码`() {
        // 和 `joinBase` 一条规矩：自己不编码，免得二次编码
        assertEquals(
            "https://dav.example.com/dav/%E6%88%91%E7%9A%84%E5%A4%87%E4%BB%BD",
            childUrl("https://dav.example.com/dav/", "我的备份"),
        )
        // 空格、井号这些也不能原样进 URL
        assertTrue(childUrl("https://dav.example.com/dav/", "a b")!!.contains("a%20b"))
    }

    @Test
    fun `空名字和坏父地址给 null`() {
        assertNull(childUrl("https://dav.example.com/dav/", ""))
        assertNull(childUrl("https://dav.example.com/dav/", "   "))
        assertNull(childUrl("", "a"))
    }

    // ---------------- 入口地址 + 选中的文件夹 ----------------

    @Test
    fun `文件夹为空就是直接用入口地址`() {
        // 老配置就是这个形状（那一版要求把文件夹写在地址后面）——
        // 所以加了 folder 这一项不需要任何迁移
        assertEquals("https://dav.example.com/dav", joinBase("https://dav.example.com/dav/", ""))
        assertEquals("https://dav.example.com/dav", joinBase("https://dav.example.com/dav/", "  "))
    }

    @Test
    fun `选中的文件夹拼在入口后面`() {
        assertEquals(
            "https://dav.example.com/dav/我的备份/wnacg",
            joinBase("https://dav.example.com/dav/", "我的备份/wnacg"),
        )
        // 前后多余的斜杠都吃掉，不拼出双斜杠
        assertEquals(
            "https://dav.example.com/dav/备份",
            joinBase("https://dav.example.com/dav", "/备份/"),
        )
    }

    @Test
    fun `中文文件夹名交给 OkHttp 去编码`() {
        // ⚠️ 我们自己不能先编码 —— 那会变成二次编码（`%E5%82%99` → `%25E5%2582%2599`）。
        // 这里钉住的是「原文交给 HttpUrl 之后还能解析出地址」这件事。
        val base = joinBase("https://dav.example.com/dav/", "我的备份")
        assertTrue(base!!.contains("我的备份"))
        // 而它真的能被 OkHttp 接受（发请求时会按 UTF-8 编成 percent-encoding）
        assertNotNull(base.toHttpUrlOrNull())
        assertNotNull(webdavFileUrl(base, "2026-09-20.json")?.toHttpUrlOrNull())
    }

    @Test
    fun `路径穿越被挡掉`() {
        // 浏览页里点不出 `..`，但手改 DataStore 或者以后加了「粘贴路径」都可能带进来 ——
        // 那是往用户服务器上别处写的路
        assertNull(joinBase("https://dav.example.com/dav", ".."))
        assertNull(joinBase("https://dav.example.com/dav", "a/../../b"))
        assertNull(joinBase("https://dav.example.com/dav", "a/./b"))
        assertNull(joinBase("", "备份"))
    }
}
