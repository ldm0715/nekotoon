package com.wnacgreader.app.data.download

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.util.Log
import com.wnacgreader.app.data.prefs.SettingsStore
import java.io.File

/**
 * 「下载内容存哪儿」的唯一权威。
 *
 * ## 为什么 `store` 是个 lambda 而不是一个常量
 *
 * 用户在设置页改完目录、迁移跑完之后，`DownloadRepo` / `DownloadWorker` **不重启也得
 * 换过去**。所以 `AppContainer` 注入的是 `{ location.store }`，每次现取一次。
 *
 * ## 为什么要在容器构造时同步读一次
 *
 * 和 `cacheLimitMb` 完全同一条理由：这个值**必须在使用之前就确定**。异步读的话，
 * 冷启动的头几十毫秒里下载会落到错误的 store 上 —— 数据分两处，而且存储页的数字会撒谎。
 * 读的同样是一个几 KB 的 protobuf，只读一次，而且发生在 `JankMonitor.start()` 之前。
 *
 * ## 崩溃恢复的不变量
 *
 * ```
 * I1：pending != null  ⟹  store 指向的是 pending.from，不是 pending.to
 * I2：store 的切换只发生在迁移收尾，且必须在 clearPendingMigration() 之后
 * I3：迁移是幂等的 —— 任何一步重跑，结果与只跑一次相同
 * ```
 *
 * ⚠️ **I1 有一个短暂的破口**：收尾是 `setDownloadTreeUri(to)` → `clearPendingMigration()`
 * 两步，在两步之间崩溃的话，重启时 `pending` 还在、但 `treeUri` 已经是 `to` 了。
 * 所以**迁移必须从 [pendingMigration] 重算源和目标，不能读 [store]** ——
 * 那时源已经空了，循环体一次都不执行，把收尾再跑一遍即可。
 *
 * 完整的状态机（含五个崩溃点各自的期望行为）见 `docs/changes/download-location-saf.md`。
 */
class DownloadLocation(
    private val context: Context,
    /** 私有目录那一档的根（`filesDir/downloads`）。 */
    privateRoot: File,
) {

    private val resolver: ContentResolver get() = context.contentResolver

    /** 私有目录那一档**常驻** —— 任何一次迁移总有一头是它。 */
    val privateDirectory: DownloadStore = PrivateStore(privateRoot)

    @Volatile
    private var activeStore: DownloadStore = privateDirectory

    @Volatile
    private var pending: SettingsStore.PendingMigration? = null

    /** ⚠️ 只应该被 `AppContainer` 注入成 lambda 用：`store = { location.store }`。 */
    val store: DownloadStore get() = activeStore

    val pendingMigration: SettingsStore.PendingMigration? get() = pending

    val label: String get() = activeStore.label

    /** 当前生效的 SAF 目录 uri；`null` = 私有目录。 */
    val treeUri: String? get() = (activeStore as? TreeStore)?.treeUri?.toString()

    /**
     * 构造期同步灌一次，之后由 `AppContainer` 里那条 Flow 订阅持续更新。
     *
     * ⚠️ 这里必须**校验 grant 还在**：`download_tree_uri` 会跟着 Auto Backup 走到新机，
     * 而 SAF 的授权是按设备的 —— 新机上会读到一个「有路径、没权限」的 uri。
     * 不校验的话用户看到的是「下载全失败」却不知道为什么。校验不过就回落私有目录，
     * 由设置页把原因写出来（见 [lastFallbackReason]）。
     */
    fun seed(state: SettingsStore.DownloadLocationState) {
        pending = state.migration

        val uri = state.treeUri
        // ⚠️ **没变就直接返回，别重建 store。**
        // 这个方法是挂在 `dataStore.data` 上的，而那条流在**任何**设置被改动时都会推一次
        // （改个主题、改个线路都会）。每次都重建 `TreeStore` 的话，它那个
        // `aid → docId` 缓存就被清空了 —— 下一次下载要重新列一遍根目录，
        // 表现是「改完设置后第一本下得特别慢」。
        if (uri == treeUri) return

        fallbackReason = null
        if (uri == null) {
            activeStore = privateDirectory
            return
        }
        if (!hasPersistedAccess(uri)) {
            Log.w(TAG, "下载目录的授权已失效，回落应用私有目录：$uri")
            fallbackReason = "原来选的文件夹已不可用（授权失效或已删除），已回到应用私有目录"
            activeStore = privateDirectory
            return
        }
        activeStore = TreeStore(resolver, Uri.parse(uri))
    }

    /** 非空 = 因为目录不可用回落到了私有目录，界面上要说明原因。 */
    @Volatile
    var fallbackReason: String? = null
        private set

    /** Flow 后续的每一次推送。 */
    fun accept(state: SettingsStore.DownloadLocationState) = seed(state)

    /**
     * 按 uri 造一个 store（迁移的两侧都用它）。
     *
     * ⚠️ **不是**看 [store] —— 见类 KDoc 里 I1 的那个破口。
     */
    fun storeFor(treeUri: String?): DownloadStore =
        if (treeUri == null) privateDirectory else TreeStore(resolver, Uri.parse(treeUri))

    /**
     * 迁移期间**源和目标都要算**。
     *
     * ⚠️ 只报一侧就是撒谎：切到 SAF 之后还在扫 `filesDir` 的话，存储页那一项会显示 0 B ——
     * 而「已下载作品」通常占九成以上，用户会以为内容全丢了。
     */
    suspend fun measuredBytes(): Long {
        val stores = buildList {
            add(activeStore)
            pending?.let { add(storeFor(it.fromTreeUri)) }
        }.distinct()
        return stores.sumOf { it.totalBytes() }
    }

    /** 迁移中 = 源和目标都要算，界面据此多写一句。 */
    val spansTwoLocations: Boolean get() = pending != null

    /**
     * 授权还在不在。
     *
     * ⚠️ 拿不到「到底授了哪些位」（`ActivityResultContracts.OpenDocumentTree` 的
     * `parseResult` 只回 `Uri`，把 Intent 的 flags 丢了），所以这里只查**写**权限 ——
     * 要往这个目录里写几百个文件，没有写权限整件事就不成立。
     */
    private fun hasPersistedAccess(uri: String): Boolean = runCatching {
        val target = Uri.parse(uri)
        context.contentResolver.persistedUriPermissions.any { it.uri == target && it.isWritePermission }
    }.getOrDefault(false)

    companion object {
        private const val TAG = "DownloadLocation"
    }
}
