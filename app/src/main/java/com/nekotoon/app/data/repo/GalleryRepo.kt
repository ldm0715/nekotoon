package com.nekotoon.app.data.repo

import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.ContextCompat
import coil3.ImageLoader
import com.nekotoon.app.data.download.DownloadStore
import com.nekotoon.app.data.net.ImageHostMapper
import com.nekotoon.app.data.prefs.WorkMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.buffer
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale

/** 导出结果。[Failed.message] 是**给人看的一句人话**，不含异常类名与 HTTP 状态码。 */
sealed interface PageExport {
    data object Saved : PageExport

    /** 工作场合模式（马赛克 / 不出图）下不允许导出。 */
    data object BlockedByWorkMode : PageExport

    data class Failed(val message: String) : PageExport
}

/** 相册里的子目录：`Pictures/NekoToon`。 */
private const val GALLERY_DIR = "NekoToon"

/** 文件名里标题的最长长度。够放下一本书名，又不至于把整条路径撑爆。 */
private const val MAX_TITLE_CHARS = 40

private const val TAG = "NekoToon"

/**
 * 把**一页原图**写进系统相册。
 *
 * ## 和工作场合模式的关系（这条门禁只有这里有）
 *
 * 屏幕上糊着马赛克、甚至根本没发图片请求时，`ReaderPage` 里存的**仍然是原图 URL** ——
 * 马赛克只是喂给 Coil 之前降采样，没有改变数据本身。所以导出动作是工作场合模式的一个
 * **绕过点**，门禁必须显式写在这里。
 *
 * ⚠️ `WorkSafeGuardTest` **拦不住它**：那个测试扫的是 `AsyncImage` / `maskedTitle` /
 * `freeTextSuppressed` / `diskCacheKey` 四条约定，而导出走的是 `page.url` / `localModel`，
 * 一条都碰不到。形态与 `ShareItems.shareItems(title, aid, mode)` 一致 ——
 * 「将要落盘出去的东西」把模式当参数收进来，在产出的那一点判。
 *
 * ## 字节从哪来（三条源，按代价从低到高）
 *
 * 1. **本地页** —— `DownloadStore.copyPageTo` 一个方法同时盖住私有目录 `File` 与 SAF `Uri`
 * 2. **Coil 磁盘缓存** —— 用户长按的那张图正在屏幕上，几乎必然命中，省一次下载
 * 3. **网络兜底** —— 用 `downloadClient`（后台下载专用的**不限速** client；`imageClient`
 *    只有 4 个 permit，取图会把阅读器自己饿死）
 *
 * ⚠️ **一律取 `page.url`（原图）**，不用 `urlFor(highSpeed)` —— 高速模式下后者是 `lq` 低画质版，
 * 而「保存这一页」的意图是把这张图留下来。
 *
 * ⚠️ 不复用 `DownloadRepo.tryDownload`：它是 private，且写进 `{root}/{aid}/page_%05d.img`
 * 会污染下载目录的 `scan`（那本会被算成多了一页）。
 */
class GalleryRepo(
    /** **application context**。 */
    private val context: Context,
    private val store: () -> DownloadStore,
    private val imageLoader: ImageLoader,
    private val client: OkHttpClient,
) {

    suspend fun save(
        page: ReaderPage,
        title: String,
        aid: Long,
        mode: WorkMode,
        cacheKey: String? = null,
    ): PageExport =
        withContext(Dispatchers.IO) {
            if (!canExportToGallery(mode)) return@withContext PageExport.BlockedByWorkMode

            // API 26–28 写公共目录要权限。调用方会在进这里之前申请，这里只兜底
            // （用户在系统设置里撤销授权之后，这一句就是唯一的解释）。
            if (needsLegacyWritePermission(context)) {
                return@withContext PageExport.Failed("没有存储权限，无法保存")
            }

            val bytes = try {
                readPageBytes(page, cacheKey)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "导出：读取页图失败 aid=$aid page=${page.displayNumber}", e)
                return@withContext PageExport.Failed("读取图片失败")
            } ?: return@withContext PageExport.Failed("找不到这一页的图")

            val format = imageFormatOf(bytes)
            val name = galleryFileName(title, aid, page.displayNumber, format.extension)
            try {
                writeToGallery(name, format.mimeType, bytes)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "导出：写入相册失败 $name", e)
                return@withContext PageExport.Failed("写入相册失败")
            }
            PageExport.Saved
        }

    /** 三条源按代价从低到高试；全失败返回 `null`。 */
    private suspend fun readPageBytes(page: ReaderPage, cacheKey: String?): ByteArray? {
        page.localModel?.let { model ->
            // 本地副本可能已经被清掉（文件没了但页列表里还贴着 model），写不出字节就往下走
            if (model is java.io.File && model.isFile) return model.readBytes()
            val out = ByteArrayOutputStream()
            val written = runCatching { store().copyPageTo(model, out) }.getOrDefault(0L)
            if (written > 0L) return out.toByteArray()
        }

        readFromImageCache(cacheKey ?: ImageHostMapper.cacheKey(page.url))?.let { return it }

        return fetchBytes(page.url)
    }

    /**
     * 从 Coil 的磁盘缓存取原始字节。
     *
     * ⚠️ key 必须是 [ImageHostMapper.cacheKey] —— 它把域名与 `verify` 签名剔掉，
     * 直接用 URL 当 key 会每 6 小时作废一次（与下载器那条完全同源）。
     */
    private fun readFromImageCache(cacheKey: String): ByteArray? {
        val disk = imageLoader.diskCache ?: return null
        val snapshot = disk.openSnapshot(cacheKey) ?: return null
        // 复制必须在 snapshot 还开着的时候做：关掉之后这条缓存就可能被 LRU 淘汰
        return snapshot.use {
            runCatching {
                disk.fileSystem.source(it.data).buffer().use { src -> src.readByteArray() }
            }.getOrNull()
        }
    }

    private fun fetchBytes(url: String): ByteArray? {
        val request = Request.Builder().url(url).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            return response.body.byteStream().use { it.readBytes() }
        }
    }

    /**
     * 写进系统相册。两个版本分支：
     *
     * - **API 29+**：`MediaStore` + `RELATIVE_PATH`，**不需要任何权限**。失败必须删掉那条
     *   pending 记录，否则相册里留一张打不开的碎图。
     * - **API 26–28**：写公共 `Pictures/NekoToon/`，再让系统扫一次把它认进相册。失败删文件。
     */
    private fun writeToGallery(name: String, mimeType: String, bytes: ByteArray) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, mimeType)
                // ⚠️ 不能以 `/` 开头
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_PICTURES}/$GALLERY_DIR",
                )
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("MediaStore 拒绝 insert")
            try {
                resolver.openOutputStream(uri)?.use { it.write(bytes) }
                    ?: error("拿不到输出流")
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (e: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            }
            return
        }

        val dir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
            GALLERY_DIR,
        )
        if (!dir.exists() && !dir.mkdirs()) error("创建目录失败")
        val file = File(dir, name)
        try {
            file.outputStream().use { it.write(bytes) }
        } catch (e: Throwable) {
            runCatching { file.delete() }
            throw e
        }
        // 写公共目录不会自动进相册，得让系统扫一次
        MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf(mimeType), null)
    }
}

/**
 * 工作场合模式下**不允许**把原图导出到相册。
 *
 * 判据与 `freeTextSuppressed` 同形（非 `OFF` 档一律拦住），但刻意分开写：那条是「自由文本」，
 * 这条是「要落盘出去的原图」，两件事将来可能各自演化。
 */
internal fun canExportToGallery(mode: WorkMode): Boolean = mode == WorkMode.OFF

/** API 26–28 写公共目录要 `WRITE_EXTERNAL_STORAGE`；29+ 一次都不需要。 */
internal fun needsLegacyWritePermission(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
        ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.WRITE_EXTERNAL_STORAGE,
        ) != PackageManager.PERMISSION_GRANTED

/** 文件名里不能出现的字符（含控制字符）。 */
private val ILLEGAL_FILE_CHARS = Regex("""[/\\:*?"<>|\u0000-\u001F]""")

private val WHITESPACE_RUN = Regex("""\s+""")

/**
 * 相册里的文件名：`{标题}_{页号:03d}.{ext}`。
 *
 * 带标题是为了在相册里认得出是哪一本；页号补零是为了**同一本按顺序排在一起**。
 * 标题被洗过（非法字符换 `_`、空白折叠、截断 [MAX_TITLE_CHARS]），洗空了就回落 `NekoToon_{aid}`。
 *
 * 抽成纯函数是为了能单测 —— 中文标题、带 `/` 的标题、超长标题都得钉住。
 */
internal fun galleryFileName(title: String, aid: Long, pageNumber: Int, extension: String): String {
    val cleaned = title
        // ⚠️ 顺序不能反：**先折空白再洗非法字符**。反过来的话换行会先被换成 `_`，
        // 书名里带一个换行就多出一个下划线（`黑白的 \n\n 本子` → `黑白的 __ 本子`）。
        .replace(WHITESPACE_RUN, " ")
        .replace(ILLEGAL_FILE_CHARS, "_")
        .trim()
        .take(MAX_TITLE_CHARS)
        .trim()
        // 以 `.` 结尾的名字在部分相册 / 文件管理器里会被当成隐藏文件或截断
        .trimEnd('.')
        .ifBlank { "NekoToon_$aid" }
    return String.format(Locale.ROOT, "%s_%03d.%s", cleaned, pageNumber, extension)
}

/** 页图的真实格式。`extension` 与 `mimeType` 必须成对改，见 [imageFormatOf]。 */
internal enum class ImageFormat(val extension: String, val mimeType: String) {
    JPEG("jpg", "image/jpeg"),
    PNG("png", "image/png"),
    GIF("gif", "image/gif"),
    WEBP("webp", "image/webp"),
}

/**
 * 按**字节**判格式。
 *
 * ⚠️ 不能拿 URL 的扩展名当答案 —— 站点的图片路径（`/data/t/3370/28/17666028909263.gif`
 * 这类）常常没有扩展名或带 `.w1280` 这种尺寸后缀；扩展名猜错，相册里那张图**打不开**。
 *
 * 认不出来的一律按 JPEG：站点绝大多数页图就是 JPEG。
 */
internal fun imageFormatOf(bytes: ByteArray): ImageFormat = when {
    bytes.startsWithAt(0, 0xFF, 0xD8, 0xFF) -> ImageFormat.JPEG
    bytes.startsWithAt(0, 0x89, 0x50, 0x4E, 0x47) -> ImageFormat.PNG
    bytes.startsWithAt(0, 0x47, 0x49, 0x46, 0x38) -> ImageFormat.GIF
    // RIFF....WEBP：前 4 字节 RIFF，第 8 字节起是格式名
    bytes.startsWithAt(0, 0x52, 0x49, 0x46, 0x46) &&
        bytes.startsWithAt(8, 0x57, 0x45, 0x42, 0x50) -> ImageFormat.WEBP

    else -> ImageFormat.JPEG
}

/** 头几个字节是否等于 [prefix]。越界一律 false。 */
private fun ByteArray.startsWithAt(offset: Int, vararg prefix: Int): Boolean {
    if (size < offset + prefix.size) return false
    return prefix.indices.all { this[offset + it] == prefix[it].toByte() }
}
