package com.wnacgreader.app.ui.common

import com.wnacgreader.app.data.api.ApiException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `friendlyMessage()` 的回归网。
 *
 * 重点是 [ApiException] 那条：服务端自己给的 `msg` **必须**透出来 ——
 * 「为什么失败」往往就写在那句话里，只显示 code 等于让用户去猜。
 */
class ErrorsTest {

    @Test
    fun `服务端的 msg 要拼进文案`() {
        val message = ApiException(429, "请求过于频繁，请稍后再试").friendlyMessage()

        assertTrue("应带上 code", message.contains("429"))
        assertTrue("应带上服务端原话", message.contains("请求过于频繁，请稍后再试"))
    }

    @Test
    fun `msg 为空时退回只显示 code 的老文案`() {
        assertEquals("接口返回错误（code=429）", ApiException(429, null).friendlyMessage())
        assertEquals("接口返回错误（code=429）", ApiException(429, "").friendlyMessage())
        assertEquals("接口返回错误（code=429）", ApiException(429, "   ").friendlyMessage())
    }

    @Test
    fun `404 与参数错误走各自的专用文案 不受 msg 影响`() {
        // 这两种有更准确的说法，服务端的 msg 反而更含糊，所以优先用本地文案
        assertEquals("作品不存在", ApiException(404, "not found").friendlyMessage())
        assertEquals("参数错误", ApiException(1, "bad param").friendlyMessage())
    }

    @Test
    fun `未知 code 也带上 msg`() {
        val message = ApiException(5001, "服务端开小差").friendlyMessage()

        assertTrue(message.contains("5001"))
        assertTrue(message.contains("服务端开小差"))
    }
}
