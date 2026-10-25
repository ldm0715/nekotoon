package com.nekotoon.app.data.repo

import org.junit.Assert.assertEquals
import org.junit.Test

class ApiAssetTest {

    private val base = "https://api.wnacgapp1.date"

    @Test
    fun `相对路径拼在 API base 后面`() {
        assertEquals(
            "$base/userpic/b0794f25422e2034d981c0b05f6956a1.jpg",
            resolveApiAsset(base, "userpic/b0794f25422e2034d981c0b05f6956a1.jpg"),
        )
    }

    @Test
    fun `base 结尾带斜杠也不会拼出双斜杠`() {
        assertEquals(
            "$base/userpic/a.jpg",
            resolveApiAsset("$base/", "userpic/a.jpg"),
        )
    }

    @Test
    fun `以斜杠开头的路径直接拼 base`() {
        assertEquals("$base/userpic/a.jpg", resolveApiAsset(base, "/userpic/a.jpg"))
    }

    @Test
    fun `协议相对路径补 https`() {
        assertEquals("https://cdn.example/a.jpg", resolveApiAsset(base, "//cdn.example/a.jpg"))
    }

    @Test
    fun `绝对 URL 原样返回`() {
        assertEquals("http://cdn.example/a.jpg", resolveApiAsset(base, "http://cdn.example/a.jpg"))
        assertEquals("https://cdn.example/a.jpg", resolveApiAsset(base, "https://cdn.example/a.jpg"))
    }

    @Test
    fun `空串返回空串`() {
        assertEquals("", resolveApiAsset(base, ""))
    }
}
