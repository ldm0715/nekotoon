package com.nekotoon.app.data.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CredentialRedactTest {

    @Test
    fun `登录 URL 里的账号与密码被抹掉`() {
        val line = "--> GET https://api.wnacgapp1.date/?ctl=api&act=login" +
            "&account=someone&password=hunter2&slider_pass=tok123"

        val out = redactCredentials(line)

        assertFalse(out.contains("someone"))
        assertFalse(out.contains("hunter2"))
        assertFalse(out.contains("tok123"))
        assertEquals(
            "--> GET https://api.wnacgapp1.date/?ctl=api&act=login" +
                "&account=***&password=***&slider_pass=***",
            out,
        )
    }

    @Test
    fun `非凭据参数不受影响`() {
        val line = "--> GET https://api.wnacgapp1.date/?ctl=api&act=search&kw=nurse&page=2"

        assertEquals(line, redactCredentials(line))
    }

    @Test
    fun `直连令牌 vt 被抹掉`() {
        val line = "--> GET https://cn.example.net/img5/data/3849/90/001.webp?verify=123&vt=v1.1700.99.abcdef"

        assertEquals(
            "--> GET https://cn.example.net/img5/data/3849/90/001.webp?verify=123&vt=***",
            redactCredentials(line),
        )
    }
}
