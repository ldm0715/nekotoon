package com.wnacgreader.app.data.net

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * [LinesUiState.orderedImgDomains] 的规则：**只认用户的选择**。
 *
 * 全 App 只用一个全局图片域名（`ReaderRepo.pages()` 与 `ApiUrls.coverUrl()` 都取
 * 这个列表的 `first()`），所以列表顺序 = 用哪个域名。
 *
 * ## ⚠️ RTT 不参与排序（2026-09-18 改）
 *
 * 旧实现是「固定的排第一，其余按实测 TTFB 升序」。那等于**用户在设置页没固定时，
 * 程序会按测速数据自己挑一个** —— 与「线路和图片域名都只由用户决定」冲突，已删除。
 *
 * `imgRtt` 仍然采集（设置页要展示给用户看），但**只是显示**，不影响任何一个字节的去向。
 * 下面 `RTT 不影响顺序` 那几条就是钉这个的，别让排序逻辑偷偷回来。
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
    fun `没固定时保持内置顺序`() {
        assertEquals(domains, state().orderedImgDomains)
    }

    @Test
    fun `固定一个域名后排到第一位`() {
        assertEquals(
            listOf("wnimg2.cfd", "qy0.ru", "wnimg1.cfd"),
            state(pinned = "wnimg2.cfd").orderedImgDomains,
        )
    }

    // ---- 以下三条是「RTT 不许影响选择」的防回归 ----

    @Test
    fun `RTT 不影响顺序 —— 快的不会跑到前面去`() {
        assertEquals(
            domains,
            state(rtt = mapOf("qy0.ru" to 900L, "wnimg1.cfd" to 120L, "wnimg2.cfd" to 400L))
                .orderedImgDomains,
        )
    }

    @Test
    fun `RTT 不影响顺序 —— 没测过的也不会被挤到后面`() {
        assertEquals(
            domains,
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
