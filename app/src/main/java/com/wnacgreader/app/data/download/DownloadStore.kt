package com.wnacgreader.app.data.download

import java.io.OutputStream
import java.util.Locale

/**
 * 下载内容存哪儿。
 *
 * ## 为什么只有两个原语
 *
 * SAF 的目录列举**一次就是一个 IPC**。把「有几页 / 多少字节 / 某一页在不在 / 某一页的
 * model」拆成四个方法，在两边的实现里就是四倍的系统调用 —— 私有目录那边是四次
 * `stat`，SAF 那边是四次 ContentProvider 往返。
 *
 * 所以接口压到两个原语：
 *
 * ```
 * scan(aid)           → 一次列出目录，其余全部由 AlbumScan 派生
 * openSink(aid, i)    → 一次写一页，`.part` → 改名的纪律封在实现里
 * ```
 *
 * ## 为什么全 `suspend`
 *
 * 「必须待在 IO 上」这件事写在签名里，而不是写在注释里 —— SAF 的每一个调用都是
 * ContentProvider IPC，落在主线程上就是 ANR。实现方各自 `withContext(Dispatchers.IO)`。
 *
 * ⚠️ **加 `suspend` 会引入一个新坑**：调用点里 `runCatching { … }.getOrNull()` 会把
 * 协程取消抛出的 `CancellationException` 一起吞掉。见 `ReaderViewModel.load()` 的注释。
 */
interface DownloadStore {

    /** 给人看的短描述，**不是路径** —— 私有目录的绝对路径对用户没有意义。 */
    val label: String

    /**
     * 列一次这本来在磁盘上的全部内容。
     *
     * ⚠️ 结果是**快照**。拿到之后目录可能被迁移 / 用户删除改动，要新状态就重新 [scan]。
     */
    suspend fun scan(aid: Long): AlbumScan

    /** 确保 `{root}/{aid}` 存在。不存在就建。 */
    suspend fun ensureAlbum(aid: Long)

    /** 覆写 `meta.json`。[json] 由调用方编码（`DownloadRepo` 才知道 `DownloadMeta` 长什么样）。 */
    suspend fun writeMeta(aid: Long, json: String)

    /**
     * 打开第 [index] 页的写入流。
     *
     * 返回 `null` = 连临时文件都建不出来（父目录建不了、文件夹被拔掉了）。
     * 返回的 [PageSink] 负责「先写临时文件、再原子改名」这件事 ——
     * ⚠️ **调用方不要自己关 [PageSink.output]**，关流和改名都由 [PageSink.commit] /
     * [PageSink.abort] 负责。SAF 下改名必须在流关掉之后才动得了；私有目录下
     * 「写一半就改名」会留下一个看起来下好了的半截文件。
     */
    suspend fun openSink(aid: Long, index: Int): PageSink?

    /**
     * 打开第 [index] 页的写入流，**直接写最终文件名** —— 不建临时文件、不改名。
     *
     * ## ⚠️ 只给迁移用，而且调用方必须自带尺寸复核
     *
     * 前提是写完会有人**逐页比对尺寸**（`targetMatchesSource`）：写坏的页尺寸必然对不上
     * → 复核不过 → **不删源** → 下次重拷。有了这条，改名的原子性就是冗余的。
     *
     * **下载那条路不能用它。** 那里没有第二个信息源 —— 半截的 `page_00000.img`
     * 尺寸大于 0，会被 `scanOf` 当成「已下好的页」永远留着，`isComplete` 还会因此为真，
     * 用户看到的就是一张永久损坏的图。所以 [openSink] 的 `.part` → 改名不能省。
     *
     * ## 为什么值得单开一条路（2026-09-20 实测）
     *
     * 在 `/sdcard` 上写一个 250KB 文件，纯 FUSE 只要 **16ms**；而走「改名」那套要
     * **183ms/页**。拆开看：
     *
     * | 步骤 | 耗时 | 只因为原子性才存在？ |
     * |---|---|---|
     * | `renameDocument` | **65ms** | ✅ provider 要为改名重印一次 MediaStore |
     * | `createDocument` | 40ms | 两条路都要 |
     * | 「查同名」 | **28ms** | ✅ 且随页数增长（O(N²)） |
     * | 拷字节 | 29ms | 两条路都要 |
     * | `openOutputStream` | 11ms | 两条路都要 |
     * | 「查落到的名字」 | **7ms** | ✅ |
     * | `close` | 3ms | 两条路都要 |
     *
     * **100ms/页 = 55% 是纯为原子性付的**，344 页就是 34 秒。直写之后每页约 83ms。
     *
     * ## 中断的后果不一样，这是接受的代价
     *
     * 进程在写一半时被杀：`.part` 那条路留下的是一个**不会被当成页**的临时文件；
     * 这条路会在目标里留下一个**半截的 `page_%05d.img`**。安全性靠两条保证：
     * ① 迁移成功之前 `store` 一直指向**源**，所以这个半截文件不会被阅读器读到；
     * ② 复核不过就不会切换位置（见 `DownloadMigrationWorker`）。
     * 唯一的可见影响是：迁移被打断时，用文件管理器翻目标文件夹会看到一张坏图。
     */
    suspend fun openDirectSink(aid: Long, index: Int): PageSink?

    /** 删一页。[model] 来自同一次 [scan]，传进来省一次目录查询。 */
    suspend fun deletePage(aid: Long, index: Int, model: Any?)

    /** 删掉 [AlbumScan.junk] 里的全部残留。⚠️ **不碰**任何非我们命名的文件。 */
    suspend fun cleanPartials(aid: Long)

    /** 删整本（含目录）。**不可逆**。 */
    suspend fun deleteAlbum(aid: Long)

    /** 把一页的内容写进 [out]，返回写入的字节数。迁移用。 */
    suspend fun copyPageTo(model: Any?, out: OutputStream): Long

    /**
     * 磁盘上真实存在的本子 —— 根目录下**目录名是纯数字**的那些。
     *
     * ⚠️ **不看 DB。** 磁盘才是唯一事实来源：DB 和文件不同步时表会撒谎，文件不会。
     * 所以 DB 里没有记录的孤儿目录照样会被迁移。
     */
    suspend fun albumIds(): List<Long>

    /** 根目录下**不属于本应用**的条目名。迁移前拿它给目标目录做体检，空集才允许迁进去。 */
    suspend fun foreignRootEntries(): List<String>

    /**
     * 源头搬空之后把根目录本身删掉。
     *
     * ⚠️ **只有 `PrivateStore` 会真删**（`filesDir/downloads` 是我们自己建的）。
     * tree 实现是 no-op —— 用户选的目录不归我们删，哪怕它已经空了。
     */
    suspend fun deleteRootIfEmpty() = Unit

    /** 全部字节数。两个实现都不用另写一遍。 */
    suspend fun totalBytes(): Long = albumIds().sumOf { scan(it).bytes }
}

/**
 * 正在写的这一页。
 *
 * [output] 只在 [commit] / [abort] 之前有效。两者**幂等**，可以重复调用。
 */
interface PageSink {
    val output: OutputStream

    /** 落盘：关流 → 把临时文件变成最终的 `page_%05d.img`。`true` = 确实落到了那个名字上。 */
    suspend fun commit(): Boolean

    /** 放弃：关流 + 删掉临时文件。 */
    suspend fun abort()
}

/** 目录里的一条原始记录。两个 store 各把自家的列举结果映射成它，之后走同一套判定。 */
internal data class RawEntry(val name: String, val size: Long)

/**
 * 一次目录列举的**完整**结果。
 *
 * 「有几页 / 多少字节 / 哪些页能读 / meta 是什么 / 有哪些垃圾」全部由它派生，
 * 所以调用方拿一次 [DownloadStore.scan] 就等于拿全了这一本的磁盘状态。
 */
data class AlbumScan(
    /**
     * 下标 → 喂给 Coil 的 model。私有目录是 `java.io.File`，SAF 是 `android.net.Uri`。
     *
     * ⚠️ 值类型是 `Any` 而不是泛型：Coil 的 model 本来就是 `Any`，中间再套一层映射
     * 只会让 `DownloadRepo` 跟着变成泛型类，换不来任何东西。
     */
    val pages: Map<Int, Any>,
    /** 下标 → 字节数。键集与 [pages] 相同；值可能是 [SIZE_UNKNOWN]。 */
    val sizes: Map<Int, Long>,
    /** `meta.json` 的**原始文本**。不解码 —— 解码是 `DownloadRepo` 的事。 */
    val metaJson: String?,
    /** 属于我们命名规则、但不是合法页文件的残留（半截的 `.part`、被静默改名的 ` (1)`）。 */
    val junk: List<String>,
) {
    val pageCount: Int get() = pages.size
    val bytes: Long get() = sizes.values.sum()

    /** 空壳目录：没有 meta、也没有任何一页。 */
    val isEmpty: Boolean get() = metaJson == null && pageCount == 0

    companion object {
        val EMPTY = AlbumScan(emptyMap(), emptyMap(), null, emptyList())
    }
}

// ---------------- 纯函数：两个 store 共用，且不碰设备就能测 ----------------

internal const val PAGE_PREFIX = "page_"
internal const val PAGE_SUFFIX = ".img"
internal const val PART_SUFFIX = ".part"
internal const val META_NAME = "meta.json"

/**
 * provider 没给大小。
 *
 * `COLUMN_SIZE` 在契约上是允许为 null 的（云盘类 provider 会给空）。
 * `ExternalStorageProvider` 永远给真实 `file.length()`，所以正常路径碰不到它，
 * 但判定逻辑必须有个确定的说法 —— 见 [scanOf]。
 */
internal const val SIZE_UNKNOWN = -1L

/**
 * `page_%05d` —— **数组下标**，固定 5 位十进制。
 *
 * ⚠️ 页号位数不固定（`0001.webp` vs `001.webp`），**绝不能**从 URL 里抠；
 * 固定宽度还让字典序等于下标序，肉眼排查时不会乱。
 *
 * `Locale.ROOT` 是必须的：默认 Locale 在阿拉伯语 / 波斯语环境下 `%d` 可能产出
 * 非 ASCII 数字，文件名会和判定函数对不上。
 */
internal fun pageName(index: Int): String =
    String.format(Locale.ROOT, "%s%05d%s", PAGE_PREFIX, index, PAGE_SUFFIX)

/** 临时文件。先写它再改名 —— 中断时不会留下一个「看起来下好了」的半截文件。 */
internal fun partName(index: Int): String =
    String.format(Locale.ROOT, "%s%05d%s", PAGE_PREFIX, index, PART_SUFFIX)

/**
 * 文件名 → 下标。不是合法页名就返回 `null`。
 *
 * ⚠️ **最后那次反查（`pageName(index) == name`）不能省。**
 * SAF 的 `renameDocument` 在目标名已存在时会**静默**改名成 `page_00000 (1).img`
 * （AOSP `FileSystemProvider` 用 `FileUtils.buildUniqueFile`，见 `TreeStore` 的说明）。
 * 那种文件要是被算成「已下好的页」，表现是**这一页永远显示不了、还反复重下**。
 * 反查一次让所有 ` (n)` 变体、以及 `page_00.img` 这种宽度不对的一律落空。
 */
internal fun indexOfPage(name: String): Int? {
    if (!name.startsWith(PAGE_PREFIX) || !name.endsWith(PAGE_SUFFIX)) return null
    val digits = name.substring(PAGE_PREFIX.length, name.length - PAGE_SUFFIX.length)
    val index = digits.toIntOrNull() ?: return null
    return index.takeIf { it >= 0 && pageName(it) == name }
}

/**
 * 我们自己的垃圾（可以删）。
 *
 * ⚠️ **定义必须收窄到这里，不能写成「`page_` 开头但不是合法页名」。**
 * 用户自选的下载文件夹里有可能会有一个叫 `page_mine.img` 的文件 ——
 * 那是**别人的文件**，`cleanPartials` 把它删掉就是本方案唯一会真正伤到用户数据的坏法。
 * 收窄之后 `page_mine.img` 既不进 `pages` 也不进 `junk`，原样不动。
 *
 * 只认这三种形态：
 *
 * | 形态 | 来源 |
 * |---|---|
 * | `page_%05d.part` | 正常写入中的临时文件，中断后残留 |
 * | `page_%05d (n).part` | `createDocument` 撞名，`buildUniqueFile` 在**扩展名前**插 ` (n)` |
 * | `page_%05d (n).img` | `renameDocument` 撞名，同上 |
 *
 * ⚠️ 注意 ` (n)` 在**扩展名之前** —— 所以是 `page_00000 (1).part`，
 * **不是** `page_00000.part (1)`。写成 `endsWith(".part")` 会漏掉它，
 * 于是 `(1) (2) (3).part` 一直攒、谁也清不掉。
 */
private val OUR_JUNK = Regex("""^page_\d{5}( \(\d+\))?\.(img|part)$""")

internal fun isOurJunk(name: String): Boolean = OUR_JUNK.matches(name) && indexOfPage(name) == null

/**
 * 把「目录里有什么」压成 [AlbumScan]。**这是那三条判定的唯一实现**，两个 store 共用：
 *
 * 1. 只有 `page_%05d.img` 且**反查得回下标**的才算页（挡掉 ` (1)` 这种）
 * 2. `size == 0` 不算已下好（同私有目录那条 `length() > 0`，`DownloadRepoTest` 钉着它）
 * 3. [isOurJunk] 的收进 `junk`，其余（`meta.json`、`.nomedia`、用户的文件）一律忽略
 *
 * ⚠️ **size 未知（[SIZE_UNKNOWN]）按「已下好」算。** 我们没有第二个信息源，而
 * `.part` → 改名的纪律保证了 `.img` 只会是完整的。私有目录那边 `length()` 永远有值，
 * 走不到这一支；只有 provider 不给 SIZE 时才会用到，那时宁可当它有、也别整本重下。
 *
 * ⚠️ [modelFor] 只在判定通过之后才被调用 —— 免得为一个垃圾文件白白建一个 Uri。
 */
internal fun scanOf(
    entries: List<RawEntry>,
    metaJson: String?,
    modelFor: (name: String) -> Any,
): AlbumScan {
    val pages = LinkedHashMap<Int, Any>()
    val sizes = LinkedHashMap<Int, Long>()
    val junk = mutableListOf<String>()

    for (entry in entries) {
        val index = indexOfPage(entry.name)
        if (index != null) {
            if (entry.size != 0L) {
                pages[index] = modelFor(entry.name)
                sizes[index] = entry.size
            }
        } else if (isOurJunk(entry.name)) {
            junk += entry.name
        }
    }
    return AlbumScan(pages, sizes, metaJson, junk)
}

/**
 * 迁移要拷哪些页。
 *
 * - 目标没有 → 拷
 * - 两边都知道尺寸且一致 → 跳过（**续跑就靠这一条**，不用状态表）
 * - 尺寸对不上（目标里是上次中断留下的半成品）→ 拷，调用方拷之前先把旧的删掉
 * - 有一边尺寸未知 → 拷（**保守**：没有办法证明它是好的，就重来一遍）
 */
internal fun pagesToCopy(src: AlbumScan, dst: AlbumScan): List<Int> = src.pages.keys.filter { index ->
    val srcSize = src.sizes[index] ?: return@filter true
    val dstSize = dst.sizes[index] ?: return@filter true
    if (srcSize == SIZE_UNKNOWN || dstSize == SIZE_UNKNOWN) true else srcSize != dstSize
}

/**
 * 目标是否已经**等于**源 —— 迁移「可以删源了」的唯一门槛。
 *
 * ⚠️ 是**相等**，不是「源 ⊆ 目标」。目标多出一页同样是失败信号（说明那个 `{aid}`
 * 目录被别的东西污染过），只查「源里每一页都在」会放过它。
 *
 * ⚠️ **`meta.json` 必须一起比。** 页都在、meta 丢了的话，尺寸复核发现不了任何问题，
 * 但 `isComplete` / `localPagesOrNull` 会全部失效 —— 表现是「文件明明都在，阅读器却当没下过」。
 *
 * 尺寸未知的页按「不比」处理（[SIZE_UNKNOWN]），理由同 [pagesToCopy]。
 */
internal fun targetMatchesSource(src: AlbumScan, dst: AlbumScan): Boolean {
    if (src.metaJson != dst.metaJson) return false
    if (src.pages.keys != dst.pages.keys) return false
    if (dst.junk.isNotEmpty()) return false
    return src.sizes.all { (index, size) ->
        val other = dst.sizes[index] ?: return@all false
        size == SIZE_UNKNOWN || other == SIZE_UNKNOWN || size == other
    }
}
