package com.wnacgreader.app.data.download

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import java.io.FileNotFoundException
import java.io.OutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 下载落在**用户自己选的文件夹**里（SAF 目录树）。
 *
 * ## 为什么一次 `DocumentFile` 都不用
 *
 * `DocumentFile.listFiles()` 是**每个子项一次 IPC** —— 一本 495 页的书就是 495 趟
 * ContentProvider，而整本列举正压在阅读器 `ready` 的门禁路径上。这里改用
 * `DocumentsContract` + **一次带 projection 的 query**：
 *
 * | 做法 | 每本的 IPC |
 * |---|---|
 * | `DocumentFile.listFiles()` | N + 1 |
 * | `buildChildDocumentsUriUsingTree` + projection query | **1** |
 *
 * 这正是 `phase-6-downloads-offline.md` 当初否掉 SAF 的理由之一（「`DocumentFile`
 * 逐文件写入慢」）—— 它建立在 `DocumentFile` 之上，绕开之后就不成立了。
 *
 * ⚠️ **projection 只点需要的列。** `FileSystemProvider.includeFile` 只填被点到的列，
 * 而每一列背后都是 provider 侧一次系统调用：`COLUMN_FLAGS` → `canWrite()`、
 * `COLUMN_LAST_MODIFIED` → `lastModified()`、`COLUMN_MIME_TYPE` → `isDirectory()`。
 * 这是 `DownloadRepo.localPageCount` 那条 `stat` 代价教训的 SAF 版本。
 * 所以页目录用 [PAGE_PROJECTION]（三列），只有根目录才用 [ROOT_PROJECTION]
 * （多一列 MIME 用来认目录）—— 根下只有几十本，那点代价可以忽略。
 *
 * ⚠️ **`meta.json` 的内容不在 cursor 里。** 契约上没有「按名字读内容」这回事，
 * 老老实实多花一次 IPC 去 `openInputStream`。别以为这里漏了优化。
 *
 * ## docId 的边界
 *
 * `getDocumentId(uri)` 的返回值**可以**原样喂回 `buildDocumentUriUsingTree` /
 * `buildChildDocumentsUriUsingTree` —— 那是契约定好的用法。但**绝不能**靠
 * `albumDocId + "/page_00000.img"` 由父推子：`ExternalStorageProvider` 恰好就是这个
 * 格式，但那是实现细节，换 provider 立刻散架。同理，判断"改名落到哪个名字上"只能查
 * `COLUMN_DISPLAY_NAME`，不能解析 docId 的末段。
 *
 * ## 目录不可用 ≠ 这本不存在
 *
 * 这两种情况**必须分开**：前者要显式失败（用户在设置页看到"文件夹不可用"），
 * 后者才是"这本没下过、返回空"。合并的话，SD 卡被拔掉时所有书都会显示成"未下载"
 * 然后**全量重下**。所以 [queryChildren] 把异常**原样抛出**，只有
 * `{aid}` 目录确实不在时才返回 [AlbumScan.EMPTY]。
 */
class TreeStore(
    private val resolver: ContentResolver,
    /** ⚠️ 用户选的是**那一层目录**本身，`ACTION_OPEN_DOCUMENT_TREE` 返回的 tree uri。 */
    val treeUri: Uri,
) : DownloadStore {

    /**
     * `aid → {aid}` 目录的 docId。
     *
     * ⚠️ **不缓存是性能的分水岭**：每次 `openSink` 都要列一遍根目录去找 `{aid}`，
     * 495 页就是 495 次多余的 IPC。
     *
     * 只在主线程之外被读写（所有方法都 `withContext(Dispatchers.IO)`），
     * 但失败重试会跨线程恢复，所以用 `@Volatile` 的不可变替换而不是原地改。
     */
    @Volatile
    private var cachedDocIds: Map<Long, String> = emptyMap()

    private val treeDocId: String = DocumentsContract.getTreeDocumentId(treeUri)

    override val label: String = treePathLabel(treeDocId)

    // ---------------- 读 ----------------

    override suspend fun scan(aid: Long): AlbumScan = withContext(Dispatchers.IO) {
        retryIfStale(aid) {
            val albumDocId = albumDocIdOrNull(aid) ?: return@retryIfStale AlbumScan.EMPTY
            val rows = queryChildren(albumDocId, PAGE_PROJECTION) ?: return@retryIfStale AlbumScan.EMPTY

            val docIdsByName = HashMap<String, String>(rows.size)
            val entries = ArrayList<RawEntry>(rows.size)
            for (row in rows) {
                docIdsByName[row.name] = row.docId
                entries += RawEntry(row.name, row.size)
            }

            // 内容不在 cursor 里，多花一次 IPC 读
            val metaJson = docIdsByName[META_NAME]?.let { readText(documentUri(it)) }

            scanOf(entries, metaJson) { name -> documentUri(docIdsByName.getValue(name)) }
        }
    }

    override suspend fun albumIds(): List<Long> = withContext(Dispatchers.IO) {
        rootChildren().orEmpty()
            .filter { it.isDirectory }
            .mapNotNull { it.name.toLongOrNull() }
            .sorted()
    }

    override suspend fun foreignRootEntries(): List<String> = withContext(Dispatchers.IO) {
        // ⚠️ `{aid} (1)` 这种目录也算「陌生条目」：它是我们自己的 bug 留下的孤儿
        // （见 [ensureAlbumDocId]），不能静默滑过去 —— 迁移前的目标体检要拦下它。
        rootChildren().orEmpty()
            .filterNot { it.isDirectory && it.name.toLongOrNull() != null }
            .map { it.name }
    }

    // ---------------- 写 ----------------

    override suspend fun ensureAlbum(aid: Long) = withContext(Dispatchers.IO) {
        ensureAlbumDocId(aid)
        Unit
    }

    override suspend fun writeMeta(aid: Long, json: String) = withContext(Dispatchers.IO) {
        runCatching {
            retryIfStale(aid) {
                val albumDocId = ensureAlbumDocId(aid) ?: throw FileNotFoundException("建不出 $aid 的目录")
                val existing = findChild(albumDocId, META_NAME)
                // 已存在就**清空重写**：`createDocument` 撞名会给你 `meta (1).json` 之类的名字，
                // 那时 `scan` 读到的还是旧的那一份
                val uri = existing?.let { documentUri(it.docId) }
                    ?: createChild(albumDocId, MIME_OCTET_STREAM, META_NAME)?.let(::documentUri)
                    ?: throw FileNotFoundException("建不出 $META_NAME")
                resolver.openOutputStream(uri, "wt")?.use { it.write(json.toByteArray()) }
                    ?: throw FileNotFoundException("写不进 $META_NAME")
            }
        }.onFailure { Log.w(TAG, "meta.json 写入失败 aid=$aid：${it.message}") }
        Unit
    }

    /** `null` = 连临时文件都建不出来（目录建不了、文件夹被拔了、没有写权限）。 */
    override suspend fun openSink(aid: Long, index: Int): PageSink? = withContext(Dispatchers.IO) {
        runCatching {
            retryIfStale(aid) {
                // ⚠️ 用**返回的 docId**，不用我们请求的那个名字 —— `createDocument` 撞名时
                // 会给你 `page_00000 (1).part`。那个中间名无所谓，`commit` 会改回目标名。
                // 残留的旧 `.part` 由 `cleanPartials` 在每次开工前统一清，不在这里逐页查
                // （逐页查要多一次目录列举 = 每页一次 IPC）。
                val albumDocId = ensureAlbumDocId(aid)
                    ?: throw FileNotFoundException("建不出 $aid 的目录")
                val created = createChild(albumDocId, MIME_OCTET_STREAM, partName(index))
                    ?: throw FileNotFoundException("建不出第 $index 页的临时文件")
                val partUri = documentUri(created)
                val out = resolver.openOutputStream(partUri, "w")
                    ?: throw FileNotFoundException("写不进第 $index 页的临时文件")

                TreeSink(out, partUri, albumDocId, index)
            }
        }.getOrNull()
    }

    /**
     * 直写最终文件名 —— 迁移专用。见 [DownloadStore.openDirectSink] 的说明。
     *
     * 省掉的四步：`createDocument` 建 `.part`（40ms 里那一份）、「查同名」（28ms，且 O(N)）、
     * `renameDocument`（**65ms**）、「查落到的名字」（7ms）。
     * 只留 `createDocument`（最终名）+ `openOutputStream` + 写 + `close` ≈ **83ms/页**。
     *
     * ⚠️ 调用方必须**先删掉同名目标**（`migrateOne` 里已经那么做了）——
     * `createDocument` 撞名会给你 `page_00000 (1).img`，而这条路没有改名那一步的复核兜底，
     * 只能靠迁移收尾那次 `scan` 把它认成 `junk`、把这一页认成"缺页"，从而**不删源**。
     */
    override suspend fun openDirectSink(aid: Long, index: Int): PageSink? = withContext(Dispatchers.IO) {
        runCatching {
            retryIfStale(aid) {
                val albumDocId = ensureAlbumDocId(aid)
                    ?: throw FileNotFoundException("建不出 $aid 的目录")
                val created = createChild(albumDocId, MIME_OCTET_STREAM, pageName(index))
                    ?: throw FileNotFoundException("建不出第 $index 页")
                val fileUri = documentUri(created)
                val out = resolver.openOutputStream(fileUri, "w")
                    ?: throw FileNotFoundException("写不进第 $index 页")

                DirectSink(out, fileUri)
            }
        }.getOrNull()
    }

    override suspend fun deletePage(aid: Long, index: Int, model: Any?) = withContext(Dispatchers.IO) {
        val uri = model as? Uri ?: return@withContext
        runCatching { DocumentsContract.deleteDocument(resolver, uri) }
        Unit
    }

    override suspend fun cleanPartials(aid: Long) = withContext(Dispatchers.IO) {
        // 尽力而为：文件夹不可用时清不掉也没关系，别让它把调用方（下载/迁移）打断
        val albumDocId = runCatching { albumDocIdOrNull(aid) }.getOrNull() ?: return@withContext
        // ⚠️ 用 `isOurJunk` 的**严格正则**筛，绝不能写成「`page_` 开头」——
        // 用户选的文件夹是**别人的目录**，一个 `page_mine.img` 会被误删。
        runCatching { queryChildren(albumDocId, PAGE_PROJECTION) }.getOrNull().orEmpty()
            .filter { isOurJunk(it.name) }
            .forEach { runCatching { DocumentsContract.deleteDocument(resolver, documentUri(it.docId)) } }
        Unit
    }

    /**
     * 删整本。
     *
     * `DocumentsProvider.deleteDocument` 的契约里明写「目录里的文档可能被一并删除」，
     * 所以删目录文档就是递归删 —— 这是契约允许的，不是赌的行为。
     */
    override suspend fun deleteAlbum(aid: Long) = withContext(Dispatchers.IO) {
        val albumDocId = runCatching { albumDocIdOrNull(aid) }.getOrNull()
        if (albumDocId == null) {
            Log.w(TAG, "找不到 aid=$aid 的目录，跳过删除")
            return@withContext
        }
        runCatching { DocumentsContract.deleteDocument(resolver, documentUri(albumDocId)) }
            .onSuccess { forget(aid) }
            .onFailure { Log.w(TAG, "删除目录失败 aid=$aid：${it.message}") }
        Unit
    }

    override suspend fun copyPageTo(model: Any?, out: OutputStream): Long = withContext(Dispatchers.IO) {
        val uri = model as? Uri ?: return@withContext 0L
        // ⚠️ **不要关 `out`** —— 它属于 PageSink，关流和改名都由那边负责
        resolver.openInputStream(uri)?.use { it.copyTo(out) } ?: 0L
    }

    // ---------------- 目录解析 ----------------

    /**
     * 找到（必要时创建）`{aid}` 目录，返回它的 docId。
     *
     * ⚠️ **顺序是死的：先列 root 找，找不到才 create。**
     *
     * `createDocument` 对**目录**用的也是 `FileUtils.buildUniqueFile` —— 对已存在的
     * `{aid}` 直接 create 会得到一个 **`{aid} (1)` 目录**。而 [albumIds] 只认纯数字
     * 目录名，那个目录就成了**看不见的孤儿**：数据在里面、DB 有记录、阅读器读不到。
     * create 之后**仍然要复核名字**，理由同上。
     */
    private fun ensureAlbumDocId(aid: Long): String? {
        cachedDocIds[aid]?.let { return it }
        val name = aid.toString()

        // ① 先找
        val existing = rootChildren().orEmpty().firstOrNull { it.isDirectory && it.name == name }
        if (existing != null) return remember(aid, existing.docId)

        // ② 找不到才建
        val created = createChild(rootDocId(), MIME_TYPE_DIR, name) ?: return null
        val createdUri = documentUri(created)

        // ③ ⚠️ 建完必须复核名字 —— 撞名时 `buildUniqueFile` 会给你 `{aid} (1)`
        if (displayNameOf(createdUri) != name) {
            Log.w(TAG, "建出来的目录名不是「$name」，已删除")
            runCatching { DocumentsContract.deleteDocument(resolver, createdUri) }
            return null
        }

        // 顺手挡掉相册：用户可能把这个文件夹选在 `Pictures/` 或 `DCIM/` 里，
        // 上百张页图会被 MediaStore 扫进系统相册。**每本只写一次**（只在新建分支上）。
        // ⚠️ 失败**静默吞掉** —— 这是个加分项，不该因为它让整本下载失败。
        runCatching { createChild(created, MIME_OCTET_STREAM, NOMEDIA_NAME) }

        return remember(aid, created)
    }

    /** 只找不建。没找到返回 `null` —— `scan` 对不存在的本子要返回空，不能凭空建目录。 */
    private fun albumDocIdOrNull(aid: Long): String? {
        cachedDocIds[aid]?.let { return it }
        val name = aid.toString()
        val found = rootChildren().orEmpty().firstOrNull { it.isDirectory && it.name == name } ?: return null
        return remember(aid, found.docId)
    }

    private fun remember(aid: Long, docId: String): String {
        cachedDocIds = cachedDocIds + (aid to docId)
        return docId
    }

    /** ⚠️ 用户可能在系统文件管理器里把文件夹删了 / 改名了 / 拔了 SD 卡，缓存会过期。 */
    private fun forget(aid: Long) {
        cachedDocIds = cachedDocIds - aid
    }

    /**
     * 缓存过期时清掉重来一次。
     *
     * 只重试**一次**，不循环 —— 真的不可用（SD 卡拔了）时第二次照样抛，
     * 那时就该让异常冒出去，由调用方显式失败，**不静默回落到私有目录**
     * （静默回落会让数据散在两处，存储页的数字开始撒谎）。
     */
    private suspend fun <T> retryIfStale(aid: Long, block: suspend () -> T): T = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (!isStaleReference(e)) throw e
        forget(aid)
        block()
    }

    private fun isStaleReference(e: Throwable): Boolean =
        e is FileNotFoundException ||
            (e is IllegalArgumentException && e.message?.contains("no root", ignoreCase = true) == true)

    private fun rootDocId(): String = treeDocId

    // ---------------- ContentProvider 原语 ----------------

    private data class ChildRow(val docId: String, val name: String, val size: Long, val isDirectory: Boolean)

    /**
     * 一次 query 拿到 [parentDocId] 下的全部子项。
     *
     * ⚠️ **一次**。这是整个类存在的理由 —— `DocumentFile.listFiles()` 是每子项一次 IPC。
     *
     * ⚠️ 异常**原样抛出**（根目录不可用必须让调用方知道），只有"列不出来"
     * 和"父项不是目录"这两种 provider 侧的软失败才落到 `null`。
     */
    private fun queryChildren(parentDocId: String, projection: Array<String>): List<ChildRow>? {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        resolver.query(uri, projection, null, null, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)

            return buildList(cursor.count) {
                while (cursor.moveToNext()) {
                    val docId = cursor.getString(idIdx) ?: continue
                    val name = cursor.getString(nameIdx) ?: continue
                    // SIZE 契约上允许为 null（云盘类 provider）—— 见 SIZE_UNKNOWN 的说明
                    val size = if (sizeIdx < 0 || cursor.isNull(sizeIdx)) SIZE_UNKNOWN else cursor.getLong(sizeIdx)
                    val isDirectory = mimeIdx >= 0 &&
                        cursor.getString(mimeIdx) == DocumentsContract.Document.MIME_TYPE_DIR
                    add(ChildRow(docId, name, size, isDirectory))
                }
            }
        }
        return null
    }

    private fun rootChildren(): List<ChildRow>? = queryChildren(rootDocId(), ROOT_PROJECTION)

    private fun findChild(parentDocId: String, name: String): ChildRow? =
        queryChildren(parentDocId, PAGE_PROJECTION)?.firstOrNull { it.name == name }

    /** 返回**新文档的 docId**（不是我们请求的名字 —— 撞名时 provider 会改）。 */
    private fun createChild(parentDocId: String, mimeType: String, name: String): String? =
        runCatching {
            DocumentsContract.createDocument(resolver, documentUri(parentDocId), mimeType, name)
                ?.let { DocumentsContract.getDocumentId(it) }
        }.getOrNull()

    /** ⚠️ 拿名字**只能查**，不能解析 docId —— 那是 provider 私有格式。 */
    private fun displayNameOf(uri: Uri): String? = runCatching {
        resolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull()

    private fun documentUri(docId: String): Uri =
        DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)

    private fun readText(uri: Uri): String? =
        runCatching { resolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } }.getOrNull()

    /**
     * 正在写的一页。
     *
     * [commit] 的四步**一个都不能省**，尤其是第 ③ 步那次复核。
     */
    private inner class TreeSink(
        private val stream: OutputStream,
        private val partUri: Uri,
        private val albumDocId: String,
        private val index: Int,
    ) : PageSink {

        override val output: OutputStream get() = stream

        override suspend fun commit(): Boolean = withContext(Dispatchers.IO) {
            // ① 关流必须在改名之前 —— provider 那边要看到文件已经落定
            runCatching { stream.close() }

            // ② 目标名已存在就先删。**不删的话 `renameDocument` 不会失败** ——
            //    AOSP `FileSystemProvider.renameDocument` 走 `FileUtils.buildUniqueFile`，
            //    它会静默把新名字改成 `page_00000 (1).img`，还返回一个看着很正常的 docId。
            //    那种文件 `indexOfPage` 认不出来 → 这一页永远显示不了、还反复重下、磁盘一直涨。
            findChild(albumDocId, pageName(index))?.let {
                runCatching { DocumentsContract.deleteDocument(resolver, documentUri(it.docId)) }
            }

            val renamed = try {
                DocumentsContract.renameDocument(resolver, partUri, pageName(index))
            } catch (e: IllegalStateException) {
                // provider 失败时是**抛**的（`Failed to rename to …`），不是回 null
                Log.w(TAG, "第 $index 页改名失败：${e.message}")
                null
            }

            // ③ ⚠️ 改完必须核对**落到的名字**。
            //    `renameDocument` 返回 null 不是"失败"，是"名字没变"；名字被改成 ` (1)`
            //    时它反而会返回一个正常 docId。所以只有查 display name 才作数。
            //    ⚠️ 查名字，**不是**解析 docId —— `getDocumentId(uri)` 是 provider 私有格式。
            if (renamed != null && displayNameOf(renamed) == pageName(index)) return@withContext true

            // ④ 没落到 —— 两样都删掉。宁可这一页失败重下，也不要留一个 ` (1)` 孤儿。
            renamed?.let { stale -> runCatching { DocumentsContract.deleteDocument(resolver, stale) } }
            runCatching { DocumentsContract.deleteDocument(resolver, partUri) }
            false
        }

        override suspend fun abort() = withContext(Dispatchers.IO) {
            runCatching { stream.close() }
            runCatching { DocumentsContract.deleteDocument(resolver, partUri) }
            Unit
        }
    }

    /**
     * 直写最终文件名的那条路。见 [DownloadStore.openDirectSink]。
     *
     * ⚠️ [abort] **必须删掉那个半截的最终文件** —— 留着的话 `scanOf` 会把它算成
     * 「已下好的页」（size > 0），比 `.part` 残留危险得多。
     */
    private inner class DirectSink(
        private val stream: OutputStream,
        private val fileUri: Uri,
    ) : PageSink {

        override val output: OutputStream get() = stream

        override suspend fun commit(): Boolean = withContext(Dispatchers.IO) {
            runCatching { stream.close() }.isSuccess
        }

        override suspend fun abort() = withContext(Dispatchers.IO) {
            runCatching { stream.close() }
            runCatching { DocumentsContract.deleteDocument(resolver, fileUri) }
            Unit
        }
    }

    /** 见 [retryIfStale] 的说明。 */
    companion object {
        private const val TAG = "TreeStore"
        private const val NOMEDIA_NAME = ".nomedia"
        private const val MIME_OCTET_STREAM = "application/octet-stream"
        private const val MIME_TYPE_DIR = DocumentsContract.Document.MIME_TYPE_DIR

        /** 页目录用。**三列，别加** —— 每一列背后都是 provider 侧一次系统调用。 */
        private val PAGE_PROJECTION = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_SIZE,
        )

        /** 根目录用。多一列 MIME 才认得出目录 —— 根下只有几十本，这点代价可以忽略。 */
        private val ROOT_PROJECTION = PAGE_PROJECTION + DocumentsContract.Document.COLUMN_MIME_TYPE
    }
}

/**
 * `primary:Documents/wnacg` → 「内部存储 / Documents / wnacg」。
 *
 * ⚠️ `primary` 之外的 rootId 是卷的 UUID（SD 卡），这里**只能显示 UUID** ——
 * 要拿卷的显示名得再查一次 root 文档（1 IPC），为一个副标题不值。
 *
 * ⚠️ 这是**纯函数**，所以它进 JVM 单测；`TreeStore` 别的东西只有真机能验。
 */
internal fun treePathLabel(treeDocId: String): String {
    val volumeId = treeDocId.substringBefore(':', "")
    val path = treeDocId.substringAfter(':', "")
    val volume = if (volumeId == "primary") "内部存储" else volumeId
    return (listOf(volume) + path.split('/').filter { it.isNotEmpty() }).joinToString(" / ")
}
