package com.wnacgreader.app.data.net

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * [LinesUiState.orderedImgDomains] 是整个图片域名功能的杠杆点：
 * 全 App 的封面都走 `ApiUrls.coverUrl(cover, imgDomains)`，而它只看 `first()`。
 *
 * 列表一旦排错，用户手选的域名就不会生效 —— 而且不会有任何报错，只会「静默不生效」，
 * 所以这里把顺序锁死。
 */
class OrderedImgDomainsTest {

    private val domains = listOf("qy0.ru", "wnimg1.cfd", "wnimg2.cfd")

    private fun state(
        pinned: String? = null,
        rtt: Map<String, Long> = emptyMap(),
    ) = LinesUiState(
        imgDomains = domains,
        pinnedImgDomain = pinned,
        imgRtt = rtt,
    )

    @Test
    fun `没固定也没测速时保持服务端下发的顺序`() {
        assertEquals(domains, state().orderedImgDomains)
    }

    @Test
    fun `固定一个域名后排到第一位`() {
        assertEquals(
            listOf("wnimg2.cfd", "qy0.ru", "wnimg1.cfd"),
            state(pinned = "wnimg2.cfd").orderedImgDomains,
        )
    }

    @Test
    fun `没固定时按实测 TTFB 升序`() {
        assertEquals(
            listOf("wnimg1.cfd", "wnimg2.cfd", "qy0.ru"),
            state(rtt = mapOf("qy0.ru" to 900L, "wnimg1.cfd" to 120L, "wnimg2.cfd" to 400L))
                .orderedImgDomains,
        )
    }

    @Test
    fun `没测过的域名排在测过的后面`() {
        // qy0.ru 没测过 → 垫底，即使它是服务端下发的第一个
        assertEquals(
            listOf("wnimg2.cfd", "wnimg1.cfd", "qy0.ru"),
            state(rtt = mapOf("wnimg1.cfd" to 400L, "wnimg2.cfd" to 120L)).orderedImgDomains,
        )
    }

    @Test
    fun `固定优先于测速结果`() {
        // qy0.ru 测出来更快，但用户明确固定了 wnimg1.cfd —— 用户意图优先
        assertEquals(
            listOf("wnimg1.cfd", "qy0.ru", "wnimg2.cfd"),
            state(
                pinned = "wnimg1.cfd",
                rtt = mapOf("qy0.ru" to 50L, "wnimg1.cfd" to 800L, "wnimg2.cfd" to 400L),
            ).orderedImgDomains,
        )
    }

    @Test
    fun `固定一个已被服务端下架的域名时不会凭空造出来`() {
        // 服务端列表变了、用户固定的那个已经不在里面 —— 只排序，不新增
        val ordered = state(pinned = "gone.example").orderedImgDomains
        assertEquals(domains.toSet(), ordered.toSet())
        assertEquals(domains, ordered)
    }

    @Test
    fun `列表为空时不崩`() {
        assertEquals(emptyList<String>(), LinesUiState().orderedImgDomains)
    }
}
