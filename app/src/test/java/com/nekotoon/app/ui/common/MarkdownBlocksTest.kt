package com.nekotoon.app.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 更新说明的 Markdown → 块列表。纯函数，不碰 Compose 运行时。
 *
 * 这一层存在的意义就是让「AST 走对了没有」能在 JVM 上钉住 —— 真机上肉眼看
 * 「`##` 有没有被吃掉」比跑这个测试慢得多。
 */
class MarkdownBlocksTest {

    private fun plain(vararg blocks: MdBlock) = blocks.toList()

    private fun text(block: MdBlock): String = when (block) {
        is MdBlock.Heading -> block.spans.joinToString("") { it.text }
        is MdBlock.Para -> block.spans.joinToString("") { it.text }
        is MdBlock.Quote -> block.spans.joinToString("") { it.text }
        is MdBlock.Code -> block.text
        is MdBlock.Bullet -> block.items.joinToString("\n") { item -> item.joinToString("") { it.text } }
        is MdBlock.Ordered -> block.items.joinToString("\n") { item -> item.joinToString("") { it.text } }
        MdBlock.Rule -> ""
    }

    @Test
    fun `空输入返回空列表`() {
        assertEquals(emptyList<MdBlock>(), markdownBlocks(""))
        assertEquals(emptyList<MdBlock>(), markdownBlocks("   \n\n  "))
    }

    @Test
    fun `标题按井号个数分级，且井号不进正文`() {
        val blocks = markdownBlocks("# 一级\n\n## 二级\n\n### 三级")
        assertEquals(3, blocks.size)
        assertEquals(listOf(1, 2, 3), blocks.map { (it as MdBlock.Heading).level })
        assertEquals(listOf("一级", "二级", "三级"), blocks.map { text(it) })
    }

    @Test
    fun `段落就是段落`() {
        val blocks = markdownBlocks("第一行\n第二行")
        assertEquals(1, blocks.size)
        assertTrue(blocks[0] is MdBlock.Para)
        // 软换行是空格，不是换行
        assertEquals("第一行 第二行", text(blocks[0]))
    }

    @Test
    fun `无序列表按项拆开，符号不进正文`() {
        val blocks = markdownBlocks("- 苹果\n- 香蕉\n- 橘子")
        assertEquals(1, blocks.size)
        val list = blocks[0] as MdBlock.Bullet
        assertEquals(listOf("苹果", "香蕉", "橘子"), list.items.map { item -> item.joinToString("") { it.text } })
    }

    @Test
    fun `有序列表同样是按项拆开`() {
        val blocks = markdownBlocks("1. 第一步\n2. 第二步")
        val list = blocks[0] as MdBlock.Ordered
        assertEquals(listOf("第一步", "第二步"), list.items.map { item -> item.joinToString("") { it.text } })
    }

    @Test
    fun `行内粗体斜体行内码各自打标记，标记符号不进正文`() {
        val spans = (markdownBlocks("这是 **粗体** 与 *斜体* 与 `code`")[0] as MdBlock.Para).spans

        assertEquals("这是 粗体 与 斜体 与 code", spans.joinToString("") { it.text })
        assertTrue("粗体那截应带 bold", spans.any { it.text == "粗体" && it.bold })
        assertTrue("斜体那截应带 italic", spans.any { it.text == "斜体" && it.italic })
        assertTrue("行内码那截应带 code", spans.any { it.text == "code" && it.code })
    }

    @Test
    fun `链接只取文字，地址挂在 url 上`() {
        val spans = (markdownBlocks("见 [发布页](https://example.com/x)")[0] as MdBlock.Para).spans

        assertEquals("见 发布页", spans.joinToString("") { it.text })
        assertEquals("https://example.com/x", spans.firstOrNull { it.text == "发布页" }?.url)
        // 地址本身绝不能混进正文
        assertTrue(spans.none { it.text.contains("example.com") })
    }

    @Test
    fun `围栏代码原样保留，且去掉栅栏行`() {
        val blocks = markdownBlocks("```kotlin\nval a = 1\nval b = 2\n```")
        assertEquals(1, blocks.size)
        assertEquals("val a = 1\nval b = 2", (blocks[0] as MdBlock.Code).text)
    }

    @Test
    fun `引用与分隔线`() {
        val blocks = markdownBlocks("> 一句引用\n\n---\n")
        assertTrue(blocks[0] is MdBlock.Quote)
        assertEquals("一句引用", text(blocks[0]))
        assertTrue(blocks[1] is MdBlock.Rule)
    }

    /** release notes 里冒出一个我们没覆盖的语法，代价应该是「那段没样式」，不是弹层崩掉。 */
    @Test
    fun `没见过的语法不抛异常，文字照常出来`() {
        val blocks = markdownBlocks("| 列 | 值 |\n|---|---|\n| a | 1 |")
        assertTrue("表格没有专门的支持，但至少要出得来", blocks.isNotEmpty())
        assertTrue(text(blocks.first()).contains("列"))
    }

    @Test
    fun `畸形输入不抛异常`() {
        listOf("```", "#", "**", "[", "- ", "> ").forEach { src ->
            runCatching { markdownBlocks(src) }
                .onFailure { throw AssertionError("「$src」不该抛异常", it) }
        }
    }
}
