package com.nekotoon.app.data.repo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class AccountRepoPureTest {

    private val base = "https://api.wnacgapp1.date"

    @Test
    fun `登录 URL 里不能带账号密码`() {
        val url = loginUrl(base)

        // 官方这个 action 是 POST + form body；拼进 query 会得到「未输入账号密码」
        assertEquals("https://api.wnacgapp1.date/?ctl=api&act=login", url)
        assertFalse(url.contains("account="))
        assertFalse(url.contains("password="))
    }

    @Test
    fun `头像相对路径补成 API 域名下的绝对地址`() {
        assertEquals(
            "https://api.wnacgapp1.date/userpic/a.jpg",
            normalizeAvatar(base, "userpic/a.jpg"),
        )
        assertEquals(
            "https://api.wnacgapp1.date/userpic/a.jpg",
            normalizeAvatar(base, " /userpic/a.jpg "),
        )
    }

    @Test
    fun `绝对头像原样保留`() {
        assertEquals(
            "https://cdn.example.com/u.png",
            normalizeAvatar(base, "https://cdn.example.com/u.png"),
        )
        assertEquals(
            "https://cdn.example.com/u.png",
            normalizeAvatar(base, "//cdn.example.com/u.png"),
        )
    }

    @Test
    fun `占位图与空串都当没有头像`() {
        assertEquals("", normalizeAvatar(base, ""))
        assertEquals("", normalizeAvatar(base, "no_avatar.gif"))
        assertEquals("", normalizeAvatar(base, "userpic/nopic.png"))
    }
}
