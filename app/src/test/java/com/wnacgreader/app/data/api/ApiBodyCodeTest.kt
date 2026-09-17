package com.wnacgreader.app.data.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 钉住**「成败看 body 的 code，不看 HTTP 状态码」**这个接口契约。
 *
 * 这条被踩过一次：线路探测原先只看 `response.isSuccessful`，于是被限速的响应
 * （HTTP 200 + body `code=429`）被当成探测成功。更糟的是限速回复**比正常响应还快**
 * （服务端直接拒掉，没走后面的逻辑），所以它会排到最前面被选成「最快线路」——
 * 表现是所有线路都显示很快、却什么都拉不到。
 *
 * 样本取自 `docs/api.md` 的实测记录。
 */
class ApiBodyCodeTest {

    @Test
    fun `正常响应取到 code 0`() {
        assertEquals(0, apiBodyCode("""{"code":0,"data":{"x":1}}"""))
    }

    @Test
    fun `限速响应虽然 HTTP 200 但 code 是 429`() {
        // 关键：这个 body 配的是 HTTP 200，正是它能骗过 isSuccessful 的原因
        assertEquals(429, apiBodyCode("""{"code":429,"msg":"请求过于频繁，请稍候重试"}"""))
    }

    @Test
    fun `未知 action 返回 openresty 的 HTML 时拿不到 code`() {
        // 这种情况 Retrofit 会抛 HttpException（HTTP 404），走不到这里；
        // 但真喂进来也不能崩，返回 null 由调用方按非限速降级
        assertNull(apiBodyCode("<html><head><title>404 Not Found</title></head></html>"))
    }

    @Test
    fun `坏 JSON 与空串都返回 null 而不是抛异常`() {
        assertNull(apiBodyCode(""))
        assertNull(apiBodyCode("{"))
        assertNull(apiBodyCode("null"))
    }

    @Test
    fun `多余字段不影响解析`() {
        assertEquals(
            0,
            apiBodyCode("""{"code":0,"msg":"","data":{"payload":"{\"a\":1}"},"extra":[1,2]}"""),
        )
    }

    @Test
    fun `code 是数字字符串时也能取到`() {
        // kotlinx.serialization 的 jsonPrimitive.int 对 "429" 这种数字字符串会成功解析。
        // 这个宽松行为是想要的：服务端真把 code 写成字符串，限速照样能被识别出来。
        assertEquals(429, apiBodyCode("""{"code":"429"}"""))
    }

    @Test
    fun `code 不是数字时返回 null 由调用方降级`() {
        assertNull(apiBodyCode("""{"code":"abc"}"""))
        assertNull(apiBodyCode("""{"code":null}"""))
        assertNull(apiBodyCode("""{"msg":"没有 code 字段"}"""))
    }
}
