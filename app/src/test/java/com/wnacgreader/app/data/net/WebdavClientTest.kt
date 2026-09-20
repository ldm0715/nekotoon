package com.wnacgreader.app.data.net

import java.util.Base64
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * `WebdavClient` 对着**真的 HTTP 服务**跑。
 *
 * 为什么这一层值得起一个真服务（而不是 mock 掉 OkHttp）：要守的东西全是
 * 「HTTP 状态码 → 行为」，而那正是 mock 谎报得最厉害的地方 ——
 * 「`followRedirects(false)` 到底有没有生效」只有真发一次请求才证明得了。
 * （这条判断只对**网络层**成立；`download-location-saf.md` 里那条
 * 「mock 出来的 ContentResolver 只会给假信心」说的是另一回事。）
 */
class WebdavClientTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun client(user: String = "u", password: String = "p"): WebdavClient = WebdavClient(
        client = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build(),
        config = WebdavConfig(base = server.url("/dav").toString(), user = user, password = password),
    )

    private fun status(code: Int) = MockResponse().setResponseCode(code)

    private fun failureOf(block: suspend () -> Unit): WebdavException? =
        runCatching { runBlocking { block() } }.exceptionOrNull() as? WebdavException

    // ---------------- 状态码 ----------------

    @Test
    fun `401 说是密码不对`() {
        server.enqueue(status(401))
        val error = failureOf { client().probe() }
        assertEquals("用户名或密码不对", error?.message)
        assertEquals(401, error?.status)
    }

    @Test
    fun `403 说的是没权限 不是密码错`() {
        server.enqueue(status(403))
        val error = failureOf { client().probe() }
        assertEquals("这个账号没有写权限", error?.message)
        // 这两条不能合并：提示「密码不对」会让用户去改一个本来就对的密码
        assertTrue(error?.message != "用户名或密码不对")
    }

    @Test
    fun `404 说是文件夹不存在 并且把实际打的地址带出来`() {
        server.enqueue(status(404))
        val message = failureOf { client().probe() }?.message.orEmpty()
        assertTrue(message, message.startsWith("目标文件夹在服务器上不存在"))
        // 用户填的是一个东西、我们请求的是另一个（末尾斜杠、拼接…），
        // 不把实际地址给出来就无从查起
        assertTrue(message, message.contains("/dav/"))
    }

    @Test
    fun `列举备份时地址也带末尾斜杠`() {
        server.enqueue(status(207).setBody("""<D:multistatus xmlns:D="DAV:"/>"""))
        runBlocking { client().list() }
        assertEquals("/dav/", server.takeRequest().path)
    }

    @Test
    fun `405 说是这不是 WebDAV`() {
        server.enqueue(status(405))
        assertEquals("这个地址不是 WebDAV 服务", failureOf { client().probe() }?.message)
    }

    @Test
    fun `5xx 原样带出状态码`() {
        server.enqueue(status(502))
        assertEquals("服务器出错了（502）", failureOf { client().probe() }?.message)
    }

    @Test
    fun `3xx 不跟随 而是让用户去改地址`() {
        // ⚠️ 静默跟随的后果是把备份 PUT 到别的地方（最坏情况是登录页），
        // 而返回码看着还是成功的 —— 和 SAF 那次 renameDocument 静默改名是同一类坑。
        server.enqueue(
            MockResponse()
                .setResponseCode(302)
                .setHeader("Location", "https://dav.example.com/dav/"),
        )

        val error = failureOf { client().probe() }

        assertTrue("文案要带上目标地址：${error?.message}", error!!.message!!.contains("dav.example.com"))
        assertEquals("**一次请求都不许多发**", 1, server.requestCount)
    }

    @Test
    fun `连不上时 status 是 null 而不是某个码`() {
        // 起一个再关掉，端口就一定是「有服务在监听但马上走了」——比赌一个随机端口可靠
        val dead = MockWebServer()
        dead.start()
        val base = dead.url("/dav").toString()
        dead.shutdown()

        val error = runCatching {
            runBlocking {
                WebdavClient(
                    client = OkHttpClient(),
                    config = WebdavConfig(base = base, user = "u", password = "p"),
                ).probe()
            }
        }.exceptionOrNull() as? WebdavException

        assertTrue(error is WebdavException)
        assertNull("网络层失败必须是 null —— 调用方靠它区分「没连上」和「服务器说了不」", error!!.status)
    }

    // ---------------- 认证头 ----------------

    @Test
    fun `Basic 头是 UTF-8 的 账号密码 拼接`() {
        server.enqueue(status(207))
        runBlocking { client(user = "user@mail.com", password = "secret").probe() }
        assertEquals("user@mail.com:secret", decodedAuth(server.takeRequest().getHeader("Authorization")))
    }

    @Test
    fun `密码里有冒号也不会被截断`() {
        // ⚠️ `Credentials.basic()` 在这种密码上会直接抛异常，而各家网盘的
        // 「应用密码」里出现冒号是常事 —— 所以这里是自己拼的。
        server.enqueue(status(207))
        runBlocking { client(user = "user", password = "pa:ss:word").probe() }
        assertEquals("user:pa:ss:word", decodedAuth(server.takeRequest().getHeader("Authorization")))
    }

    @Test
    fun `中文账号密码走 UTF-8 而不是系统默认编码`() {
        server.enqueue(status(207))
        runBlocking { client(user = "用户", password = "密码").probe() }
        assertEquals("用户:密码", decodedAuth(server.takeRequest().getHeader("Authorization")))
    }

    @Test
    fun `空密码也发得出去 是 账号 加冒号`() {
        server.enqueue(status(207))
        runBlocking { client(user = "anonymous", password = "").probe() }
        assertEquals("anonymous:", decodedAuth(server.takeRequest().getHeader("Authorization")))
    }

    private fun decodedAuth(header: String?): String {
        assertTrue("没有 Authorization 头", header != null && header.startsWith("Basic "))
        return String(Base64.getDecoder().decode(header!!.removePrefix("Basic ")), Charsets.UTF_8)
    }

    // ---------------- 请求本身 ----------------

    @Test
    fun `探测走 PROPFIND Depth 0 而且目录地址带末尾斜杠`() {
        // ⚠️ 末尾那个斜杠不是格式洁癖：对 `https://host/dav`（没有斜杠）发起 PROPFIND，
        // mod_dav / SabreDAV 那类服务端一律回 301 跳到 `.../dav/`，而我们**刻意不跟随
        // 重定向**（静默跟随会把备份 PUT 到别处）—— 于是少一个斜杠就让一个字母都没错的
        // 配置整件事失败。别的 App「都没问题」，正是因为它们跟随重定向。
        server.enqueue(status(207))
        runBlocking { client().probe() }
        val request = server.takeRequest()
        assertEquals("PROPFIND", request.method)
        assertEquals("0", request.getHeader("Depth"))
        assertEquals("/dav/", request.path)
    }

    @Test
    fun `列举走 Depth 1 并且只认我们自己命名的文件`() {
        server.enqueue(
            MockResponse().setResponseCode(207).setBody(
                """
                <?xml version="1.0"?>
                <D:multistatus xmlns:D="DAV:">
                  <D:response>
                    <D:href>/dav/</D:href>
                    <D:propstat><D:prop><D:resourcetype><D:collection/></D:resourcetype></D:prop></D:propstat>
                  </D:response>
                  <D:response>
                    <D:href>/dav/2026-09-20.json</D:href>
                    <D:propstat><D:prop>
                      <D:displayname>2026-09-20.json</D:displayname>
                      <D:getcontentlength>131072</D:getcontentlength>
                      <D:resourcetype/>
                    </D:prop></D:propstat>
                  </D:response>
                  <D:response>
                    <D:href>/dav/readme.txt</D:href>
                    <D:propstat><D:prop><D:displayname>readme.txt</D:displayname></D:prop></D:propstat>
                  </D:response>
                </D:multistatus>
                """.trimIndent(),
            ),
        )

        val got = runBlocking { client().list() }

        assertEquals("1", server.takeRequest().getHeader("Depth"))
        assertEquals(listOf(RemoteBackup("2026-09-20.json", 131072L)), got)
    }

    @Test
    fun `文件地址是 目录 加 文件名`() {
        server.enqueue(status(200).setBody("x"))
        runBlocking { client().get("2026-09-20.json") }
        assertEquals("/dav/2026-09-20.json", server.takeRequest().path)
    }

    @Test
    fun `get 把响应体原样给出来`() {
        server.enqueue(status(200).setBody("""{"hello":1}"""))
        assertEquals("""{"hello":1}""", String(runBlocking { client().get("a.json") }.bytes))
    }

    @Test
    fun `put 打到临时名上`() {
        server.enqueue(status(201))
        runBlocking { client().put("2026-09-20.json.tmp", "PAYLOAD".toByteArray()) }
        val request = server.takeRequest()
        assertEquals("PUT", request.method)
        assertEquals("/dav/2026-09-20.json.tmp", request.path)
        assertEquals("PAYLOAD", request.body.readUtf8())
    }

    @Test
    fun `move 带绝对的 Destination 和 Overwrite T`() {
        server.enqueue(status(201))
        runBlocking { client().move("2026-09-20.json.tmp", "2026-09-20.json") }
        val request = server.takeRequest()
        assertEquals("MOVE", request.method)
        assertEquals("/dav/2026-09-20.json.tmp", request.path)
        assertEquals("T", request.getHeader("Overwrite"))
        // Destination 必须是**绝对** URI，相对路径多数服务器不认
        assertEquals(server.url("/dav/2026-09-20.json").toString(), request.getHeader("Destination"))
    }

    @Test
    fun `move 被拒时状态码要能传出来`() {
        // `BackupRepo` 靠这个状态码决定换不换一条路走，丢了它就退化成「备份失败」
        server.enqueue(status(405))
        val error = failureOf { client().move("a.tmp", "a.json") }
        assertEquals(405, error?.status)
        assertTrue(isMoveUnsupported(error?.status))
    }

    // ---------------- 新建文件夹 ----------------

    @Test
    fun `mkcol 打的是子目录地址`() {
        server.enqueue(status(201))
        assertEquals(
            "http://localhost:${server.port}/dav/wnacg",
            runBlocking { client().mkcol("http://localhost:${server.port}/dav/", "wnacg") },
        )
        val request = server.takeRequest()
        assertEquals("MKCOL", request.method)
        // ⚠️ 不能是 `/dav//wnacg` —— 父地址的末尾斜杠先去掉再 addPathSegment
        assertEquals("/dav/wnacg", request.path)
    }

    @Test
    fun `mkcol 405 说的是重名 不是「这不是 WebDAV」`() {
        // ⚠️ RFC 4918 §9.3.1：MKCOL 的目标已经存在时回 **405**。而 405 在别处是
        // 「这个地址不是 WebDAV 服务」—— 用那句话回答「我已经有这个文件夹了」是最糟的。
        server.enqueue(status(405))
        val message = failureOf { client().mkcol(server.url("/dav/").toString(), "wnacg") }?.message
        assertTrue(message.orEmpty(), message!!.contains("wnacg"))
        assertTrue(message, message.contains("已经有一个"))
    }

    @Test
    fun `mkcol 别的错还是走通用映射`() {
        server.enqueue(status(403))
        assertEquals(
            "这个账号没有写权限",
            failureOf { client().mkcol(server.url("/dav/").toString(), "wnacg") }?.message,
        )
    }

    // ---------------- 404 的语义 ----------------

    @Test
    fun `get 到不存在的文件时状态码要能传出来`() {
        // ⚠️ `BackupRepo` 靠这个 404 判断「今天还没有旧的那份」。
        // 状态码丢了的话，第一次备份（最常见的情况）会直接失败。
        server.enqueue(status(404))
        val error = failureOf { client().get("2026-09-20.json") }
        assertEquals(404, error?.status)
    }

    @Test
    fun `get 遇到 401 不能被当成不存在`() {
        // 把 401 当成「不存在」，用户会在密码错的情况下照常往下走，
        // 最后得到一句和真正原因无关的失败
        server.enqueue(status(401))
        val error = failureOf { client().get("2026-09-20.json") }
        assertEquals(401, error?.status)
        assertEquals("用户名或密码不对", error?.message)
    }
}
