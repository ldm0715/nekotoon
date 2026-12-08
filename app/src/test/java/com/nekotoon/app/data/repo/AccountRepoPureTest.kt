package com.nekotoon.app.data.repo

import com.nekotoon.app.data.api.dto.UserSex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    @Test
    fun profileEndpointsUsePostActionsWithoutQueryParams() {
        assertEquals("https://api.wnacgapp1.date/?ctl=api&act=update_profile", updateProfileUrl(base))
        assertEquals("https://api.wnacgapp1.date/?ctl=api&act=upload_avatar", uploadAvatarUrl(base))
    }

    @Test
    fun appendAvatarCacheBusterHandlesPlainAndParameterizedUrls() {
        assertEquals("", appendAvatarCacheBuster("", 123L))
        assertEquals(
            "https://api.wnacgapp1.date/userpic/a.jpg?t=123",
            appendAvatarCacheBuster("https://api.wnacgapp1.date/userpic/a.jpg", 123L),
        )
        assertEquals(
            "https://api.wnacgapp1.date/userpic/a.jpg?v=1&t=456",
            appendAvatarCacheBuster("https://api.wnacgapp1.date/userpic/a.jpg?v=1", 456L),
        )
    }

    @Test
    fun validateProfileInputChecksEmptyAndLengthLimits() {
        val ok = validateProfileInput("  宮城楠木  ", "  hello  ")
        assertEquals(ProfileValidation.Valid("宮城楠木", "hello"), ok)

        val emptySign = validateProfileInput("测试", "   ")
        assertEquals(ProfileValidation.Valid("测试", ""), emptySign)

        assertTrue(validateProfileInput("   ", "签名") is ProfileValidation.Invalid)

        val maxName = "a".repeat(PROFILE_NICKNAME_MAX_LENGTH)
        val maxSign = "b".repeat(PROFILE_SIGNATURE_MAX_LENGTH)
        assertEquals(ProfileValidation.Valid(maxName, maxSign), validateProfileInput(maxName, maxSign))

        assertTrue(validateProfileInput("a".repeat(PROFILE_NICKNAME_MAX_LENGTH + 1), "") is ProfileValidation.Invalid)
        assertTrue(validateProfileInput("ok", "b".repeat(PROFILE_SIGNATURE_MAX_LENGTH + 1)) is ProfileValidation.Invalid)
    }

    @Test
    fun userSexMapsOfficialCodesWithSecretFallback() {
        assertEquals(UserSex.MALE, UserSex.fromCode(1))
        assertEquals(UserSex.FEMALE, UserSex.fromCode(2))
        assertEquals(UserSex.SECRET, UserSex.fromCode(3))
        assertEquals(UserSex.SECRET, UserSex.fromCode(0))
        assertEquals(UserSex.SECRET, UserSex.fromCode(99))
    }
}
