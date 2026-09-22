package com.nekotoon.app.ui.common

import com.nekotoon.app.data.api.ApiException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

/**
 * `toUiError()` 的回归网。**两层都要管**：
 *
 * - `message` 是给用户看的那句人话，**不得漏出 `code=` / HTTP 状态码 / 异常类名**；
 * - `detail` 是排障用的原始判据，服务端自己给的 `msg` **必须**留在里面 ——
 *   「为什么失败」往往就写在那句话里，丢了它只能靠猜。
 */
class ErrorsTest {

    @Test
    fun `主句不出现判据 判据留在详情里`() {
        val error = ApiException(429, "请求过于频繁，请稍后再试").toUiError()
        val detail = error.detail

        assertTrue("主句不该带 code", !error.message.contains("429"))
        assertTrue("详情应带上 code", detail != null && detail.contains("429"))
        assertTrue("详情应带上服务端原话", detail != null && detail.contains("请求过于频繁，请稍后再试"))
    }

    @Test
    fun `msg 为空时只剩 code`() {
        assertEquals("code=429", ApiException(429, null).toUiError().detail)
        assertEquals("code=429", ApiException(429, "").toUiError().detail)
        assertEquals("code=429", ApiException(429, "   ").toUiError().detail)
    }

    @Test
    fun `404 与参数错误走各自的专用文案 不受 msg 影响`() {
        // 这两种有更准确的说法，服务端的 msg 反而更含糊，所以优先用本地文案
        assertEquals("作品不存在", ApiException(404, "not found").toUiError().message)
        assertEquals("请求参数不对", ApiException(1, "bad param").toUiError().message)
    }

    @Test
    fun `未知 code 也带上 msg`() {
        val detail = ApiException(5001, "服务端开小差").toUiError().detail

        assertTrue(detail!!.contains("5001"))
        assertTrue(detail.contains("服务端开小差"))
    }

    /**
     * ⚠️ 限速单列一条。它是这个项目最常见的失败，而用户看到「429」只会以为坏了 ——
     * 主句必须说人话，且要说明**不是线路问题**（否则用户会去反复测速）。
     */
    @Test
    fun `429 有专门的主句`() {
        val error = HttpException(
            Response.error<Any>(429, "".toResponseBody()),
        ).toUiError()
        val detail = error.detail

        assertEquals("请求太频繁了", error.message)
        assertTrue(detail != null && detail.contains("429"))
        assertTrue("要说明不是线路问题", detail != null && detail.contains("不是线路问题"))
    }

    @Test
    fun `网络类异常的主句是纯人话 不带类名`() {
        val dns = UnknownHostException("api.example.com").toUiError()
        assertEquals("连不上线路", dns.message)
        assertTrue(dns.detail!!.contains("解析失败"))
    }

    /**
     * 详情允许为空 —— 那一档界面上不出现「详情」按钮。
     * 没有判据可展开时别硬编一句废话充数。
     */
    @Test
    fun `超时没有可展开的判据`() {
        val error = SocketTimeoutException("timeout").toUiError()

        assertEquals("网络超时", error.message)
        assertNull(error.detail)
    }
}
