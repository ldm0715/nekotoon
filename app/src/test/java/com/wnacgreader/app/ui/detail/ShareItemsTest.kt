package com.wnacgreader.app.ui.detail

import com.wnacgreader.app.data.prefs.WorkMode
import org.junit.Assert.assertEquals
import org.junit.Test

class ShareItemsTest {

    private val url = "https://www.wnacg.com/photos-index-aid-385414.html"

    @Test
    fun `四项的标签与内容`() {
        val items = shareItems("[みかか] 囲みぶっかけ", 385414L, WorkMode.OFF)

        assertEquals(listOf("标题", "编号", "官网链接", "标题 + 链接"), items.map { it.label })
        assertEquals("[みかか] 囲みぶっかけ", items[0].text)
        assertEquals("385414", items[1].text)
        assertEquals(url, items[2].text)
        assertEquals("[みかか] 囲みぶっかけ - $url", items[3].text)
    }

    @Test
    fun `官网链接的形状`() {
        assertEquals("https://www.wnacg.com/photos-index-aid-7.html", albumPageUrl(7L))
    }

    @Test
    fun `隐蔽模式下标题与组合项都已被遮`() {
        val items = shareItems("[みかか] 囲みぶっかけ", 385414L, WorkMode.NO_IMAGES)

        assertEquals("作品 #385414", items[0].text)
        assertEquals("作品 #385414 - $url", items[3].text)
        // 编号与链接本身不含敏感信息，两个模式下完全一致
        assertEquals("385414", items[1].text)
        assertEquals(url, items[2].text)
    }
}
