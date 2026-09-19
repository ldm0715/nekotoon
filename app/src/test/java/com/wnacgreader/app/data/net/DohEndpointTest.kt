package com.wnacgreader.app.data.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 用户手敲的端点行 → 真实请求的 URL。
 *
 * 这一步是 DoH 设置页**唯一会产生畸形数据的地方**：敲错了不会当场报错，
 * 症状是「这个端点从此永远解析失败，后面的接着用」，非常难查。
 */
class DohEndpointTest {

    @Test
    fun `空输入返回 null`() {
        assertNull(normalizeDohEndpoint(""))
        assertNull(normalizeDohEndpoint("   "))
        assertNull(normalizeDohEndpoint("\n\t "))
    }

    @Test
    fun `没写协议自动补 https`() {
        // 输入法默认是英文，没人会自觉敲那八个字符；
        // 而缺了协议的地址在 OkHttp 里会直接抛 IllegalArgumentException
        assertEquals("https://doh.pub/dns-query", normalizeDohEndpoint("doh.pub/dns-query"))
        assertEquals("https://1.1.1.1/dns-query", normalizeDohEndpoint("  1.1.1.1/dns-query  "))
    }

    @Test
    fun `已经有协议的不要重复补`() {
        assertEquals("https://dns.alidns.com/dns-query", normalizeDohEndpoint("https://dns.alidns.com/dns-query"))
        // http 是合法输入，不要"顺手升级"成 https —— 那是替用户改他写的东西
        assertEquals("http://127.0.0.1:8053/dns-query", normalizeDohEndpoint("http://127.0.0.1:8053/dns-query"))
    }

    @Test
    fun `首尾空白被去掉`() {
        assertEquals("https://doh.pub/dns-query", normalizeDohEndpoint("  https://doh.pub/dns-query\t"))
    }

    @Test
    fun `不校验主机名和路径`() {
        // 端点长什么样由服务端说了算；这里拦一道只会挡住将来可能合法的写法
        // （带端口的、带很长路径的）。敲错的代价是"这条一直失败，后面的接着用"。
        assertEquals("https://host:8443/dns-query", normalizeDohEndpoint("host:8443/dns-query"))
        assertEquals("https://a.b.c.d/e/f/g?x=1", normalizeDohEndpoint("a.b.c.d/e/f/g?x=1"))
    }
}
