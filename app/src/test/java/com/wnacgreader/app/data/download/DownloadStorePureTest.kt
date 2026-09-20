package com.wnacgreader.app.data.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `DownloadStore` 里那几个**纯函数**。
 *
 * 为什么这一份比别的测试都值钱：SAF 那边（`TreeStore`）没有 Robolectric、也不打算引，
 * 它的逻辑要么是纯函数（在这里测）、要么是 `DocumentsContract` 的直译（只有真机能验）。
 * 所以**判定规则的正确性全靠这一个文件**。
 *
 * 三条最贵的约束：
 *
 * 1. `page_00000 (1).img` **不算页** —— AOSP 的 `renameDocument` 撞名时静默改名成它，
 *    算进去的表现是「这一页永远显示不了、还反复重下」；
 * 2. `page_00000 (1).part` **算垃圾** —— ` (n)` 插在扩展名之前，`endsWith(".part")` 会漏；
 * 3. `page_mine.img` **既不是页也不是垃圾** —— 那是用户自己放在文件夹里的文件，
 *    放宽成前缀匹配就会把它删掉。
 */
class DownloadStorePureTest {

    /** 只是给 `pages` 塞一个不透明的 model 用，别拿 `String` 当 model。 */
    private data class Model(val name: String)

    private fun scanOf(
        vararg entries: Pair<String, Long>,
        metaJson: String? = null,
    ): AlbumScan = scanOf(
        entries = entries.map { RawEntry(it.first, it.second) },
        metaJson = metaJson,
        modelFor = { Model(it) },
    )

    // ---------------- 命名 ----------------

    @Test
    fun `页名固定五位 且字典序等于下标序`() {
        assertEquals("page_00000.img", pageName(0))
        assertEquals("page_00042.img", pageName(42))
        assertEquals("page_00494.img", pageName(494))
        assertEquals("page_01000.img", pageName(1000))

        val names = listOf(100, 9, 1000, 0).map(::pageName).sorted()
        assertEquals(
            listOf("page_00000.img", "page_00009.img", "page_00100.img", "page_01000.img"),
            names,
        )
    }

    @Test
    fun `临时文件名 = 页名的扩展名换成 part`() {
        assertEquals("page_00000.part", partName(0))
        assertEquals("page_00494.part", partName(494))
    }

    @Test
    fun `indexOfPage 认得合法页名`() {
        assertEquals(0, indexOfPage("page_00000.img"))
        assertEquals(494, indexOfPage("page_00494.img"))
    }

    @Test
    fun `indexOfPage 不认被静默改名的 括号 n 变体`() {
        // ⚠️ 这一条是本轮最贵的断言。SAF 的 renameDocument 撞名时会产出它，
        //    一旦被当成「已下好的页」，阅读器就再也认不出这一页、反复重下。
        assertNull(indexOfPage("page_00000 (1).img"))
        assertNull(indexOfPage("page_00000 (12).img"))
    }

    @Test
    fun `indexOfPage 不认宽度不对的名字`() {
        // 改名后位数变了就不是同一个下标 —— 反查那一步挡的。
        assertNull(indexOfPage("page_00.img"))
        assertNull(indexOfPage("page_0000.img"))
        assertNull(indexOfPage("page_000000.img"))
    }

    @Test
    fun `indexOfPage 不认 part meta 和别人的文件`() {
        assertNull(indexOfPage("page_00000.part"))
        assertNull(indexOfPage("meta.json"))
        assertNull(indexOfPage("page_mine.img"))
        assertNull(indexOfPage(".nomedia"))
    }

    // ---------------- 垃圾判定 ----------------

    @Test
    fun `isOurJunk 认得 part 残留`() {
        assertTrue(isOurJunk("page_00000.part"))
        assertTrue(isOurJunk("page_00494.part"))
    }

    @Test
    fun `isOurJunk 认得括号 n 变体 且 n 在扩展名之前`() {
        // ⚠️ `buildUniqueFile` 把 ` (n)` 插在扩展名前 —— `page_00000.part (1)` 这种形态
        //    根本不存在，写成 `endsWith(".part")` 会漏掉真正的那个。
        assertTrue(isOurJunk("page_00000 (1).part"))
        assertTrue(isOurJunk("page_00000 (1).img"))
        assertTrue(isOurJunk("page_00000 (12).img"))
    }

    @Test
    fun `isOurJunk 不认合法页名`() {
        assertFalse(isOurJunk("page_00000.img"))
        assertFalse(isOurJunk("page_00494.img"))
    }

    @Test
    fun `isOurJunk 不认别人的文件`() {
        // ⚠️ **这是本方案唯一会真正删掉用户数据的坏法。**
        //    用户自选的下载文件夹里有个 `page_mine.img` 是完全可能的 ——
        //    它不能进 junk，因为 `cleanPartials` 会照着 junk 删。
        assertFalse(isOurJunk("page_mine.img"))
        assertFalse(isOurJunk("page_1.img"))
        assertFalse(isOurJunk("page_000000.img"))
        assertFalse(isOurJunk("meta.json"))
        assertFalse(isOurJunk(".nomedia"))
        assertFalse(isOurJunk("随便什么.txt"))
    }

    // ---------------- scanOf ----------------

    @Test
    fun `scanOf 按下标收敛 且忽略 meta 与别人的文件`() {
        val scan = scanOf(
            "page_00000.img" to 100L,
            "page_00002.img" to 300L,
            META_NAME to 20L,
            "page_mine.img" to 1L,
            ".nomedia" to 0L,
            "封面.jpg" to 999L,
            metaJson = """{"aid":7}""",
        )

        assertEquals(setOf(0, 2), scan.pages.keys)
        assertEquals(2, scan.pageCount)
        assertEquals(400L, scan.bytes)
        assertEquals("""{"aid":7}""", scan.metaJson)
        assertTrue(scan.junk.isEmpty())
    }

    @Test
    fun `scanOf 里 0 字节不算已下好`() {
        // 写入路径产不出 0 字节的 .img，但备份恢复 / 外部工具 / 用户手动塞文件都能。
        // 「磁盘才是唯一事实来源」这条原则要覆盖的正是这些来源。
        val scan = scanOf(
            "page_00000.img" to 100L,
            "page_00001.img" to 0L,
            "page_00002.img" to 300L,
        )

        assertEquals(setOf(0, 2), scan.pages.keys)
        assertEquals(2, scan.pageCount)
    }

    @Test
    fun `scanOf 把 part 与括号变体收进 junk 而不是 pages`() {
        val scan = scanOf(
            "page_00000.img" to 100L,
            "page_00001.part" to 50L,
            "page_00002 (1).img" to 80L,
            "page_00003 (1).part" to 10L,
        )

        assertEquals(setOf(0), scan.pages.keys)
        assertEquals(
            setOf("page_00001.part", "page_00002 (1).img", "page_00003 (1).part"),
            scan.junk.toSet(),
        )
    }

    @Test
    fun `scanOf 里尺寸未知按已下好算`() {
        // COLUMN_SIZE 契约上允许为 null（云盘类 provider）。
        // 我们没有第二个信息源，而 .part → 改名的纪律保证了 .img 只会是完整的 ——
        // 宁可当它有，也别让整本重下一遍。
        val scan = scanOf(
            "page_00000.img" to SIZE_UNKNOWN,
            "page_00001.img" to 0L,
        )

        assertEquals(setOf(0), scan.pages.keys)
        assertEquals(SIZE_UNKNOWN, scan.sizes[0])
    }

    @Test
    fun `scanOf 只为活下来的页建 model`() {
        val built = mutableListOf<String>()
        scanOf(
            entries = listOf(
                RawEntry("page_00000.img", 100L),
                RawEntry("page_00001.part", 50L),
                RawEntry("page_00002 (1).img", 80L),
                RawEntry(META_NAME, 20L),
                RawEntry("page_00003.img", 0L),
            ),
            metaJson = null,
            modelFor = { built += it; Model(it) },
        )

        // 垃圾、meta、0 字节的页都不该建 model（SAF 下一个 model 是一次 Uri 构造）
        assertEquals(listOf("page_00000.img"), built)
    }

    @Test
    fun `空目录是空壳`() {
        assertTrue(scanOf().isEmpty)
        assertFalse(scanOf("page_00000.img" to 1L).isEmpty)
        assertFalse(scanOf(metaJson = "{}").isEmpty)
    }

    // ---------------- 迁移：要拷哪些页 ----------------

    @Test
    fun `pagesToCopy 目标没有的要拷`() {
        val src = scanOf("page_00000.img" to 100L, "page_00001.img" to 200L)
        val dst = scanOf("page_00000.img" to 100L)

        assertEquals(listOf(1), pagesToCopy(src, dst))
    }

    @Test
    fun `pagesToCopy 尺寸一致就跳过`() {
        val src = scanOf("page_00000.img" to 100L, "page_00001.img" to 200L)
        val dst = scanOf("page_00000.img" to 100L, "page_00001.img" to 200L)

        assertTrue(pagesToCopy(src, dst).isEmpty())
    }

    @Test
    fun `pagesToCopy 尺寸对不上要重拷`() {
        // 上次中断留下的半成品：名字对、内容不全
        val src = scanOf("page_00000.img" to 100L)
        val dst = scanOf("page_00000.img" to 40L)

        assertEquals(listOf(0), pagesToCopy(src, dst))
    }

    @Test
    fun `pagesToCopy 尺寸未知时保守重拷`() {
        val src = scanOf("page_00000.img" to 100L)
        val dst = scanOf("page_00000.img" to SIZE_UNKNOWN)

        assertEquals(listOf(0), pagesToCopy(src, dst))
    }

    // ---------------- 迁移：能不能删源了 ----------------

    @Test
    fun `targetMatchesSource 完全一致时为真`() {
        val src = scanOf("page_00000.img" to 100L, "page_00001.img" to 200L, metaJson = "{}")
        val dst = scanOf("page_00000.img" to 100L, "page_00001.img" to 200L, metaJson = "{}")

        assertTrue(targetMatchesSource(src, dst))
    }

    @Test
    fun `targetMatchesSource 丢了 meta 就为假`() {
        // ⚠️ **尺寸复核发现不了这一条** —— 页全对、就是 meta 没搬。
        //    放过它的表现是「文件明明都在，阅读器却当没下过」。
        val src = scanOf("page_00000.img" to 100L, metaJson = """{"aid":7}""")
        val dst = scanOf("page_00000.img" to 100L)

        assertFalse(targetMatchesSource(src, dst))
    }

    @Test
    fun `targetMatchesSource meta 内容不同也为假`() {
        val src = scanOf("page_00000.img" to 100L, metaJson = """{"aid":7}""")
        val dst = scanOf("page_00000.img" to 100L, metaJson = """{"aid":8}""")

        assertFalse(targetMatchesSource(src, dst))
    }

    @Test
    fun `targetMatchesSource 页集合必须严格相等 多一页也不行`() {
        val src = scanOf("page_00000.img" to 100L)
        val dst = scanOf("page_00000.img" to 100L, "page_00001.img" to 200L)

        // 目标里多出来的那一页说明这个 {aid} 目录被别的东西污染过 ——
        // 只查「源里每一页都在」会放过它。
        assertFalse(targetMatchesSource(src, dst))
    }

    @Test
    fun `targetMatchesSource 页少一页为假`() {
        val src = scanOf("page_00000.img" to 100L, "page_00001.img" to 200L)
        val dst = scanOf("page_00000.img" to 100L)

        assertFalse(targetMatchesSource(src, dst))
    }

    @Test
    fun `targetMatchesSource 尺寸不同为假`() {
        val src = scanOf("page_00000.img" to 100L)
        val dst = scanOf("page_00000.img" to 40L)

        assertFalse(targetMatchesSource(src, dst))
    }

    @Test
    fun `targetMatchesSource 目标还有垃圾为假`() {
        val src = scanOf("page_00000.img" to 100L)
        val dst = scanOf("page_00000.img" to 100L, "page_00001.part" to 10L)

        assertFalse(targetMatchesSource(src, dst))
    }

    @Test
    fun `targetMatchesSource 尺寸未知不参与比对`() {
        val src = scanOf("page_00000.img" to SIZE_UNKNOWN)
        val dst = scanOf("page_00000.img" to 123L)

        // 没有办法证明它是坏的，就不判它坏 —— 否则 provider 不给 SIZE 时迁移永远失败。
        assertTrue(targetMatchesSource(src, dst))
    }
}
