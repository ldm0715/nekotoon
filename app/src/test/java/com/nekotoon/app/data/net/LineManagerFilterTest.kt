package com.nekotoon.app.data.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LineManagerFilterTest {

    @Test
    fun `内置种子线路全部有效且不在废弃名单中`() {
        assertTrue(LineManager.SEED_LINES.isNotEmpty())
        LineManager.SEED_LINES.forEach { base ->
            assertTrue("种子线路 $base 应为有效线路", LineManager.isActiveApiLine(base))
            assertFalse("种子线路 $base 不应在废弃名单中", base in LineManager.DEPRECATED_API_LINES)
        }
    }

    @Test
    fun `废弃旧域名与控制面域名一律被过滤`() {
        val mixed = listOf(
            "https://api.wnacgapp1.date/",
            "https://api.wnapi1.cfd",
            "https://api.wnapi5.cfd",
            "https://api.wnfun1.buzz",
            "https://beacon.flintmetric.com",
            "https://gateway.quarrynode.net/",
            "https://api.wnfun2.buzz/",
            "HTTPS://API.WNFUN2.BUZZ",
            "https://api.wnfun3.site",
        )
        assertEquals(
            listOf("https://api.wnfun2.buzz", "https://api.wnfun3.site"),
            LineManager.filterActiveApiLines(mixed),
        )
    }

    @Test
    fun `图片域名统一剥掉协议与尾斜杠并去重`() {
        assertEquals(
            listOf("qy0.ru", "wnimg2.cfd", "wnimg6.cfd"),
            LineManager.normalizeImgDomains(
                listOf("https://qy0.ru/", "qy0.ru", "https://wnimg2.cfd", "http://wnimg6.cfd/"),
            ),
        )
        assertTrue("wnimg6.cfd" in LineManager.DEFAULT_IMG_DOMAINS)
        assertFalse("wnimg5.cfd" in LineManager.DEFAULT_IMG_DOMAINS)
    }
}
