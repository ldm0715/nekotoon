package com.wnacgreader.app.data.download

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * [PrivateStore] 的磁盘行为。
 *
 * 从 `DownloadRepoTest` 搬过来的那部分：**磁盘布局是整个离线功能的地基** ——
 * 文件名错了、完整性判定错了，表现是「下完了但读不了」或者「一直在重下」。
 *
 * ⚠️ 「磁盘是唯一事实来源」这条约定在这里锁住：DB 里记了多少不算数，文件在不在才作数。
 */
class PrivateStoreTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun store() = PrivateStore(File(temp.root, PrivateStore.DIR_NAME))

    private fun File.seedPage(bytes: String = "x"): File {
        parentFile?.mkdirs()
        writeText(bytes)
        return this
    }

    // ---------------- 布局 ----------------

    @Test
    fun `每本一个文件夹 挂在 downloads 下`() {
        val store = store()

        assertEquals(File(temp.root, "downloads/385414"), store.albumDir(385414L))
        assertEquals(store.albumDir(385414L), store.pageFile(385414L, 0).parentFile)
        assertEquals("page_00042.img", store.pageFile(385414L, 42).name)
    }

    // ---------------- scan ----------------

    @Test
    fun `scan 只数非空页 忽略 part meta 和别人的文件`() {
        val store = store()
        store.pageFile(1L, 0).seedPage()
        store.pageFile(1L, 1).seedPage()
        store.pageFile(1L, 2).seedPage(bytes = "") // 0 字节 = 没下完，不算数
        File(store.albumDir(1L), "page_00003.part").writeText("半截")
        File(store.albumDir(1L), META_NAME).writeText("{}")
        File(store.albumDir(1L), "随便什么.txt").writeText("x")

        val scan = runBlocking { store.scan(1L) }

        assertEquals(setOf(0, 1), scan.pages.keys)
        assertEquals(2, scan.pageCount)
        assertEquals(setOf("page_00003.part"), scan.junk.toSet())
        assertEquals("{}", scan.metaJson)
    }

    @Test
    fun `scan 给每页的 model 就是那个文件本身`() {
        val store = store()
        store.pageFile(7L, 1).seedPage("hello")

        val scan = runBlocking { store.scan(7L) }

        assertEquals(store.pageFile(7L, 1), scan.pages[1])
        assertEquals(5L, scan.sizes[1])
        assertEquals(5L, scan.bytes)
    }

    @Test
    fun `scan 把括号 n 变体收进 junk 而不是当成页`() {
        val store = store()
        store.pageFile(7L, 0).seedPage()
        File(store.albumDir(7L), "page_00001 (1).img").seedPage("x")

        val scan = runBlocking { store.scan(7L) }

        // ⚠️ 认成页的话，这一页会永远显示不了、还反复重下
        assertEquals(setOf(0), scan.pages.keys)
        assertEquals(setOf("page_00001 (1).img"), scan.junk.toSet())
    }

    @Test
    fun `没有目录时 scan 返回空壳 不抛异常`() {
        val scan = runBlocking { store().scan(999L) }

        assertTrue(scan.isEmpty)
        assertEquals(0, scan.pageCount)
        assertEquals(0L, scan.bytes)
        assertNull(scan.metaJson)
    }

    // ---------------- 写入 ----------------

    @Test
    fun `openSink 提交后落到最终文件名 临时文件不残留`() {
        val store = store()

        val ok = runBlocking {
            val sink = store.openSink(7L, 3)!!
            sink.output.write("hello".toByteArray())
            sink.commit()
        }

        assertTrue(ok)
        assertEquals("hello", store.pageFile(7L, 3).readText())
        assertTrue(store.albumDir(7L).list()!!.none { it.endsWith(PART_SUFFIX) })
    }

    @Test
    fun `openSink 提交 0 字节算失败 不留文件`() {
        val store = store()

        val ok = runBlocking {
            val sink = store.openSink(7L, 3)!!
            sink.commit()
        }

        assertFalse(ok)
        assertFalse(store.pageFile(7L, 3).exists())
        assertTrue(store.albumDir(7L).list().orEmpty().none { it.endsWith(PART_SUFFIX) })
    }

    @Test
    fun `openSink 放弃后什么都不留`() {
        val store = store()

        runBlocking {
            val sink = store.openSink(7L, 3)!!
            sink.output.write("半截".toByteArray())
            sink.abort()
        }

        assertFalse(store.pageFile(7L, 3).exists())
        assertTrue(store.albumDir(7L).list().orEmpty().none { it.endsWith(PART_SUFFIX) })
    }

    @Test
    fun `openSink 会重建被删掉的目录`() {
        val store = store()

        val sink = runBlocking { store.openSink(7L, 0) }

        assertTrue(sink != null)
        assertTrue(store.albumDir(7L).isDirectory)
    }

    @Test
    fun `writeMeta 往返`() {
        val store = store()

        runBlocking { store.writeMeta(7L, """{"aid":7}""") }

        assertEquals("""{"aid":7}""", runBlocking { store.scan(7L).metaJson })
    }

    // ---------------- 清理 ----------------

    @Test
    fun `cleanPartials 清掉 part 和括号变体`() {
        val store = store()
        store.pageFile(7L, 0).seedPage()
        File(store.albumDir(7L), "page_00001.part").writeText("半截")
        File(store.albumDir(7L), "page_00002 (1).img").writeText("半截")
        File(store.albumDir(7L), "page_00003 (1).part").writeText("半截")

        runBlocking { store.cleanPartials(7L) }

        assertEquals(listOf("page_00000.img"), store.albumDir(7L).list()!!.sorted())
    }

    @Test
    fun `cleanPartials 绝不碰用户自己的文件`() {
        // ⚠️ 这一条是防「本方案唯一会真正删掉用户数据」的那个坏法。
        //    用户自选的下载文件夹里有个 page_mine.img 是完全可能的。
        val store = store()
        store.pageFile(7L, 0).seedPage()
        File(store.albumDir(7L), "page_mine.img").writeText("用户的文件")
        File(store.albumDir(7L), "封面.jpg").writeText("用户的文件")
        File(store.albumDir(7L), META_NAME).writeText("{}")

        runBlocking { store.cleanPartials(7L) }

        assertEquals(
            listOf(META_NAME, "封面.jpg", "page_00000.img", "page_mine.img").sorted(),
            store.albumDir(7L).list()!!.sorted(),
        )
    }

    // ---------------- 根目录 ----------------

    @Test
    fun `albumIds 只认纯数字目录`() {
        val store = store()
        store.pageFile(7L, 0).seedPage()
        store.pageFile(385414L, 0).seedPage()
        // 空目录也算一本 —— albumIds 是纯磁盘列举，不看里面有没有东西
        store.albumDir(2L).mkdirs()
        File(store.rootDir(), "not-a-number").mkdirs()
        File(store.rootDir(), "README.txt").writeText("x")

        assertEquals(listOf(2L, 7L, 385414L), runBlocking { store.albumIds() })
    }

    @Test
    fun `foreignRootEntries 报告不属于我们的条目`() {
        val store = store()
        store.pageFile(7L, 0).seedPage()
        File(store.rootDir(), "not-a-number").mkdirs()
        File(store.rootDir(), "README.txt").writeText("x")

        assertEquals(
            setOf("not-a-number", "README.txt"),
            runBlocking { store.foreignRootEntries() }.toSet(),
        )
    }

    @Test
    fun `deleteAlbum 删掉整本`() {
        val store = store()
        store.pageFile(7L, 0).seedPage()

        runBlocking { store.deleteAlbum(7L) }

        assertFalse(store.albumDir(7L).exists())
        assertTrue(runBlocking { store.albumIds() }.isEmpty())
    }

    @Test
    fun `deleteRootIfEmpty 只在真的空了才删`() {
        val store = store()
        store.pageFile(7L, 0).seedPage()
        runBlocking { store.deleteRootIfEmpty() }
        assertTrue(store.rootDir().isDirectory)

        runBlocking { store.deleteAlbum(7L) }
        runBlocking { store.deleteRootIfEmpty() }
        assertFalse(store.rootDir().exists())
    }

    @Test
    fun `totalBytes 把每本的占用加起来`() {
        val store = store()
        store.pageFile(7L, 0).seedPage("12345")
        store.pageFile(7L, 1).seedPage("123")
        store.pageFile(8L, 0).seedPage("1234567")

        assertEquals(15L, runBlocking { store.totalBytes() })
    }

    /** 测试内部用，方便拿根目录。 */
    private fun PrivateStore.rootDir(): File = File(temp.root, PrivateStore.DIR_NAME)
}
