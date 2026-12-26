package com.nekotoon.app.data.repo

import com.nekotoon.app.data.db.DownloadDao
import com.nekotoon.app.data.db.ActiveRow
import com.nekotoon.app.data.db.DoneRow
import com.nekotoon.app.data.db.DownloadEntity
import com.nekotoon.app.data.db.DownloadStatus
import com.nekotoon.app.data.db.QueueRow
import com.nekotoon.app.data.download.PrivateStore
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.runBlocking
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
 * [DownloadRepo] 在存储之上的那层语义：什么算「完整」、本地页列表怎么构造、
 * 已下好的部分怎么贴回网络页列表。
 *
 * ⚠️ **磁盘布局本身（文件名、目录层级、`.part` 纪律）不在这里**，那些在
 * `PrivateStoreTest` 里。这一层只管「怎么解读磁盘上的东西」。
 *
 * ⚠️ 「磁盘是唯一事实来源」这条约定在这里锁住：DB 里存了多少不算数，文件在不在才作数。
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
        override suspend fun updateActive(
            aid: Long, status: DownloadStatus, error: String?, bytes: Long, at: Long, pages: Int?, done: Int?,
        ): Int = error("不该被调用")
        override fun observe(aid: Long): Flow<DownloadEntity?> = error("不该被调用")
        override fun observeQueue(): Flow<List<QueueRow>> = error("不该被调用")
        override fun observeDone(): Flow<List<DoneRow>> = error("不该被调用")
        override fun observeDoneIds(): Flow<List<Long>> = error("不该被调用")
        override fun observeQueuedIds(): Flow<List<Long>> = error("不该被调用")
        override fun observeSeries(sid: Long): Flow<List<DownloadEntity>> = error("不该被调用")
        override suspend fun seriesOnce(sid: Long): List<DownloadEntity> = error("不该被调用")
        override fun observeActive(): Flow<ActiveRow?> = error("不该被调用")
        override fun observeQueueCount(): Flow<Int> = error("不该被调用")
        override suspend fun get(aid: Long): DownloadEntity? = null
        override suspend fun delete(aid: Long) = error("不该被调用")
        override suspend fun updateProgress(aid: Long, doneCount: Int, pageCount: Int, bytes: Long, at: Long) =
            error("不该被调用")

        override suspend fun queued(): List<DownloadEntity> = error("不该被调用")
        override suspend fun activeAids(): List<Long> = error("不该被调用")
        override suspend fun insertIfAbsent(download: DownloadEntity): Long = error("不该被调用")
        override suspend fun markPendingIfIdle(aid: Long, at: Long, translated: Boolean?, colorStyle: String?): Int =
            error("不该被调用")
        override suspend fun markQueuedById(aid: Long, at: Long): Int = error("不该被调用")
        override suspend fun markQueuedOrdered(aid: Long, at: Long): Int = error("不该被调用")
        override suspend fun pauseAll(at: Long) = error("不该被调用")
        override suspend fun markPausedIfActive(aid: Long, at: Long): Int = error("不该被调用")
        override suspend fun markPausedIfRunning(aid: Long, at: Long) = error("不该被调用")
        override suspend fun markQueuedIfRunning(aid: Long, at: Long) = error("不该被调用")

        override suspend fun requeueUnfinished(at: Long) = error("不该被调用")
    }

    /** ⚠️ `by lazy` 不能省：`@Rule` 要到构造之后才生效，字段初始化器里访问 `temp.root` 会炸。 */
    private val store: PrivateStore by lazy { PrivateStore(File(temp.root, PrivateStore.DIR_NAME)) }

    private fun repo() = DownloadRepo(
        dao = FakeDao(),
        client = OkHttpClient(),
        json = Json { ignoreUnknownKeys = true },
        store = { store },
        now = { 1_700_000_000_000L },
    )

    private fun writePage(aid: Long, index: Int, bytes: String = "x") {
        store.pageFile(aid, index).apply {
            parentFile?.mkdirs()
            writeText(bytes)
        }
    }

    /** 构造一份「已下完整」的目录。 */
    private fun seed(repo: DownloadRepo, aid: Long, count: Int) {
        repeat(count) { writePage(aid, it) }
        runBlocking {
            repo.writeMetaFor(
                aid = aid,
                title = "标题",
                cover = "//t4.wnacg.download/x.webp",
                pageCount = count,
                pages = (0 until count).map { ReaderPage(it, "https://x/$it", null, 1600, 1200) },
            )
        }
    }

    @Test
    fun `meta_json 往返 宽高要原样保留`() {
        val repo = repo()
        seed(repo, 7L, 3)

        val meta = runBlocking { repo.readMeta(7L) }!!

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

        assertTrue(runBlocking { repo.isComplete(7L) })

        // 删掉一页就立刻不算完整 —— 不看 DB 记了什么
        store.pageFile(7L, 1).delete()
        assertFalse(runBlocking { repo.isComplete(7L) })
    }

    @Test
    fun `没有 meta 时不算完整 也拿不到本地页列表`() {
        val repo = repo()
        repeat(3) { writePage(7L, it) }

        assertFalse(runBlocking { repo.isComplete(7L) })
        assertNull(runBlocking { repo.localPagesOrNull(7L) })
    }

    @Test
    fun savedPageKeysMatchColorsWithoutStoringTemporaryUrls() = runBlocking {
        val repo = repo()
        val page = ReaderPage(0, "https://example.org/data/one.webp?verify=temporary", null, 100, 120)
        repo.writeMetaFor(7L, "title", "", 1, listOf(page))
        writePage(7L, 0)
        val saved = requireNotNull(repo.localPagesOrNull(7L)).single()
        assertEquals("", saved.url)
        assertEquals("data/one.webp", saved.pageKey)
    }

    @Test
    fun `本地完整时直接给出可读的页列表 不需要任何网络`() {
        val repo = repo()
        seed(repo, 7L, 3)

        val pages = runBlocking { repo.localPagesOrNull(7L) }!!

        assertEquals(3, pages.size)
        assertEquals(listOf(0, 1, 2), pages.map { it.index })
        pages.forEach { page ->
            assertEquals(store.pageFile(7L, page.index), page.localModel)
            // URL 留空是刻意的：本地可用时不该有任何网络回退
            assertEquals("", page.url)
        }
        // dataFor 必须给本地副本，否则 PageImage 会去走域名降级链
        assertEquals(store.pageFile(7L, 0), pages[0].dataFor(highSpeed = false))
    }

    @Test
    fun `localPagesOrNull 缺页时返回 null 而不是给一本不完整的书`() {
        val repo = repo()
        seed(repo, 7L, 5)
        store.pageFile(7L, 4).delete()

        assertNull(runBlocking { repo.localPagesOrNull(7L) })
    }

    @Test
    fun `overlayLocal 只给已经下好的页贴本地副本`() {
        val repo = repo()
        writePage(7L, 0)
        writePage(7L, 2)

        val pages = runBlocking {
            repo.overlayLocal(7L, (0 until 4).map { ReaderPage(it, "https://x/$it", null, 100, 200) })
        }

        assertEquals(store.pageFile(7L, 0), pages[0].localModel)
        assertNull(pages[1].localModel)
        assertEquals(store.pageFile(7L, 2), pages[2].localModel)
        assertNull(pages[3].localModel)
    }

    @Test
    fun `localFirstPages 本地完整时整本走本地`() {
        val repo = repo()
        seed(repo, 7L, 3)

        var remoteCalled = false
        val pages = runBlocking {
            repo.localFirstPages(7L) {
                remoteCalled = true
                (0 until 3).map { ReaderPage(it, "https://x/$it", null, 100, 200) }
            }
        }

        assertFalse(remoteCalled)
        assertEquals(3, pages.size)
        pages.forEach { page ->
            assertEquals(store.pageFile(7L, page.index), page.localModel)
            assertEquals("", page.url)
        }
    }

    @Test
    fun `localFirstPages 本地不完整时把已有的贴到网络页上`() {
        val repo = repo()
        writePage(7L, 1)

        val remote = (0 until 3).map { ReaderPage(it, "https://x/$it", null, 100, 200) }
        val pages = runBlocking { repo.localFirstPages(7L) { remote } }

        assertEquals(3, pages.size)
        assertNull(pages[0].localModel)
        assertEquals(store.pageFile(7L, 1), pages[1].localModel)
        assertNull(pages[2].localModel)
        // 页列表本身没有被换掉，只有 localModel 被贴上去
        assertEquals("https://x/0", pages[0].url)
    }

    @Test
    fun `没有目录时一切返回零 不抛异常`() {
        val repo = repo()

        assertEquals(0, runBlocking { repo.localPageCount(999L) })
        assertEquals(0L, runBlocking { repo.localBytes(999L) })
        assertFalse(runBlocking { repo.isComplete(999L) })
        assertNull(runBlocking { repo.readMeta(999L) })
        assertNull(runBlocking { repo.localPagesOrNull(999L) })
    }
}
