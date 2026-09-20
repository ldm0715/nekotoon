package com.wnacgreader.app.data.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `207 Multi-Status` 的解析与错误文案。
 *
 * 这两块都是**纯函数**，抽出来的理由就是能这样测 —— MockWebServer 管得到「码」，
 * 管不到「文案」；而 PROPFIND 的响应形状各种服务器差得很远，靠真机试是试不全的。
 */
class WebdavPropfindTest {

    private fun document(vararg responses: String) = buildString {
        // ⚠️ 不要用 `trimIndent()` 拼这个 —— XML 声明必须在**第一个字节**上，
        // 缩进留一个空格就会解析失败。用 buildString 从根上避开这件事。
        appendLine("""<?xml version="1.0" encoding="utf-8"?>""")
        appendLine("""<D:multistatus xmlns:D="DAV:">""")
        responses.forEach { appendLine(it) }
        append("</D:multistatus>")
    }

    private fun response(
        href: String,
        displayname: String? = null,
        size: String? = null,
        collection: Boolean = false,
    ) = """
        <D:response>
          <D:href>$href</D:href>
          <D:propstat>
            <D:prop>
              ${displayname?.let { "<D:displayname>$it</D:displayname>" }.orEmpty()}
              ${size?.let { "<D:getcontentlength>$it</D:getcontentlength>" }.orEmpty()}
              <D:resourcetype>${if (collection) "<D:collection/>" else ""}</D:resourcetype>
            </D:prop>
            <D:status>HTTP/1.1 200 OK</D:status>
          </D:propstat>
        </D:response>
    """.trimIndent()

    @Test
    fun `只收我们自己命名的文件`() {
        val xml = document(
            response("/dav/wnacg/", collection = true),
            response("/dav/wnacg/2026-09-20.json", "2026-09-20.json", "131072"),
            response("/dav/wnacg/2026-09-19.json", "2026-09-19.json", "129024"),
            response("/dav/wnacg/notes.txt", "notes.txt", "10"),
            response("/dav/wnacg/2026-09-20.json.tmp", "2026-09-20.json.tmp", "131072"),
        )
        val got = parsePropfind(xml)
        assertEquals(listOf("2026-09-20.json", "2026-09-19.json"), got.map { it.name })
        assertEquals(131072L, got.first().sizeBytes)
    }

    @Test
    fun `目录本身被 resourcetype 挡掉`() {
        val xml = document(response("/dav/wnacg/", "wnacg", collection = true))
        assertTrue(parsePropfind(xml).isEmpty())
    }

    @Test
    fun `目录名碰巧长得像日期也挡得住`() {
        // 目录名匹配不上 `yyyy-MM-dd.json` 这条正则，双保险
        val xml = document(response("/dav/2026-09-20.json/", "2026-09-20.json", collection = true))
        assertTrue(parsePropfind(xml).isEmpty())
    }

    @Test
    fun `没有 displayname 时退回到 href 最后一段`() {
        val xml = document(response("/dav/wnacg/2026-09-20.json", size = "100"))
        assertEquals(listOf("2026-09-20.json"), parsePropfind(xml).map { it.name })
    }

    @Test
    fun `displayname 是空的也要退回 href`() {
        // Apache 在某些配置下会给每个条目回一个空的 displayname
        val xml = document(response("/dav/wnacg/2026-09-20.json", "", "100"))
        assertEquals(listOf("2026-09-20.json"), parsePropfind(xml).map { it.name })
    }

    @Test
    fun `开头的 BOM 和前导空白不影响解析`() {
        // XML 声明必须在第一个字节上，但真实服务器（PHP 写的那些）会带 BOM。
        // 不剥这一层的话，症状是「这家服务商的地址永远读不出来」。
        val body = document(response("/dav/2026-09-20.json", size = "1"))
        assertEquals(1, parsePropfind("\uFEFF" + body).size)
        assertEquals(1, parsePropfind("\n\n  $body").size)
    }

    @Test
    fun `href 是 percent-encoded 的`() {
        val xml = document(response("/dav/wnacg/2026-09-20.json", "%32%30%32%36-09-20.json", "1"))
        assertEquals(listOf("2026-09-20.json"), parsePropfind(xml).map { it.name })
    }

    @Test
    fun `不带命名空间前缀也认`() {
        val xml = """
            <?xml version="1.0"?>
            <multistatus xmlns="DAV:">
              <response>
                <href>/dav/2026-09-20.json</href>
                <propstat><prop><getcontentlength>7</getcontentlength></prop></propstat>
              </response>
            </multistatus>
        """.trimIndent()
        assertEquals(listOf("2026-09-20.json"), parsePropfind(xml).map { it.name })
    }

    @Test
    fun `小写前缀也认`() {
        val xml = document(response("/dav/2026-09-20.json", size = "7")).replace("D:", "d:")
        assertEquals(listOf("2026-09-20.json"), parsePropfind(xml).map { it.name })
    }

    @Test
    fun `属性在一个 404 的 propstat 里就不算数`() {
        // 服务器会说「这个属性不存在」，回一个空的 getcontentlength + 404 状态，
        // 真正的值在另一个 200 的 propstat 里。取第一个空的就会拿到 null。
        val xml = """
            <?xml version="1.0"?>
            <D:multistatus xmlns:D="DAV:">
              <D:response>
                <D:href>/dav/2026-09-20.json</D:href>
                <D:propstat>
                  <D:prop><D:getcontentlength/></D:prop>
                  <D:status>HTTP/1.1 404 Not Found</D:status>
                </D:propstat>
                <D:propstat>
                  <D:prop><D:getcontentlength>4096</D:getcontentlength></D:prop>
                  <D:status>HTTP/1.1 200 OK</D:status>
                </D:propstat>
              </D:response>
            </D:multistatus>
        """.trimIndent()
        assertEquals(4096L, parsePropfind(xml).single().sizeBytes)
    }

    @Test
    fun `没有 getcontentlength 时大小是 null 而不是零`() {
        // 「不知道多大」和「0 字节」是两回事，界面上一句「0 B」会让人以为备份是空的
        val xml = document(response("/dav/2026-09-20.json"))
        assertEquals(null, parsePropfind(xml).single().sizeBytes)
    }

    @Test
    fun `同名条目去重`() {
        val xml = document(
            response("/dav/2026-09-20.json", size = "1"),
            response("/dav/2026-09-20.json", size = "2"),
        )
        assertEquals(1, parsePropfind(xml).size)
    }

    @Test
    fun `空列表和坏 XML`() {
        assertTrue(parsePropfind(document()).isEmpty())
        // 坏 XML 要抛，不能静默当成「服务器上没有备份」—— 那会让用户以为备份丢了
        val thrown = runCatching { parsePropfind("<not xml") }.exceptionOrNull()
        assertTrue(thrown is WebdavException)
    }

    @Test
    fun `带 DOCTYPE 的输入被拒绝`() {
        // 解析器加固（禁 DOCTYPE / 外部实体）生效的证明
        val xml = """
            <?xml version="1.0"?>
            <!DOCTYPE multistatus [ <!ENTITY xxe SYSTEM "file:///etc/passwd"> ]>
            <D:multistatus xmlns:D="DAV:">
              <D:response><D:href>/dav/&xxe;</D:href></D:response>
            </D:multistatus>
        """.trimIndent()
        val thrown = runCatching { parsePropfind(xml) }.exceptionOrNull()
        assertTrue("DOCTYPE 不该被接受，拿到的是 ${parsePropfindOrNull(xml)}", thrown is WebdavException)
    }

    private fun parsePropfindOrNull(xml: String) = runCatching { parsePropfind(xml) }.getOrNull()

    @Test
    fun `解析失败时要把解析器的话和原文开头带出来`() {
        // ⚠️ 这一条守的是「错误信息必须能自证」。第一版这里只写了一句
        // 「服务器返回的多状态响应读不出来」，把异常、长度、开头长什么样全丢了 ——
        // 结果用户报上来只能猜（空 body？HTML？编码不对？加固把解析打死了？）。
        val thrown = runCatching { parsePropfind("<not xml") }.exceptionOrNull()

        assertTrue(thrown is WebdavException)
        val message = thrown!!.message.orEmpty()
        assertTrue("没带长度：$message", message.contains("长度"))
        assertTrue("没带原文：$message", message.contains("<not xml"))
        // 解析器自己那句话也要在（XML 到底哪一行坏了就靠它）
        assertTrue("没带解析器的诊断：$message", thrown.cause != null)
    }

    // ---------------- 错误文案 ----------------

    @Test
    fun `认证和权限分开说`() {
        // 401 是凭据不对，403 是凭据对但没权限 —— 用户该做的事完全不同
        assertEquals("用户名或密码不对", httpErrorMessage(401, null))
        assertEquals("这个账号没有写权限", httpErrorMessage(403, null))
        assertTrue(httpErrorMessage(401, null) != httpErrorMessage(403, null))
    }

    @Test
    fun `404 和 405 说清楚是路径还是服务的问题`() {
        assertEquals("目标文件夹在服务器上不存在", httpErrorMessage(404, null))
        assertEquals("这个地址不是 WebDAV 服务", httpErrorMessage(405, null))
        assertEquals("这个地址不是 WebDAV 服务", httpErrorMessage(501, null))
    }

    @Test
    fun `3xx 一律当失败 并把目标地址给出来`() {
        val withLocation = httpErrorMessage(302, "https://dav.example.com/dav/")
        assertTrue(withLocation.contains("https://dav.example.com/dav/"))
        assertTrue(withLocation.contains("跳转"))

        // 没有 Location 的 3xx 也要有话说，不能给一句空话
        val bare = httpErrorMessage(301, null)
        assertTrue(bare.contains("301"))
    }

    @Test
    fun `5xx 原样带出状态码`() {
        assertEquals("服务器出错了（502）", httpErrorMessage(502, null))
    }

    @Test
    fun `回读失败的文案会带上 Content-Encoding`() {
        // OkHttp 只对 gzip / deflate 透明解压；服务器用了别的编码时，
        // 校验会不过而状态码上什么也看不出来 —— 把这个头带出来才定位得了
        assertEquals("写入没有被服务器保存", writeNotVerifiedMessage(null))
        assertEquals("写入没有被服务器保存", writeNotVerifiedMessage(""))
        assertTrue(writeNotVerifiedMessage("br").contains("br"))
    }

    @Test
    fun `MOVE 不支持只认这两个码`() {
        assertTrue(isMoveUnsupported(405))
        assertTrue(isMoveUnsupported(501))
        // 别的失败都是真失败，不能悄悄换一条路走
        assertTrue(!isMoveUnsupported(403))
        assertTrue(!isMoveUnsupported(500))
        assertTrue(!isMoveUnsupported(null))
    }
}
