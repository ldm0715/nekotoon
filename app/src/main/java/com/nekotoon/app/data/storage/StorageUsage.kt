package com.nekotoon.app.data.storage

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 图片磁盘缓存的目录名（`cacheDir` 下）。
 *
 * ⚠️ **`AppContainer` 构造 `DiskCache` 时用的也是这个常量** —— 两边各写一遍
 * `"image_cache"` 的话，哪天改了一处，存储页就会开始统计一个不存在的目录，
 * 显示成 0 B 而不报错。
 */
internal const val IMAGE_CACHE_DIR_NAME = "image_cache"

/** 存储页里的分类。顺序就是显示顺序。 */
enum class StorageKind {
    /** 安装包本身。不可清，但用户看「App 占了多少」时它算一块。 */
    APK,

    /** Coil 的图片磁盘缓存。**全页唯一能一键清掉的东西。** */
    IMAGE_CACHE,

    /** 用户下载的整本作品。是用户内容，不是缓存 —— 见 `docs/changes/storage-management.md`。 */
    DOWNLOADS,

    /** Room 库（含 `-wal` / `-shm`）与 WorkManager 自带的库。 */
    DATABASE,

    /** 两个 DataStore 文件。 */
    SETTINGS,
    // ⚠️ 这里**没有**「错误日志」一档，是有意的：`filesDir/logs/` 有 20 条上限、
    // 每条 64KB 封顶，撑死几百 KB。单开一档的代价是它和 `StorageScreen.SEGMENT_ALPHAS`
    // 隐式耦合 —— 那个色阶是固定长度的，加第 6 档会撞出两个一模一样的透明度。
    // 日志的入口在「设置 → 关于 → 错误日志」。
}

data class StorageItem(val kind: StorageKind, val bytes: Long)

data class StorageUsage(val items: List<StorageItem>) {
    val total: Long get() = items.sumOf { it.bytes }

    fun bytesOf(kind: StorageKind): Long = items.firstOrNull { it.kind == kind }?.bytes ?: 0L
}

/**
 * 一条占比条该画多长。
 *
 * ⚠️ **`total` 为 0 时返回 `0f`**：全新安装时每一块都是空的，`0 / 0` 会得到 `NaN`，
 * 喂给 `LinearProgressIndicator` 直接崩。别把这句当成多余的防御删掉。
 *
 * 同时也夹住 `1f`：安装包那个数字来自 `PackageManager`，某些机型上会大于我们自己
 * 累加出来的总量（比如 split 安装），不夹的话进度条会画出边界。
 */
fun shareOf(bytes: Long, total: Long): Float =
    if (total <= 0L) 0f else (bytes.toDouble() / total).toFloat().coerceIn(0f, 1f)

/**
 * 百分比文案。和 [shareOf] 放在一起 —— 它们是同一件事的两半（算比例 / 显示比例），
 * 分开写迟早会出现「条子画的是 A、数字写的是 B」。
 *
 * 精度是**按段给**的，因为这一页的分布天然极端：已下载的作品常常占九成以上，
 * 另外几块只剩零点几个百分点。全用整数的话那几行会一律显示 **0%** ——
 * 那是**错的**，它们不是零，只是小于 1%。所以：
 *
 * | 占比 | 显示 |
 * |---|---|
 * | 0 | `0%` |
 * | 0 < x < 1% | `<1%` |
 * | 1% ≤ x < 10% | 一位小数，`3.4%` |
 * | ≥ 10% | 整数，`92%` |
 */
fun percentText(share: Float): String = when {
    share <= 0f -> "0%"
    share < 0.01f -> "<1%"
    share < 0.10f -> "%.1f%%".format(share * 100)
    else -> "%.0f%%".format(share * 100)
}

/**
 * 量一遍应用自己占了多少地方。
 *
 * ## 「应用数据」不含系统层面的东西
 *
 * 这里只统计**应用私有目录**里的四块 + 安装包，所以总量**不等于**系统设置里那个
 * 「应用」条目 —— 后者还含 odex / vdex / 系统缓存等应用看不到的部分。
 * 界面上要写清楚，否则用户拿两边的数字一对不上就会以为这里坏了。
 *
 * ## 必须在 IO 上跑
 *
 * 下载库里可能有上千个文件，`walkTopDown` 是实打实的系统调用。
 * 这个函数自己切 `Dispatchers.IO`，但**目录不存在 / 没权限都返回 0，不抛**
 * —— 存储页是只读的诊断页，某一类量不出来不该让整页报错。
 *
 * ## ⚠️ [downloadsBytes] 是个 lambda，不是 `context` 能算出来的东西
 *
 * 「已下载作品」现在可能在**应用私有目录**，也可能是**用户自选的 SAF 文件夹**，
 * 而且**迁移期间两边同时有数据**。所以它必须由 `DownloadLocation` 来算
 * （`measuredBytes()`：当前 + 迁移中的源，两边求和）。
 *
 * ⚠️ 这里**不要**改回 `File(context.filesDir, PrivateStore.DIR_NAME)` ——
 * 用户把下载位置改到别处之后，那一项会显示 **0 B**，而它通常占九成以上，
 * 用户会以为内容全丢了。
 */
suspend fun measureStorage(
    context: Context,
    downloadsBytes: suspend () -> Long,
): StorageUsage = withContext(Dispatchers.IO) {
    StorageUsage(
        listOf(
            StorageItem(StorageKind.APK, apkBytes(context)),
            StorageItem(
                StorageKind.IMAGE_CACHE,
                File(context.cacheDir, IMAGE_CACHE_DIR_NAME).sizeOnDisk(),
            ),
            StorageItem(
                StorageKind.DOWNLOADS,
                runCatching { downloadsBytes() }.getOrDefault(0L),
            ),
            // 整个 databases 目录，这样 `-wal` / `-shm` 和 WorkManager 自带的库都自动算进去，
            // 不用逐个文件名去拼 —— 少拼一个就会永远少算一块。
            //
            // ⚠️ 路径从 `applicationInfo.dataDir` 拼。**不能用
            // `context.getDir("databases", ...)`** —— 那个会在 `filesDir` 下**新建**一个
            // 同名目录，拿到的不是真正的库目录，还会凭空多出一个空目录来。
            StorageItem(
                StorageKind.DATABASE,
                File(context.applicationInfo.dataDir, "databases").sizeOnDisk(),
            ),
            StorageItem(
                StorageKind.SETTINGS,
                File(context.filesDir, "datastore").sizeOnDisk(),
            ),
        ),
    )
}

/**
 * 安装包大小。
 *
 * ⚠️ 要**连 split 一起算**：走 App Bundle 分发时 `sourceDir` 只是 base APK，
 * 其余几个 split（配置 / 密度 / 语言）不在里面。
 */
private fun apkBytes(context: Context): Long {
    val info = context.applicationInfo ?: return 0L
    val base = info.sourceDir ?: return 0L
    val splits = info.splitSourceDirs.orEmpty()
    return (listOf(base) + splits).sumOf { File(it).length() }
}

/** 递归求和。目录不存在、或者某个子项读不动（并发删除），都安静地算 0。 */
private fun File.sizeOnDisk(): Long {
    if (!isDirectory) return if (isFile) length() else 0L
    return runCatching {
        walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }.getOrDefault(0L)
}
