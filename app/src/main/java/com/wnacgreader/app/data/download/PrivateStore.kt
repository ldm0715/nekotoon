package com.wnacgreader.app.data.download

import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 下载落在应用私有目录：`{filesDir}/downloads/{aid}/`。
 *
 * ```
 * filesDir/downloads/{aid}/
 * ├── meta.json
 * ├── page_00000.img
 * └── ...
 * ```
 *
 * 零权限、零 SAF 坑，是**默认**位置。用户在设置里选了文件夹之后换成
 * [TreeStore]，那时这里就只作为迁移的源出现。
 *
 * ⚠️ **`filesDir` 必须排除出 Auto Backup** —— 一部 495 页的漫画约 280MB，
 * 进备份会撑爆 25MB 配额并导致**备份静默失败**。见 `res/xml/backup_rules.xml` 与
 * `res/xml/data_extraction_rules.xml`（两份都排除 `domain="file" path="downloads/"`）。
 */
class PrivateStore(private val root: File) : DownloadStore {

    override val label: String = "应用私有目录"

    fun albumDir(aid: Long): File = File(root, aid.toString())

    fun pageFile(aid: Long, index: Int): File = File(albumDir(aid), pageName(index))

    private fun partFile(aid: Long, index: Int): File = File(albumDir(aid), partName(index))

    /**
     * ⚠️ **一次 `list()` 走完**（纯 `readdir`，不含任何 `stat`），分类全按名字交给纯函数，
     * 只有活下来的页文件才各吃一次 `length()`。
     *
     * 这条规矩是从 `DownloadRepo.localPageCount` 那轮教训里带过来的：原来是
     * `listFiles { f -> … }`（`FileFilter`，单参），过滤器里就调了 `isFile` / `length()`，
     * 于是**目录下每一个条目**（含 `meta.json`、`.part`、杂物）都要吃两次 `stat`。
     * 一本 495 页的书约 990 次，dentry 缓存冷的时候能拖到秒级，而这个函数正压在
     * 阅读器 `ready` 门禁的关键路径上。
     *
     * ⚠️ 所以这里**不要**改成 `listFiles(...)` —— 两个重载长得几乎一样，代价差一倍。
     */
    override suspend fun scan(aid: Long): AlbumScan = withContext(Dispatchers.IO) {
        val dir = albumDir(aid)
        val names = dir.list() ?: return@withContext AlbumScan.EMPTY

        val entries = ArrayList<RawEntry>(names.size)
        for (name in names) {
            // 非页文件不需要大小，传 0 就行 —— `scanOf` 只在认得出下标时才看 size
            val size = if (indexOfPage(name) != null) File(dir, name).length() else 0L
            entries += RawEntry(name, size)
        }

        val metaJson = names.firstOrNull { it == META_NAME }?.let { name ->
            runCatching { File(dir, name).readText() }
                .onFailure { Log.w(TAG, "meta.json 读取失败 aid=$aid：${it.message}") }
                .getOrNull()
        }

        scanOf(entries, metaJson) { File(dir, it) }
    }

    override suspend fun ensureAlbum(aid: Long) = withContext(Dispatchers.IO) {
        val dir = albumDir(aid)
        if (!dir.isDirectory && !dir.mkdirs()) Log.w(TAG, "创建目录失败：$dir")
    }

    override suspend fun writeMeta(aid: Long, json: String) = withContext(Dispatchers.IO) {
        val dir = albumDir(aid)
        if (!dir.isDirectory && !dir.mkdirs()) {
            Log.w(TAG, "创建目录失败：$dir")
            return@withContext
        }
        runCatching { File(dir, META_NAME).writeText(json) }
            .onFailure { Log.w(TAG, "meta.json 写入失败 aid=$aid：${it.message}") }
        Unit
    }

    /**
     * `null` = 目录建不出来（磁盘满、`filesDir` 被清）。写文件的异常会正常往外抛。
     */
    override suspend fun openSink(aid: Long, index: Int): PageSink? = withContext(Dispatchers.IO) {
        val dir = albumDir(aid)
        if (!dir.isDirectory && !dir.mkdirs()) {
            Log.w(TAG, "创建目录失败：$dir")
            return@withContext null
        }
        // 上一次中断留下的临时文件 —— FileOutputStream 本来就会截断它，
        // 但 ` (n)` 那种变体不会被截断，交给 cleanPartials
        FileSink(partFile(aid, index), pageFile(aid, index))
    }

    /**
     * 直写最终文件名，不经过 `.part`。
     *
     * ⚠️ 这里**直接委托给 [openSink]**，不像 `TreeStore` 那样另开一条路 ——
     * 因为私有目录上 `renameTo` 是**同一卷内的元数据操作，代价约等于 0**
     * （SAF 那边要 65ms 是因为 provider 要为改名重印一次 MediaStore）。
     * 既然原子性是白送的，就没理由为了对齐接口而把它丢掉。
     */
    override suspend fun openDirectSink(aid: Long, index: Int): PageSink? = openSink(aid, index)

    override suspend fun deletePage(aid: Long, index: Int, model: Any?) = withContext(Dispatchers.IO) {
        val file = (model as? File) ?: pageFile(aid, index)
        if (!file.delete()) Log.w(TAG, "删除页文件失败：$file")
    }

    /**
     * ⚠️ 用 [isOurJunk] 这个**严格正则**筛，**绝不能**写成「`page_` 开头」——
     * 那会把用户自己放进来的 `page_mine.img` 一起删掉。见 `isOurJunk` 的 KDoc。
     */
    override suspend fun cleanPartials(aid: Long) = withContext(Dispatchers.IO) {
        val dir = albumDir(aid)
        dir.list()?.forEach { name ->
            if (isOurJunk(name)) File(dir, name).delete()
        }
        Unit
    }

    override suspend fun deleteAlbum(aid: Long) = withContext(Dispatchers.IO) {
        val dir = albumDir(aid)
        if (!dir.deleteRecursively()) Log.w(TAG, "删除目录失败：$dir")
        Unit
    }

    override suspend fun copyPageTo(model: Any?, out: OutputStream): Long = withContext(Dispatchers.IO) {
        val file = model as? File ?: return@withContext 0L
        // ⚠️ **不要关 `out`** —— 它属于 PageSink，关流和改名都由那边负责
        file.inputStream().use { it.copyTo(out) }
    }

    override suspend fun albumIds(): List<Long> = withContext(Dispatchers.IO) {
        root.listFiles { file -> file.isDirectory && file.name.toLongOrNull() != null }
            .orEmpty()
            .mapNotNull { it.name.toLongOrNull() }
            .sorted()
    }

    override suspend fun foreignRootEntries(): List<String> = withContext(Dispatchers.IO) {
        root.listFiles()
            .orEmpty()
            .filterNot { it.isDirectory && it.name.toLongOrNull() != null }
            .map { it.name }
    }

    /**
     * ⚠️ 这是**唯一**会真删根目录的实现 —— `filesDir/downloads` 是我们自己建的。
     * tree 实现那边是 no-op（用户选的文件夹不归我们删）。
     */
    override suspend fun deleteRootIfEmpty(): Unit = withContext(Dispatchers.IO) {
        if (root.list().isNullOrEmpty()) {
            if (!root.delete()) Log.w(TAG, "删除空目录失败：$root")
        } else {
            Log.w(TAG, "源目录不为空，保留：$root")
        }
    }

    /**
     * 先写 `.part` 再 `renameTo` —— 中断时不会留下一个「看起来下好了」的半截文件。
     *
     * 比 SAF 那边简单一档：POSIX 的 `renameTo` 是**覆盖**语义，不会像
     * `DocumentsContract.renameDocument` 那样在撞名时静默产出 `page_00000 (1).img`。
     */
    private class FileSink(private val part: File, private val target: File) : PageSink {
        private val stream = FileOutputStream(part, false)

        override val output: OutputStream get() = stream

        override suspend fun commit(): Boolean = withContext(Dispatchers.IO) {
            runCatching { stream.close() }
            // ⚠️ `length() > 0` 不能省：0 字节 = 没下完，不算数
            if (part.length() <= 0L) {
                part.delete()
                return@withContext false
            }
            if (!part.renameTo(target)) {
                part.delete()
                return@withContext false
            }
            true
        }

        override suspend fun abort() = withContext(Dispatchers.IO) {
            runCatching { stream.close() }
            part.delete()
            Unit
        }
    }

    companion object {
        private const val TAG = "PrivateStore"

        /**
         * 所有下载的根目录名（`filesDir` 下）。
         *
         * ⚠️ 常量必须只有一个来源。原来它在 `DownloadRepo` 里，存储页靠 `internal`
         * 引用它去拼路径 —— 两边各写一个字面量的话，改了一处存储页就会开始统计一个
         * **不存在的目录**：显示成 0 B，不报错，最难查的那种坏法。
         */
        const val DIR_NAME = "downloads"
    }
}
