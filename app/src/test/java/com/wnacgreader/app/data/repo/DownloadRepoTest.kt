package com.wnacgreader.app.data.repo

import com.wnacgreader.app.data.db.DownloadDao
import com.wnacgreader.app.data.db.DoneRow
import com.wnacgreader.app.data.db.DownloadEntity
import com.wnacgreader.app.data.repo.DownloadRepo
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import okhttp3.OkHttpClient

/**
 * 下载的**磁盘布局**是整个离线功能的地基：文件名错了、完整性判定错了，
 * 表现是「下完了但读不了」或者「一直在重下」。
 *
 * 这些都是纯文件逻辑，不需要设备。
 *
 * ⚠️ 「磁盘是唯一事实来源」这条约定就在这里锁住：DB 里存了多少不算数，
 * 文件在不在才作数。
 */
class DownloadRepoTest {

    @get:Rule
    val temp = TemporaryFolder()

    /**
     * [DownloadRepo] 只在 DB 状态那几个方法里用 dao，文件逻辑一个都不碰。
     *
     * ⚠️ `DownloadDao` 是抽象类，新增一个抽象方法这里就编译不过 —— 加 DAO 方法时
     * 记得同步补 override，别让测试源集先红。
     */
    private class FakeDao : DownloadDao() {
        override suspend fun upsert(download: DownloadEntity) = error("不该被调用")
        override fun observe(aid: Long): Flow<DownloadEntity?> = error("不该被调用")
        override fun observeQueue(): Flow<List<DownloadEntity>> = error("不该被调用")
        override fun observeDone(): Flow<List<DoneRow>> = error("不该被调用")
        override fun observeDoneIds(): Flow<List<Long>> = error("不该被调用")
        override fun observeQueuedIds(): Flow<List<Long>> = error("不该被调用")
        override suspend fun get(aid: Long): DownloadEntity? = null
        override suspend fun delete(aid: Long) = error("不该被调用")
        override suspend fun updateProgress(aid: Long, doneCount: Int, pageCount: Int, bytes: Long, at: Long) =
            error("不该被调用")

        override suspend fun queued(): List<DownloadEntity> = error("不该被调用")
        override suspend fun activeAids(): List<Long> = error("不该被调用")
        override suspend fun insertIfAbsent(download: DownloadEntity): Long = error("不该被调用")
        override suspend fun markPendingIfIdle(aid: Long, at: Long): Int = error("不该被调用")
        override suspend fun markQueuedById(aid: Long, at: Long): Int = error("不该被调用")
        override suspend fun requeueAllPending(at: Long) = error("不该被调用")
        override suspend fun pauseAll(at: Long) = error("不该被调用")
        override suspend fun markPausedIfActive(aid: Long, at: Long): Int = error("不该被调用")
        override suspend fun markPausedIfRunning(aid: Long, at: Long) = error("不该被调用")
        override suspend fun markQueuedIfRunning(aid: Long, at: Long) = error("不该被调用")

        override suspend fun requeueUnfinished(at: Long) = error("不该被调用")
    }

    private fun repo() = DownloadRepo(
        dao = FakeDao(),
        client = OkHttpClient(),
        json = Json { ignoreUnknownKeys = true },
        filesDir = temp.root,
        now = { 1_700_000_000_000L },
    )

    private fun writePage(repo: DownloadRepo, aid: Long, index: Int, bytes: String = "x") {
        val file = repo.pageFile(aid, index)
        file.parentFile?.mkdirs()
        file.writeText(bytes)
    }

    /** 构造一份「已下完整」的目录。 */
    private fun seed(repo: DownloadRepo, aid: Long, count: Int) {
        repeat(count) { writePage(repo, aid, it) }
        repo.writeMetaFor(
            aid = aid,
            title = "标题",
            cover = "//t4.wnacg.download/x.webp",
            pageCount = count,
            pages = (0 until count).map {
                ReaderPage(it, "https://x/$it", null, 1600, 1200)
            },
        )
    }

    @Test
    fun `文件名用固定五位下标 保证字典序等于下标序`() {
        val repo = repo()

        assertEquals("page_00000.img", repo.pageFile(1L, 0).name)
        assertEquals("page_00042.img", repo.pageFile(1L, 42).name)
        assertEquals("page_00494.img", repo.pageFile(1L, 494).name)

        // 字典序 == 数值序，肉眼排查时不会乱
        val names = listOf(100, 9, 1000, 0).map { repo.pageFile(1L, it).name }.sorted()
        assertEquals(listOf("page_00000.img", "page_00009.img", "page_00100.img", "page_01000.img"), names)
    }

    @Test
    fun `存到 downloads 子目录下 每本一个文件夹`() {
        val repo = repo()
        val dir = repo.localDir(385414L)

        assertEquals(File(temp.root, "downloads/385414"), dir)
        assertEquals(dir, repo.pageFile(385414L, 0).parentFile)
    }

    @Test
    fun `localPageCount 只数非空页文件 忽略 part 与 meta`() {
        val repo = repo()
        writePage(repo, 1L, 0)
        writePage(repo, 1L, 1)
        // 0 字节 = 没下完，不算数
        writePage(repo, 1L, 2, bytes = "")
        File(repo.localDir(1L), "page_00003.part").writeText("半截")
        File(repo.localDir(1L), "meta.json").writeText("{}")
        File(repo.localDir(1L), "随便什么.txt").writeText("x")

        assertEquals(2, repo.localPageCount(1L))
    }

    @Test
    fun `meta_json 往返 宽高要原样保留`() {
        val repo = repo()
        seed(repo, 7L, 3)

        val meta = repo.readMeta(7L)!!

        assertEquals(7L, meta.aid)
        assertEquals("标题", meta.title)
        assertEquals("//t4.wnacg.download/x.webp", meta.cover)
        assertEquals(3, meta.pageCount)
        assertEquals(listOf(listOf(1600, 1200), listOf(1600, 1200), listOf(1600, 1200)), meta.dims)
    }

    @Test
    fun `下满了才算完整`() {
        val repo = repo()
        seed(repo, 7L, 3)

        assertTrue(repo.isComplete(7L))

        // 删掉一页就立刻不算完整 —— 不看 DB 记了什么
        repo.pageFile(7L, 1).delete()
        assertFalse(repo.isComplete(7L))
    }

    @Test
    fun `没有 meta 时不算完整 也拿不到本地页列表`() {
        val repo = repo()
        repeat(3) { writePage(repo, 7L, it) }

        assertFalse(repo.isComplete(7L))
        assertNull(repo.localPagesOrNull(7L))
    }

    @Test
    fun `本地完整时直接给出可读的页列表 不需要任何网络`() {
        val repo = repo()
        seed(repo, 7L, 3)

        val pages = repo.localPagesOrNull(7L)!!

        assertEquals(3, pages.size)
        assertEquals(listOf(0, 1, 2), pages.map { it.index })
        pages.forEach { page ->
            assertEquals(repo.pageFile(7L, page.index), page.localFile)
            // URL 留空是刻意的：本地可用时不该有任何网络回退
            assertEquals("", page.url)
        }
        // dataFor 必须给本地文件，否则 PageImage 会去走域名降级链
        assertEquals(repo.pageFile(7L, 0), pages[0].dataFor(highSpeed = false))
    }

    @Test
    fun `localPagesOrNull 缺页时返回 null 而不是给一本不完整的书`() {
        val repo = repo()
        seed(repo, 7L, 5)
        repo.pageFile(7L, 4).delete()

        assertNull(repo.localPagesOrNull(7L))
    }

    @Test
    fun `overlayLocal 只给已经下好的页贴本地文件`() {
        val repo = repo()
        writePage(repo, 7L, 0)
        writePage(repo, 7L, 2)

        val pages = repo.overlayLocal(
            7L,
            (0 until 4).map {
                ReaderPage(it, "https://x/$it", null, 100, 200)
            },
        )

        assertEquals(repo.pageFile(7L, 0), pages[0].localFile)
        assertNull(pages[1].localFile)
        assertEquals(repo.pageFile(7L, 2), pages[2].localFile)
        assertNull(pages[3].localFile)
    }

    @Test
    fun `cleanPartials 清掉上次中断留下的半截文件`() {
        val repo = repo()
        writePage(repo, 7L, 0)
        File(repo.localDir(7L), "page_00001.part").writeText("半截")
        File(repo.localDir(7L), "page_00002.part").writeText("半截")

        repo.cleanPartials(7L)

        assertEquals(1, repo.localPageCount(7L))
        assertTrue(repo.localDir(7L).listFiles()!!.none { it.name.endsWith(".part") })
    }

    @Test
    fun `没有目录时一切返回零 不抛异常`() {
        val repo = repo()

        assertEquals(0, repo.localPageCount(999L))
        assertEquals(0L, repo.localBytes(999L))
        assertFalse(repo.isComplete(999L))
        assertNull(repo.readMeta(999L))
        assertNull(repo.localPagesOrNull(999L))
    }
}
