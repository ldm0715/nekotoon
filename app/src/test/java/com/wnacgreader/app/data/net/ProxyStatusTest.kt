package com.wnacgreader.app.data.net

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 门禁的安全语义。
 *
 * 这一组断言看着琐碎，但 [shouldWarn] 那一个表达式就是整个「代理检测」功能
 * 全部的行为 —— `ProxyDetector` 只负责把系统状态读成 [ProxyStatus]，
 * 读完之后拦不拦全在这里。所以「读不到系统状态时怎么办」这种方向性的选择
 * 必须钉死，不然一次"顺手"的改动就会让安全层被静默绕过。
 */
class ProxyStatusTest {

    private fun status(checked: Boolean = true, vpn: Boolean = false, httpProxy: Boolean = false) =
        ProxyStatus(checked = checked, vpn = vpn, httpProxy = httpProxy)

    @Test
    fun `两个信号都没有时要拦`() {
        assertTrue(shouldWarn(enabled = true, status = status()))
    }

    @Test
    fun `有 VPN 时要放行`() {
        assertFalse(shouldWarn(enabled = true, status = status(vpn = true)))
    }

    @Test
    fun `有 HTTP 代理时要放行`() {
        assertFalse(shouldWarn(enabled = true, status = status(httpProxy = true)))
    }

    @Test
    fun `读不到系统状态时当作未开启，照常拦`() {
        // ★ 这是本文件最重要的一条。fail-safe 的方向是「宁可多弹一次」：
        // checked = false 意味着我们**不知道**用户有没有代理，
        // 当成「已开启」放行的话，安全层会被静默绕过 —— 那是这个功能唯一
        // 不能接受的失败方式。
        assertFalse("checked=false 本身不该算命中", status(checked = false).detected)
        assertTrue(shouldWarn(enabled = true, status = status(checked = false)))
    }

    @Test
    fun `功能没开时不管检测结果都放行`() {
        // 默认关闭是用户显式选的 opt-in，不是「还没配好」——
        // 这一条保证绝大多数没打开这个功能的用户不会看到任何提醒。
        assertFalse(shouldWarn(enabled = false, status = status()))
        assertFalse(shouldWarn(enabled = false, status = status(checked = false)))
        assertFalse(shouldWarn(enabled = false, status = status(vpn = true)))
    }

    @Test
    fun `两个信号同时命中也是放行`() {
        assertFalse(shouldWarn(enabled = true, status = status(vpn = true, httpProxy = true)))
    }
}
