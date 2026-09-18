package com.wnacgreader.app.di

import android.content.Context
import android.util.Log
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.wnacgreader.app.data.api.WnacgService
import com.wnacgreader.app.data.db.LibraryDatabase
import com.wnacgreader.app.data.download.DownloadScheduler
import com.wnacgreader.app.data.net.DohDns
import com.wnacgreader.app.data.net.HttpClients
import com.wnacgreader.app.data.net.ImageDomainProbe
import com.wnacgreader.app.data.net.LineManager
import com.wnacgreader.app.data.prefs.LockStore
import com.wnacgreader.app.data.prefs.SettingsStore
import com.wnacgreader.app.data.repo.BrowseRepo
import com.wnacgreader.app.data.repo.DetailRepo
import com.wnacgreader.app.data.repo.DownloadRepo
import com.wnacgreader.app.data.repo.LibraryRepo
import com.wnacgreader.app.data.repo.ReaderRepo
import androidx.room.Room
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okio.Path.Companion.toPath
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/**
 * 手写依赖容器（**不用 Hilt**）。
 *
 * 理由见实现计划：Hilt 需要 KSP 注解处理，会显著增加首次 CLI 构建的失败面；
 * 本项目界面数量有限，一个容器足够。后续需要时再迁移，成本低。
 */
class AppContainer(context: Context) {

    /** 应用级 Context。下载要拿它去 `WorkManager.getInstance(...)`，暴露出来避免到处强转。 */
    val appContext: Context = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * **不随 ViewModel 一起死**的作用域，给「VM 已经销毁但这次写入必须落盘」的场景用 ——
     * 目前只有阅读器的最后一次进度保存（`viewModelScope` 在 `onCleared` 时已经被取消）。
     */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val json: Json = Json {
        // 服务端字段会随版本增减，不能让一个陌生字段把整个响应打挂
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = false
    }

    val settings = SettingsStore(appContext, json)

    /**
     * 启动密码。**和 [settings] 是两个独立的 DataStore 文件** ——
     * 这样备份排除规则才能只排它一个，理由见 `LockStore` 的类注释。
     */
    val lockStore = LockStore(appContext, json)

    /**
     * 引导客户端用**系统 DNS**，[dohDns] 挂在它下游。
     * 反过来的话，解析 DoH 端点自身又要走 DoH —— 死循环。
     */
    private val bootstrapClient: OkHttpClient = HttpClients.bootstrap()

    val dohDns = DohDns(bootstrapClient)

    val apiClient: OkHttpClient = HttpClients.api(dohDns, debugLogging = true)

    val imageClient: OkHttpClient = HttpClients.image(dohDns, debugLogging = true)

    /**
     * Coil 走**同一个** [imageClient]，复用 DoH 与限速逻辑。
     *
     * 缓存上限是**故意设的**：阅读器要跑 495 页的长图，默认内存缓存会 OOM。
     *
     * 声明在 [downloadRepo] 之前，是因为下载那条路径要查这个缓存
     * （在线读过的页不该再下一遍）—— 顺序调过来就不用靠 lambda 做前向引用了。
     */
    val imageLoader: ImageLoader = ImageLoader.Builder(appContext)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { imageClient })) }
        .memoryCache {
            MemoryCache.Builder()
                .maxSizePercent(appContext, MEMORY_CACHE_FRACTION)
                .build()
        }
        .diskCache {
            DiskCache.Builder()
                .directory(appContext.cacheDir.resolve("image_cache").absolutePath.toPath())
                .maxSizeBytes(DISK_CACHE_BYTES)
                .build()
        }
        // ⚠️ **三个执行上下文都必须从主线程挪开。**
        //
        // Coil 的默认值是 `Dispatchers.Main.immediate`（反编译 3.5.0 的
        // `ImageLoader$Builder.build$lambda$0` 确认过，返回的是 `MainCoroutineDispatcher`）。
        // 对普通列表页无所谓 —— 一屏一两张图。但**阅读器一屏就是三四张、滚动还带
        // 预取，翻页时同时有若干请求在飞**，于是「只要下一张图在加载，主线程就一直
        // 被图片这条链路占着」，表现就是图在加载的时候滑不动、图一好就顺了。
        //
        // 三个各管一段，职责别搞混：
        // - interceptor：请求编排 + 我们的 `ThrottleInterceptor`（**里面是阻塞的
        //   `Semaphore.acquire()`**，放主线程上就是直接卡住）
        // - fetcher：网络下载
        // - decoder：位图解码
        .interceptorCoroutineContext(Dispatchers.Default)
        .fetcherCoroutineContext(Dispatchers.IO)
        .decoderCoroutineContext(Dispatchers.Default)
        .crossfade(true)
        .build()

    /**
     * 后台下载专用。**刻意不复用 [imageClient]** ——
     * 后者的信号量只有 4 个 permit，后台下载会长期占满，阅读器每翻一页都要
     * 排在若干个 60s 超时的下载后面。
     */
    val downloadClient: OkHttpClient = HttpClients.download(dohDns)

    /** 探测专用：无限速、不复用连接。见 `HttpClients.probe` 的说明。 */
    private val probeClient: OkHttpClient = HttpClients.probe(dohDns)

    private val retrofit: Retrofit = Retrofit.Builder()
        // 真实 URL 全部由 @Url 提供，这里只是个占位 —— 线路切换才能只换 URL 不换实例
        .baseUrl("https://localhost/")
        .client(apiClient)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()

    val service: WnacgService = retrofit.create(WnacgService::class.java)

    // ⚠️ 类型必须显式标注：lambda 里引用了下面的 browseRepo，而 browseRepo 又要 lineManager，
    // 让编译器去推断就成了循环。
    val lineManager: LineManager = LineManager(
        client = probeClient,
        json = json,
        settings = settings,
        // 这个 lambda 只在用户点「测速」时才执行，那时容器早就构造完了 —— 不是循环依赖
        imgProbe = ImageDomainProbe(probeClient, settings) { browseRepo.firstCoverSample() },
    )

    val browseRepo = BrowseRepo(service, lineManager)
    val detailRepo = DetailRepo(service, lineManager)
    val readerRepo = ReaderRepo(service, lineManager)

    /** 书架数据库。升版本要写 `Migration`，**不要 `fallbackToDestructiveMigration()`**。 */
    private val database: LibraryDatabase = Room
        .databaseBuilder(appContext, LibraryDatabase::class.java, LibraryDatabase.NAME)
        .addMigrations(
            LibraryDatabase.MIGRATION_1_2,
            LibraryDatabase.MIGRATION_2_3,
            LibraryDatabase.MIGRATION_3_4,
        )
        .build()

    val libraryRepo = LibraryRepo(database.libraryDao())

    val downloadRepo = DownloadRepo(
        dao = database.downloadDao(),
        // 用下载专用 client：**不能复用 imageClient**，它的 permit 会被
        // 后台下载长期占满，阅读器每翻一页都要排在 60s 超时的下载后面。
        client = downloadClient,
        json = json,
        filesDir = appContext.filesDir,
        // 在线读过的页已经在 Coil 的磁盘缓存里 —— 直接复制过来，一个请求都不发。
        // 官方 `doPage` 同样先 `getCachePathAsync(imgCacheKey(url))` 再决定下不下。
        copyFromImageCache = { key, dest ->
            val disk = imageLoader.diskCache
            val snapshot = disk?.openSnapshot(key)
            if (disk == null || snapshot == null) {
                0L
            } else {
                // 复制必须在 snapshot 还开着的时候做：关掉之后这条缓存就可能被 LRU 淘汰
                snapshot.use {
                    runCatching {
                        disk.fileSystem.copy(it.data, dest.absolutePath.toPath())
                        dest.length()
                    }.getOrDefault(0L)
                }
            }
        },
    )

    init {
        // 把用户在设置里改过的 DoH 端点灌回去；没改过就保持默认
        scope.launch {
            runCatching { settings.dohEndpoints.first() }
                .getOrNull()
                ?.takeIf { it.isNotEmpty() }
                ?.let { dohDns.updateEndpoints(it) }
        }
        // 冷启动先把持久化的线路 / 图片域名恢复出来。**不在这里探测** ——
        // 探测会打 7 个请求，让它由设置页和需要它的地方显式触发。
        scope.launch { runCatching { lineManager.bootstrapIfNeeded() } }
    }

    /**
     * 冷启动恢复下载队列。把残留的 `RUNNING` 收回 `QUEUED`，再补满并发位。
     *
     * ⚠️ **必须由 `App.onCreate` 在 `initWorkManager()` 之后调用，不能塞进 `init{}`。**
     * manifest 里移除了 `androidx.startup` 的 `WorkManagerInitializer`，
     * 构造容器时 WorkManager 还没初始化，[DownloadScheduler.pump] 里的
     * `WorkManager.getInstance(...)` 会抛 `IllegalStateException`。
     *
     * ⚠️ 两步必须**在同一个 `launch` 里顺序执行**：`requeueUnfinished` 写的是 DB，
     * `pump` 读的也是 DB，拆成两条协程的话 pump 可能读到改之前的状态 ——
     * 于是「上次被杀时正在下」的那几本永远没人给它们入队。
     *
     * 进程被杀时 WorkManager 那边的任务**仍然存在**，会在条件满足时重跑，
     * 所以 UI 上写「排队中」才对（这也是 `requeueUnfinished` 的理由）。
     */
    fun bootstrapDownloads() {
        scope.launch {
            runCatching { database.downloadDao().requeueUnfinished(System.currentTimeMillis()) }
            runCatching { DownloadScheduler.pump(appContext, downloadRepo) }
        }
    }

    private companion object {
        const val MEMORY_CACHE_FRACTION = 0.25
        const val DISK_CACHE_BYTES = 256L * 1024 * 1024
        const val TAG = "AppContainer"
    }
}
