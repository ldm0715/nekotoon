package com.nekotoon.app.ui.update

import com.nekotoon.app.ui.common.MdBlock
import com.nekotoon.app.ui.common.plainText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 更新说明的掐头。
 *
 * 拿 `CHANGELOG.md` 里真实的那一段当样例 —— 用户看到的「信息太多」正是它造成的：
 * 开头的版本标题行跟弹层自己那行标题、那枚胶囊说的是同一件事。
 *
 * ⚠️ **去尾是刻意没有的**：结尾的校验段确实是重复（哈希值 + 那行 `sha256sum` 用法），
 * 但那是更新日志自己没写好，不该由 App 去猜哪一段多余。所以下面那条「校验段原样保留」
 * 是个**约束**，不是没测到的缺口 —— 谁想加去尾规则，先改这条测试并说清理由。
 */
class ReleaseNotesTest {

    private val changelog = """
        ## 0.1.0 — 2026-09-21

        首个公开版本。最低支持 Android 8.0（API 26）。

        ### 新增

        - **WebDAV 备份**：收藏与分组同步到你自己的 WebDAV 目录。
        - **编号直达**：搜索框输入 `#385414` 直接打开该作品。

        ### 校验

        发布包 `nekotoon-0.1.0.apk` 的 SHA-256：

        ```
        8BDBF60235D43662B8182839B0502550F1BD6848F42A459F2E83CE66A1220054
        ```

        校验：`sha256sum nekotoon-0.1.0.apk`。
    """.trimIndent()

    private fun render(notes: String, version: String) =
        releaseNotesBlocks(notes, version).map { it.plainText() }

    @Test
    fun summaryUsesIntroWithoutVersionHeadingOrFormatting() {
        val section = ReleaseSection("0.1.0", 0L, releaseNotesBlocks(changelog, "0.1.0"))
        assertEquals("首个公开版本。最低支持 Android 8.0（API 26）。", section.summary)
    }

    @Test
    fun summaryFallsBackToFirstListItemAndHandlesEmptyNotes() {
        val blocks = releaseNotesBlocks("### 新增\n\n- **双栏**视图\n- 下载管理", "1.0.0")
        assertEquals("双栏视图", ReleaseSection("1.0.0", 0L, blocks).summary)
        assertEquals("", ReleaseSection("1.0.0", 0L, emptyList()).summary)
    }

    @Test
    fun `去掉开头的版本标题行`() {
        val out = render(changelog, "0.1.0")
        assertTrue("版本标题行不该出现", out.none { it.startsWith("0.1.0 — ") })
    }

    @Test
    fun `真正的内容一个字都不少`() {
        val out = render(changelog, "0.1.0")
        assertTrue(out.any { it.contains("首个公开版本") })
        assertTrue(out.any { it.contains("WebDAV 备份") })
        assertTrue(out.any { it.contains("编号直达") })
    }

    /** 见类注释：这是**有意保留**的，不是漏掉的。 */
    @Test
    fun `结尾的校验段原样保留`() {
        val out = render(changelog, "0.1.0")
        assertTrue(out.any { it == "校验" })
        assertTrue(out.any { it.contains("8BDBF602") })
    }

    /** 开头那块不是版本标题（比如直接写 `## 新增`）时不能乱掐。 */
    @Test
    fun `开头不是版本标题就原样留着`() {
        assertEquals(listOf("新增", "一条"), render("## 新增\n\n- 一条\n", "0.1.0"))
    }

    @Test
    fun `版本号对不上时不掐开头`() {
        assertTrue(render("## 0.9.9 — 2026-01-01\n\n正文\n", "0.1.0").any { it.contains("0.9.9") })
    }

    /** 版本号为空时 `contains("")` 恒真，不能因此把开头那块掐掉。 */
    @Test
    fun `版本号为空时不掐开头`() {
        assertEquals(listOf("新增", "一条"), render("## 新增\n\n- 一条\n", ""))
    }

    /** 开头是段落而不是标题时不该被动。 */
    @Test
    fun `开头是段落时不动`() {
        assertEquals(listOf("0.1.0 修了一堆东西"), render("0.1.0 修了一堆东西\n", "0.1.0"))
    }

    @Test
    fun `空说明返回空列表`() {
        assertEquals(emptyList<MdBlock>(), releaseNotesBlocks("", "0.1.0"))
        assertEquals(emptyList<MdBlock>(), releaseNotesBlocks("   \n\n ", "0.1.0"))
    }
}
