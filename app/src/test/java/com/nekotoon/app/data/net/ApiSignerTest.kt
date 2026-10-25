package com.nekotoon.app.data.net

import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 签名协议对着真的 HTTP 服务跑：握手是一次真实 POST，之后每个请求的头都要能对上。
 *
 * 协议来源是官方 App 1.2.4 的反编译（`handshake` / `signHeaders`）：
 * - 握手 body：`device=&ts=&nonce=&sign=`，`sign = HMAC(key, device|ts|nonce)`
 * - 请求头：`X-Sign = HMAC(session_key, act|ts|token)`
 */
class ApiSignerTest {

    private lateinit var server: MockWebServer
    private lateinit var signer: ApiSigner

    private val key = "wnacg_b7e2f9a1c83d6045e9f2a7c4b8d13e60"

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        signer = ApiSigner(
            client = OkHttpClient(),
            deviceId = { "dtest" },
            json = Json { ignoreUnknownKeys = true },
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `hmacSha256 输出小写十六进制`() {
        assertEquals(
            "f7bc83f430538424b13298e6aa6fb143ef4d59a14946175997479dbc2d1a3cd8",
            ApiSigner.hmacSha256("key", "The quick brown fox jumps over the lazy dog"),
        )
    }

    @Test
    fun `先握手再按 act 签名`() {
        server.enqueue(
            MockResponse().setBody(
                """{"code":0,"data":{"token":"tok","session_key":"sk","expires":7200}}"""
            )
        )
        val headers = signer.headersFor(server.url("/?ctl=api&act=home"), "home")

        val handshake = server.takeRequest()
        assertEquals("POST", handshake.method)
        assertEquals("/?ctl=api&act=handshake", handshake.path)
        val form = handshake.body.readUtf8().split("&").associate {
            val (k, v) = it.split("=", limit = 2)
            k to java.net.URLDecoder.decode(v, "UTF-8")
        }
        assertEquals("dtest", form["device"])
        assertEquals(
            ApiSigner.hmacSha256(key, "dtest|${form["ts"]}|${form["nonce"]}"),
            form["sign"],
        )

        assertEquals("tok", headers["X-Token"])
        assertNotNull(headers["X-Ts"])
        assertEquals(
            ApiSigner.hmacSha256("sk", "home|${headers["X-Ts"]}|tok"),
            headers["X-Sign"],
        )
    }

    @Test
    fun `token 在有效期内复用`() {
        server.enqueue(
            MockResponse().setBody("""{"code":0,"data":{"token":"tok","session_key":"sk"}}""")
        )
        signer.headersFor(server.url("/?ctl=api&act=home"), "home")
        signer.headersFor(server.url("/?ctl=api&act=detail"), "detail")
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `作废后重新握手`() {
        repeat(2) {
            server.enqueue(
                MockResponse().setBody("""{"code":0,"data":{"token":"tok$it","session_key":"sk"}}""")
            )
        }
        val first = signer.headersFor(server.url("/?ctl=api&act=home"), "home")
        signer.invalidate(server.url("/?ctl=api&act=home").toString())
        val second = signer.headersFor(server.url("/?ctl=api&act=home"), "home")

        assertEquals("tok0", first["X-Token"])
        assertEquals("tok1", second["X-Token"])
        assertNotEquals(first["X-Sign"], second["X-Sign"])
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `握手被拒时返回空头`() {
        server.enqueue(MockResponse().setBody("""{"code":403,"msg":"簽名校驗失敗"}"""))
        assertTrue(signer.headersFor(server.url("/?ctl=api&act=home"), "home").isEmpty())
    }
}
