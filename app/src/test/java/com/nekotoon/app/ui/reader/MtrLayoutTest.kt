package com.nekotoon.app.ui.reader

import com.nekotoon.app.data.api.dto.MtrBox
import com.nekotoon.app.data.api.dto.MtrPageData
import com.nekotoon.app.data.api.dto.MtrResultData
import com.nekotoon.app.data.prefs.McolorConfig
import com.nekotoon.app.data.prefs.MtrConfig
import com.nekotoon.app.data.prefs.MtrLang
import com.nekotoon.app.data.repo.ReaderPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MtrLayoutTest {

    @Test
    fun `fitRect centers image preserving aspect ratio`() {
        val rect = MtrLayout.fitRect(containerW = 400f, containerH = 800f, natW = 1000, natH = 1000)
        assertNotNull(rect)
        assertEquals(400f, rect!!.width, 0.01f)
        assertEquals(400f, rect.height, 0.01f)
        assertEquals(0f, rect.offsetX, 0.01f)
        assertEquals(200f, rect.offsetY, 0.01f)

        assertNull(MtrLayout.fitRect(0f, 800f, 100, 100))
    }

    @Test
    fun `layoutBox skips flagged boxes and picks language text`() {
        val skipped = MtrBox(x = 0.1f, y = 0.1f, w = 0.3f, h = 0.2f, zh = "繁體", zs = "简体", skip = true)
        assertNull(MtrLayout.layoutBox(skipped, 400f, 600f, MtrConfig()))

        val box = MtrBox(x = 0.1f, y = 0.1f, w = 0.3f, h = 0.2f, zh = "繁體測試", zs = "简体测试")
        val sc = MtrLayout.layoutBox(box, 400f, 600f, MtrConfig(lang = MtrLang.SC))
        val tw = MtrLayout.layoutBox(box, 400f, 600f, MtrConfig(lang = MtrLang.TW))
        assertEquals("简体测试", sc!!.lines.joinToString(""))
        assertEquals("繁體測試", tw!!.lines.joinToString(""))
    }

    @Test
    fun `pack avoids kinsoku punctuation at line start`() {
        val lines = MtrLayout.pack(listOf("你好世界！再见"), cap = 4, strict = false)
        assertNotNull(lines)
        assertTrue(lines!!.all { line -> !line.startsWith("！") })
    }

    @Test
    fun `scale down shrinks font size while scale up only raises cap`() {
        val smallBox = MtrBox(x = 0.1f, y = 0.1f, w = 0.15f, h = 0.15f, zs = "今天天气真不错啊")
        val base = MtrLayout.layoutBox(smallBox, 400f, 600f, MtrConfig(scale = 1f))!!
        val smaller = MtrLayout.layoutBox(smallBox, 400f, 600f, MtrConfig(scale = 0.7f))!!
        val larger = MtrLayout.layoutBox(smallBox, 400f, 600f, MtrConfig(scale = 1.4f))!!

        assertTrue(smaller.fontSize < base.fontSize)
        assertEquals(base.fontSize, larger.fontSize, 0.01f)

        // 大框受 40dp 上限时，A+ 会放宽上限
        val hugeBox = MtrBox(x = 0.05f, y = 0.05f, w = 0.9f, h = 0.5f, zs = "啊")
        val hugeBase = MtrLayout.layoutBox(hugeBox, 400f, 600f, MtrConfig(scale = 1f))!!
        val hugeUp = MtrLayout.layoutBox(hugeBox, 400f, 600f, MtrConfig(scale = 1.4f))!!
        assertEquals(40f, hugeBase.fontSize, 0.01f)
        assertEquals(56f, hugeUp.fontSize, 0.01f)
    }

    @Test
    fun `vertical punctuation classification matches official tables`() {
        assertEquals(VerticalCharTransform.ROTATE_90, MtrLayout.verticalTransformOf("「"))
        assertEquals(VerticalCharTransform.ROTATE_90, MtrLayout.verticalTransformOf("…"))
        assertEquals(VerticalCharTransform.SHIFT_PUNCT, MtrLayout.verticalTransformOf("。"))
        assertEquals(VerticalCharTransform.SHIFT_PUNCT, MtrLayout.verticalTransformOf("、"))
        assertEquals(VerticalCharTransform.NONE, MtrLayout.verticalTransformOf("字"))
    }

    @Test
    fun `parseTextColorArgb supports short long and fallback colors`() {
        assertEquals(0xFF111111.toInt(), MtrLayout.parseTextColorArgb("#111"))
        assertEquals(0xFFFF00AA.toInt(), MtrLayout.parseTextColorArgb("#FF00AA"))
        assertEquals(MtrLayout.DEFAULT_TEXT_ARGB, MtrLayout.parseTextColorArgb("bad"))
        assertEquals(MtrLayout.DEFAULT_TEXT_ARGB, MtrLayout.parseTextColorArgb("#xyz"))
        assertEquals(MtrLayout.DEFAULT_TEXT_ARGB, MtrLayout.parseTextColorArgb(""))
    }

    @Test
    fun `ReaderAiState resolves mtr page by path or offline index and color url with fallback`() {
        val mtrPage = MtrPageData(path = "/data/12/34/001.webp", w = 800, h = 1200)
        val state = ReaderAiState(
            hasMtr = true,
            hasMcolor = true,
            mtr = MtrUiState(
                state = "done",
                config = MtrConfig(on = true),
                result = MtrResultData(ver = 1, pages = listOf(mtrPage)),
                byPath = mapOf("data/12/34/001.webp" to mtrPage),
            ),
            mcolor = McolorUiState(
                state = "done",
                coloredPages = 1,
                config = McolorConfig(on = true),
                pagesMap = mapOf("data/12/34/001.webp" to "https://color.test/001.webp"),
            ),
        )
        val onlinePage = ReaderPage(
            index = 0,
            url = "https://img5.qy0.ru/data/12/34/001.webp?verify=123",
            lowQualityUrl = null,
            width = 800,
            height = 1200,
        )
        val originalOnlyPage = ReaderPage(
            index = 1,
            url = "https://img5.qy0.ru/data/12/34/002.webp?verify=123",
            lowQualityUrl = null,
            width = 800,
            height = 1200,
        )
        val offlinePage = ReaderPage(
            index = 0,
            url = "",
            lowQualityUrl = null,
            width = 800,
            height = 1200,
            localModel = "local",
        )

        assertEquals(mtrPage, state.mtrPageFor(onlinePage, totalPages = 2))
        assertEquals(mtrPage, state.mtrPageFor(offlinePage, totalPages = 1))
        assertEquals("https://color.test/001.webp", state.colorUrlFor(onlinePage))
        // 原彩/纯字页无上色条目时返回 null 回退原图
        assertNull(state.colorUrlFor(originalOnlyPage))

        val colorOff = state.copy(mcolor = state.mcolor.copy(config = McolorConfig(on = false)))
        assertNull(colorOff.colorUrlFor(onlinePage))
    }
}
