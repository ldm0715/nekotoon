package com.nekotoon.app.di

import android.content.Context
import android.os.Build
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.nekotoon.app.data.api.WnacgService
import com.nekotoon.app.data.db.LibraryDatabase
import com.nekotoon.app.data.download.DownloadLocation
import com.nekotoon.app.data.download.DownloadMigrationWorker
import com.nekotoon.app.data.download.DownloadNotifier
import com.nekotoon.app.data.download.DownloadScheduler
import com.nekotoon.app.data.download.PrivateStore
import com.nekotoon.app.data.log.ErrorLog
import com.nekotoon.app.data.net.ApiSigner
import com.nekotoon.app.data.net.ApiSigningInterceptor
import com.nekotoon.app.data.net.CnDirectImageInterceptor
import com.nekotoon.app.data.net.CnDirectManager
import com.nekotoon.app.data.net.DohDns
import com.nekotoon.app.data.net.HttpClients
import com.nekotoon.app.data.net.ImageDomainProbe
import com.nekotoon.app.data.net.LineManager
import com.nekotoon.app.data.prefs.AppLockState
import com.nekotoon.app.data.prefs.AccountStore
import com.nekotoon.app.data.prefs.DEFAULT_CACHE_LIMIT_MB
import com.nekotoon.app.data.prefs.LockStore
import com.nekotoon.app.data.prefs.SettingsStore
import com.nekotoon.app.data.prefs.StartTab
import com.nekotoon.app.data.prefs.WebdavStore
import com.nekotoon.app.data.prefs.WorkMode
import com.nekotoon.app.data.repo.AccountRepo
import com.nekotoon.app.data.repo.AiRepo
import com.nekotoon.app.data.repo.BackupRepo
import com.nekotoon.app.data.repo.BrowseRepo
import com.nekotoon.app.data.repo.DetailRepo
import com.nekotoon.app.data.repo.DownloadRepo
import com.nekotoon.app.data.repo.GalleryRepo
import com.nekotoon.app.data.repo.InboxRepo
import com.nekotoon.app.data.repo.LibraryRepo
import com.nekotoon.app.data.repo.OfficialShelfRepo
import com.nekotoon.app.data.repo.ReaderRepo
import com.nekotoon.app.data.repo.ShelfCoordinator
import com.nekotoon.app.data.repo.UpdateRepo
import com.nekotoon.app.data.storage.IMAGE_CACHE_DIR_NAME
import com.nekotoon.app.data.update.UpdateDownloader
import com.nekotoon.app.data.update.UpdateNotifier
import androidx.room.Room
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okio.Path.Companion.toPath
import okio.buffer
import okio.sink
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/**
 * 手写依赖容器（**不用 Hilt**）。
 *
 * 理由见实现计划：Hilt 需要 KSP 注解处理，会显著增加首次 CLI 构建的失败面；
 * 本项目界面数量有限，一个容器足够。后续需要时再迁移，成本低。
 */
class AppContainer(
    context: Context,
    /**
     * 标题脱敏（`ui/common/WorkSafe.kt` 的 `maskedTitle`）。
     *
     * 从外面传进来是刻意的：`data/` 与 `di/` 至今**零** `ui/` import，而通知栏会把标题
     * 原样亮出来，[DownloadNotifier] 必须拿到它。唯一调用点 `App.kt` 本来就在 `ui/` 这一侧。
     */
    maskedTitle: (String, Long, WorkMode) -> String,
) {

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
     * 官方站点账号的凭据。**独立 DataStore** —— 账号密码是凭据，
     * 要从云备份里单独排掉，理由见 `AccountStore` 的类注释。
     */
    val accountStore = AccountStore(appContext)

    /**
     * 图片磁盘缓存的上限，来自设置页（「存储管理」里那五个档位）。
     *
     * ## ⚠️ 这里 `runBlocking` 是有意的，不是偷懒
     *
     * `ImageLoader` 必须在容器构造时就建好（下面 [imageLoader] 是个 `val`），
     * 而磁盘缓存的上限**只有那一刻用得上** —— Coil 的 `DiskCache.maxSize` 是 `val`、
     * 底层 `DiskLruCache.maxSize` 是 `private val`，建完就改不了。所以要么在这里同步读出来，
     * 要么这个设置根本没法实现。
     *
     * 代价是可控的：读的是一个几 KB 的 protobuf 文件，只读一次，而且发生在
     * `App.onCreate` 里 `JankMonitor.start()` **之前**，不会污染掉帧统计。
     * 读失败（首次安装、文件损坏）回落到 [DEFAULT_CACHE_LIMIT_MB]，不能因此起不来。
     */
    private val cacheLimitMb: Int = runCatching {
        runBlocking { settings.cacheLimitMb.first() }
    }.getOrDefault(DEFAULT_CACHE_LIMIT_MB)

    /**
     * 引导客户端用**系统 DNS**，[dohDns] 挂在它下游。
     * 反过来的话，解析 DoH 端点自身又要走 DoH —— 死循环。
     */
    private val bootstrapClient: OkHttpClient = HttpClients.bootstrap()

    /**
     * **冷启动那一刻**的「启动时检查代理」。`null` = 还没读回来。
     *
     * ⚠️ 必须是快照。门禁（`ProxyGate`）挂在 `MainActivity` 最外层，若直接订阅
     * `settings.proxyGuard`，用户在设置页一打开开关就会当场跑检测、用警告页替换掉
     * 正显示着的设置页，看起来像应用被重启了。改动只应影响下一次冷启动。
     */
    private val _proxyGuardAtLaunch = MutableStateFlow<Boolean?>(null)
    val proxyGuardAtLaunch: StateFlow<Boolean?> = _proxyGuardAtLaunch.asStateFlow()

    /**
     * **冷启动那一刻**的启动密码状态。`Unknown` = 还没读回来。
     *
     * ⚠️ 必须是快照。门禁（`AppLockGate`）挂在 `MainActivity` 最外层，若直接订阅
     * `lockStore.state`，用户在设置页一开/一关密码，门的 `when` 分支就会翻一次 ——
     * Compose 把整个 `content()` 拆掉重建，表现是**拨一下开关整个应用刷新一遍**
     * （导航回首页、列表重新加载）。运行时改的锁一律下次冷启动生效。
     *
     * ⚠️ 生物识别开关也在这个快照里（`AppLockState.On` 的第二个字段），和凭据**同一次**读回来。
     * 分开读的话两者各自落地，锁屏默认走生物识别还是密码就取决于谁先到 —— 观感是随机的。
     */
    private val _lockStateAtLaunch = MutableStateFlow<AppLockState>(AppLockState.Unknown)
    val lockStateAtLaunch: StateFlow<AppLockState> = _lockStateAtLaunch.asStateFlow()

    val dohDns = DohDns(bootstrapClient)

    /** 签名握手专用：**不挂** [ApiSigningInterceptor]，否则握手自己会再触发握手。 */
    private val authClient: OkHttpClient = HttpClients.auth(dohDns)

    /**
     * 接口签名用的设备号。第一次发请求时生成并落盘 ——
     * 每次冷启动都换一个的话，服务端看到的是一台新设备，token 也没法复用。
     */
    private val apiDeviceId: String by lazy {
        runBlocking { settings.apiDeviceId.first() }?.takeIf { it.isNotBlank() }
            ?: ApiSigner.newDeviceId().also { id -> runBlocking { settings.setApiDeviceId(id) } }
    }

    private val pwaAuthRef = java.util.concurrent.atomic.AtomicReference("")

    val apiSigner = ApiSigner(client = authClient, deviceId = { apiDeviceId }, json = json)

    val apiClient: OkHttpClient =
        HttpClients.api(
            dohDns,
            debugLogging = true,
            signing = ApiSigningInterceptor(apiSigner, pwaAuth = { pwaAuthRef.get() }),
        )

    val imageClient: OkHttpClient = HttpClients.image(
        dns = dohDns,
        debugLogging = true,
        directInterceptor = CnDirectImageInterceptor(
            resolve = { url, offline -> cnDirectManager.resolveForRequest(url, offline) },
            onResult = { ok -> if (ok) cnDirectManager.noteDirectOk() else cnDirectManager.noteDirectFail() },
            offline = false,
        ),
    )

    /**
     * Coil 走**同一个** [imageClient]，复用 DoH 与限速逻辑。
     *
     * 缓存上限是**故意设的**：阅读器要跑 495 页的长图，默认内存缓存会 OOM。
     *
     * 声明在 [downloadRepo] 之前，是因为下载那条路径要查这个缓存
     * （在线读过的页不该再下一遍）—— 顺序调过来就不用靠 lambda 做前向引用了。
     */
    val imageLoader: ImageLoader = ImageLoader.Builder(appContext)
        .components {
            add(OkHttpNetworkFetcherFactory(callFactory = { imageClient }))

            // 动图（GIF / 动态 WebP）解码器。Coil 3 默认不带，加了 `coil-gif` 依赖才有。
            //
            // ⚠️ **两个解码器能力不同，必须按 SDK 分档**：
            //
            // | Android | GIF | 动态 WebP |
            // |---------|-----|-----------|
            // | 28+     | 动  | 动        |
            // | 26 / 27 | 动  | 只有第一帧 |
            //
            // `AnimatedImageDecoder` 走系统的 `ImageDecoder`，只有 28+ 有；`GifDecoder`
            // 是纯 Kotlin 实现，全 API 可用但慢。**minSdk 是 26**，所以 26/27 上动态 WebP
            // 只能出静态首帧 —— 这是已知边界，不是 bug（与加这个依赖之前的行为一致）。
            //
            // 静态图仍由 Coil 自带的 `StaticImageDecoder` / `BitmapFactoryDecoder` 处理：
            // 这两个动图解码器对非动图返回 null，会继续往下走。
            if (Build.VERSION.SDK_INT >= 28) {
                add(AnimatedImageDecoder.Factory())
            } else {
                add(GifDecoder.Factory())
            }
        }
        .memoryCache {
            MemoryCache.Builder()
                .maxSizePercent(appContext, MEMORY_CACHE_FRACTION)
                .build()
        }
        .diskCache {
            DiskCache.Builder()
                // ⚠️ 目录名用常量，存储页统计占用时读的是同一个
                .directory(appContext.cacheDir.resolve(IMAGE_CACHE_DIR_NAME).absolutePath.toPath())
                .maxSizeBytes(cacheLimitMb.toLong() * 1024 * 1024)
                .build()
        }
        // ⚠️ **三个执行上下文一律不指定，用 Coil 自己的默认值。**
        //
        // 这里曾经把三段全挪到后台线程上（`18cc6a4`），依据是「三段的默认值都是
        // `Main.immediate`」。**那个依据是错的。** Coil 3.5.0
        // `coil3/request/ImageRequest.kt` 的 `Defaults` 原文：
        //
        // ```kotlin
        // val interceptorCoroutineContext: CoroutineContext = EmptyCoroutineContext,
        // val fetcherCoroutineContext: CoroutineContext = ioCoroutineDispatcher(),
        // val decoderCoroutineContext: CoroutineContext = ioCoroutineDispatcher(),
        // ```
        //
        // 也就是说 fetcher / decoder **本来就在 IO 上**，那两行是空操作；真正生效的
        // 只有 interceptor 那一行，而它恰好是**唯一不能动**的一段：
        //
        // `interceptorCoroutineContext` 默认是 `EmptyCoroutineContext`，于是继承
        // ImageLoader 作用域的 `Main.immediate` —— 这是**刻意**的。`EngineInterceptor`
        // 里的**内存缓存查询**跑在这一段，只有留在主线程上，内存命中才能在**同一帧
        // 同步返回**，`AsyncImage` 直接进 `Success`、**不经过 `Loading` 态**。
        //
        // 挪到 `Dispatchers.Default` 之后，每个请求（**包括纯内存缓存命中**）都要
        // Main → Default → Main 两次线程跳转，于是**每一页滚进视口都要先闪一次
        // Loading 态**。叠上 `ReaderPageImage` 的等待提示，就是「翻回看过的页也要
        // 重新转一圈」—— 这正是 2026-09-19 那轮「改完反而更卡」的来源。
        //
        // ⚠️ 顺带作废 `docs/changes/reader-image-pipeline-off-main.md` 的两条结论：
        // 1. 「别踩回去 #1：不要把这三个上下文删掉」—— 前提已证伪，就该删掉。
        // 2. 「最容易致命的是拦截器，因为 `ThrottleInterceptor` 里是阻塞的
        //    `Semaphore.acquire()`」—— `ThrottleInterceptor` 是 **OkHttp 的
        //    application interceptor**（`HttpClients` 里的 `addInterceptor`），经
        //    `Call.enqueue` 跑在 OkHttp 自己的线程池上，**从来没有**跑在 Coil 的
        //    interceptor 上下文里。
        //
        // 真要动图片管线的线程，先确认改的那一段到底跑在哪儿，别再照抄旧结论。
        .crossfade(true)
        .build()

    /**
     * 后台下载专用。**刻意不复用 [imageClient]** ——
     * 后者的信号量只有 4 个 permit，后台下载会长期占满，阅读器每翻一页都要
     * 排在若干个 60s 超时的下载后面。
     */
    val downloadClient: OkHttpClient = HttpClients.download(
        dns = dohDns,
        directInterceptor = CnDirectImageInterceptor(
            resolve = { url, offline -> cnDirectManager.resolveForRequest(url, offline) },
            onResult = { ok -> if (ok) cnDirectManager.noteDirectOk() else cnDirectManager.noteDirectFail() },
            offline = true,
        ),
    )

    /** 探测专用：无限速、不复用连接。见 `HttpClients.probe` 的说明。 */
    private val probeClient: OkHttpClient =
        HttpClients.probe(dohDns, signing = ApiSigningInterceptor(apiSigner))

    /**
     * 用户自己的 WebDAV 服务器（收藏备份）。
     *
     * ⚠️ **这是唯一一个不挂 [dohDns]、也不挂限速器的 client** —— 它打的是用户自己的
     * 服务器，不是 wnacg。理由见 `HttpClients.webdav`。
     */
    private val webdavClient: OkHttpClient = HttpClients.webdav()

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
        signer = apiSigner,
    )

    val browseRepo = BrowseRepo(service, lineManager)
    val detailRepo = DetailRepo(service, lineManager)
    val readerRepo = ReaderRepo(service, lineManager)

    /**
     * 官方账号。**只服务于需要登录的能力**（AI 翻译 / AI 上色），
     * 本地书架（收藏 / 分组 / 进度）完全不动。
     */
    val accountRepo = AccountRepo(service, lineManager, accountStore, pwaAuthRef)

    /** 中国直连加速（VIP 图片通道）状态与流量额度管理器。 */
    val cnDirectManager: CnDirectManager = CnDirectManager(
        service = service,
        lines = lineManager,
        accountRepo = accountRepo,
        settings = settings,
        probeClient = probeClient,
        json = json,
        appScope = appScope,
    )

    /** AI 翻译与 AI 上色数据仓库（接口、译文缓存、按需字体下载）。 */
    val aiRepo = AiRepo(
        appContext = appContext,
        service = service,
        lines = lineManager,
        accountRepo = accountRepo,
        downloadClient = downloadClient,
        json = json,
    )

    /** 系统通知（只读收件箱）数据仓库。 */
    val inboxRepo = InboxRepo(
        service = service,
        lines = lineManager,
        accountRepo = accountRepo,
    )

    /** 书架数据库。升版本要写 `Migration`，**不要 `fallbackToDestructiveMigration()`**。 */
    private val database: LibraryDatabase = Room
        .databaseBuilder(appContext, LibraryDatabase::class.java, LibraryDatabase.NAME)
        .addMigrations(
            LibraryDatabase.MIGRATION_1_2,
            LibraryDatabase.MIGRATION_2_3,
            LibraryDatabase.MIGRATION_3_4,
            LibraryDatabase.MIGRATION_4_5,
            LibraryDatabase.MIGRATION_5_6,
            LibraryDatabase.MIGRATION_6_7,
            LibraryDatabase.MIGRATION_7_8,
            LibraryDatabase.MIGRATION_8_9,
            LibraryDatabase.MIGRATION_9_10,
        )
        .build()

    val libraryRepo = LibraryRepo(database)

    val officialShelfRepo = OfficialShelfRepo(
        service = service,
        lines = lineManager,
        accountRepo = accountRepo,
        dao = database.officialShelfDao(),
        settings = settings,
    )

    val shelfCoordinator = ShelfCoordinator(
        settings = settings,
        local = libraryRepo,
        official = officialShelfRepo,
    )

    /**
     * 本机版本号。两个用途：写进备份文件的 `appVersion`（纯诊断信息，读不到就留空），
     * 以及**检查更新时和新版本比大小**。所以**不能是空的**，两处的判据都靠它。
     */
    val appVersionName: String = runCatching {
        appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName.orEmpty()
    }.getOrDefault("")

    /**
     * WebDAV 备份的配置。**和 [settings] 是两个独立的 DataStore 文件** ——
     * 密码是第三方服务的凭据，要能从云备份里单独排掉，理由见 `WebdavStore` 的类注释。
     */
    val webdavStore = WebdavStore(appContext, json)

    /**
     * 收藏 / 分组 / 元数据的备份与恢复。
     *
     * 没有任何后台任务、没有自动触发 —— 由设置页或书架页手动触发。
     * 见 `data/repo/BackupRepo` 的类注释。
     */
    val backupRepo = BackupRepo(
        library = libraryRepo,
        store = webdavStore,
        shelfMode = settings.shelfMode,
        json = json,
        appVersion = appVersionName,
        okhttp = webdavClient,
    )

    /**
     * 检查更新专用的客户端。**打的是 GitHub，不是 wnacg** —— 所以不挂 DoH、
     * 不挂限速，而且**跟随重定向**（release asset 会 302 到 objects.githubusercontent.com）。
     * 四条差异都记在 `HttpClients.update` 的 KDoc 里。
     */
    private val updateClient: OkHttpClient =
        HttpClients.update("NekoToon/${appVersionName.ifBlank { "dev" }}")

    /** GitHub Releases 检查更新。见 `data/repo/UpdateRepo`。 */
    val updateRepo = UpdateRepo(client = updateClient, json = json)

    /**
     * 下载内容存哪儿。
     *
     * ⚠️ **必须在 `downloadRepo` 之前同步读出来一次**，理由同上面的 `cacheLimitMb`：
     * 异步读的话，冷启动的头几十毫秒里下载会落到错误的 store 上 —— 数据分两处，
     * 而且存储页的数字会撒谎。读的同样是一个几 KB 的 protobuf，只读一次，
     * 且发生在 `JankMonitor.start()` 之前。
     */
    private val downloadBoot: SettingsStore.DownloadLocationState = runCatching {
        runBlocking { settings.downloadLocation.first() }
    }.getOrDefault(SettingsStore.DownloadLocationState())

    /**
     * 冷启动默认打开的那个 tab。
     *
     * ⚠️ **必须同步读出来**：`AppNav` 里那个 `rememberPagerState` 的 `initialPage` 只在
     * **首次组合**生效，异步读的话会先落首页再跳一下。理由同上面的 `cacheLimitMb`。
     *
     * 代价比那两个更小：DataStore 的状态此时已经在内存里（那两处已经读过一次），
     * 这一次是内存命中。
     */
    val startTabAtLaunch: StartTab = runCatching {
        runBlocking { settings.startTab.first() }
    }.getOrDefault(StartTab.HOME)

    val downloadLocation = DownloadLocation(
        context = appContext,
        privateRoot = File(appContext.filesDir, PrivateStore.DIR_NAME),
    ).apply {
        seed(downloadBoot)
        // ⚠️ 冷启动时只要读得到 pending 就**先把闸关上**。
        // 等迁移 Worker 真跑起来再关就晚了 —— 那之前 `bootstrapDownloads()` 已经入队了。
        if (downloadBoot.migration != null) DownloadScheduler.closeGate()
    }

    val downloadRepo = DownloadRepo(
        removeAssets = aiRepo.downloads::remove,
        dao = database.downloadDao(),
        // 用下载专用 client：**不能复用 imageClient**，它的 permit 会被
        // 后台下载长期占满，阅读器每翻一页都要排在 60s 超时的下载后面。
        client = downloadClient,
        json = json,
        // ⚠️ 传 lambda 而不是值：用户在设置里改完目录之后，这个 repo 不重启也得换过去。
        store = { downloadLocation.store },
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
                        // ⚠️ okio 这层缓冲必须在**这里**关。`OutputStream.close()` 不会 flush
                        // 外面套的缓冲，交给 `PageSink.commit()` 关的话最后几 KB 会静默丢掉
                        // —— 表现是「图片下下来了，但底部一条灰」。
                        val buffered = dest.sink().buffer()
                        try {
                            // `readAll` 在裸 `Source` 上没有，只在 `BufferedSource` 上
                            disk.fileSystem.source(it.data).buffer().use { src -> src.readAll(buffered) }
                        } finally {
                            buffered.close()
                        }
                    }.getOrDefault(0L)
                }
            }
        },
    )

    /**
     * 「长按页图 → 保存这一张原图到系统相册」。
     *
     * 与 [downloadRepo] 共用同一套字节来源（本地副本 / Coil 磁盘缓存 / [downloadClient]），
     * 但**写出目标**完全不同：下载写进专辑目录，导出写进系统相册，两者不互相污染。
     */
    val galleryRepo = GalleryRepo(
        context = appContext,
        store = { downloadLocation.store },
        imageLoader = imageLoader,
        client = downloadClient,
    )

    /**
     * 下载进度通知。
     *
     * ⚠️ **建在这里而不是 Compose 层**：WorkManager 会在**没有 Activity** 的情况下把进程
     * 拉起来续传（用户从没打开过 App、或进程被杀后系统重调度），那时 `AppNavHost`
     * 根本不存在 —— 挂组合层的话，「后台续传」这一段永远不会有通知。
     */
    val downloadNotifier = DownloadNotifier(
        context = appContext,
        repo = downloadRepo,
        settings = settings,
        maskedTitle = maskedTitle,
    )

    /** 应用更新下载的通知。与 [downloadNotifier] 共用同一条渠道。 */
    val updateNotifier = UpdateNotifier(appContext)

    /**
     * 应用更新包的下载。**跑在 [appScope] 上** —— 它不能随 Activity 一起死，
     * 弹层只是它的观察者（`UpdateViewModel`）。
     *
     * ⚠️ 它**不保活**：返回键退出 App 也照跑，但从最近任务划掉 / 被系统回收 = 下载中断，
     * 那时靠 [init] 里那句撤通知把残留的「正在下载」收干净。
     */
    val updateDownloader = UpdateDownloader(
        context = appContext,
        repo = updateRepo,
        notifier = updateNotifier,
        scope = appScope,
    )

    /**
     * 「切到某个 tab」的请求。来源是通知被点（`MainActivity` 从 Intent extra 读出来）。
     *
     * `id` 单调递增：`StateFlow` 靠相等性去重，同一条请求连着来两次（连点两次通知）
     * 必须能触发两次。形态同 `SettingsViewModel` 的 `Notice`。
     */
    private val _tabRequest = MutableStateFlow(TabRequest())
    val tabRequest: StateFlow<TabRequest> = _tabRequest.asStateFlow()

    /**
     * ⚠️ **冷启动那条路必须在 `setContent` 之前调** —— `AppNavHost` 里
     * `rememberPagerState` 的 `initialPage` 只在首次组合求值，晚一步就退化成
     * 「先落配置的那一页、再滑过去」。
     */
    fun requestTab(key: String) {
        _tabRequest.update { TabRequest(it.id + 1, key) }
    }

    fun consumeTabRequest() {
        _tabRequest.update { it.copy(tabKey = null) }
    }

    /**
     * 「把更新弹层调出来」的请求。来源是点通知栏那条下载进度（`MainActivity` 从
     * Intent extra 读出来）。与 [tabRequest] 分开是刻意的 —— 那条的语义是「切到某个
     * tab」，只有 pager 消费它。
     *
     * 只带一个单调递增的 id：消费判据是「id 变大了」，所以连着点两次也触发两次。
     */
    private val _updateSheetRequest = MutableStateFlow(0L)
    val updateSheetRequest: StateFlow<Long> = _updateSheetRequest.asStateFlow()

    fun requestUpdateSheet() {
        _updateSheetRequest.update { it + 1 }
    }

    init {
        // 「启动时检查代理」只取冷启动那一刻的值，见 [proxyGuardAtLaunch]
        scope.launch {
            runCatching { settings.proxyGuard.first() }
                .onFailure { ErrorLog.record("proxyGuard", it) }
                .getOrNull()
                ?.let { _proxyGuardAtLaunch.value = it }
        }
        // 启动密码同理，见 [lockStateAtLaunch]
        scope.launch {
            runCatching { lockStore.state.first() }
                .onFailure { ErrorLog.record("lockState", it) }
                .getOrNull()
                ?.let { _lockStateAtLaunch.value = it }
        }
        // 把用户在设置里改过的 DoH 服务商灌回去；没改过就是默认值
        scope.launch {
            runCatching { settings.dohProvider.first() }
                .onFailure { ErrorLog.record("dohProvider", it) }
                .getOrNull()
                ?.let { dohDns.updateEndpoint(it.endpoint) }
        }
        // 冷启动先把持久化的线路 / 图片域名恢复出来。**不在这里探测** ——
        // 探测会打 7 个请求，让它由设置页和需要它的地方显式触发。
        //
        // 这条失败 = 没有可用线路 = 全 App 什么都加载不出来，属于必记。
        scope.launch {
            runCatching { lineManager.bootstrapIfNeeded() }
                .onFailure { ErrorLog.record("LineManager.bootstrap", it) }
        }

        // 用户在设置页改完下载目录 → 这里跟着换 [DownloadLocation] 的 store。
        // seed() 已经在构造期同步跑过一次了，这条只处理「之后」的每一次变化。
        scope.launch {
            settings.downloadLocation.collect { state ->
                runCatching { downloadLocation.accept(state) }
                    .onFailure { ErrorLog.record("DownloadLocation.accept", it) }
            }
        }

        // 主动把库打开一次。
        //
        // ⚠️ `Room.databaseBuilder(...).build()` 是**惰性**的：迁移失败不在那一行发生，
        // 而在第一次查询时 —— 那可能是任何一个 ViewModel 里，既抓不到也归不了因。
        // 在这儿触发一次，把「库打不开」收敛到唯一一个可记录的挂点；
        // 顺带把迁移成本前移到启动，用户不会翻页翻到一半才撞上。
        scope.launch {
            runCatching { database.openHelper.writableDatabase }
                .onFailure { ErrorLog.record("Room.open", it) }
        }

        // 下载进度通知。用 appScope（IO + SupervisorJob）—— notify 是 binder 调用，
        // 而且这条观察的语义正是「不随任何页面/VM 一起死」。
        downloadNotifier.start(appScope)

        // 冷启动护栏：`updateDownloader` 跑在 appScope 上，进程一死这条下载就没了，
        // 但那条 `setOngoing(true)` 的通知**用户划不掉**，会一直挂在通知栏报「正在下载」。
        // 无条件撤一次（不需要 `bootstrapDownloads` 那种一次性护栏，它是幂等的）。
        updateNotifier.clearProgress()
    }

    /**
     * 冷启动恢复下载队列。把残留的 `RUNNING` 收回 `QUEUED`，再补满并发位。
     *
     * ⚠️ **必须在 `initWorkManager()` 之后调用，不能塞进 `init{}`。**
     * manifest 里移除了 `androidx.startup` 的 `WorkManagerInitializer`，
     * 构造容器时 WorkManager 还没初始化，[DownloadScheduler.pump] 里的
     * `WorkManager.getInstance(...)` 会抛 `IllegalStateException`。
     *
     * 调用点在 `ui/proxy/ProxyGate.kt`（**放行之后**），不再在 `App.onCreate` ——
     * 那是「代理检测门禁」要求的：用户还没决定要不要继续之前，不能先把排队中的下载
     * 交给 WorkManager 去发图片请求。工作管理器本身不受影响，它自己库里残留的任务
     * 照旧按约束重跑。
     *
     * ⚠️ 两步必须**在同一个 `launch` 里顺序执行**：`requeueUnfinished` 写的是 DB，
     * `pump` 读的也是 DB，拆成两条协程的话 pump 可能读到改之前的状态 ——
     * 于是「上次被杀时正在下」的那几本永远没人给它们入队。
     *
     * 进程被杀时 WorkManager 那边的任务**仍然存在**，会在条件满足时重跑，
     * 所以 UI 上写「排队中」才对（这也是 `requeueUnfinished` 的理由）。
     *
     * ## 为什么自己要带一次性护栏
     *
     * 调用点从 `Application.onCreate`（进程内必然只跑一次）挪到了组合层，
     * 而组合层会因为配置变更重跑。没有护栏的话，`requeueUnfinished` 会在用户
     * 正用着的时候再来一次 —— 把**正在下载**的行打回 `QUEUED`，而
     * `DownloadScheduler.MAX_CONCURRENT` 那个并发位是靠 DB 状态算的，会被算乱。
     */
    fun bootstrapDownloads() {
        if (!bootstrapped.compareAndSet(false, true)) return
        scope.launch {
            // ⚠️ 上一次的下载目录迁移没跑完 → **先接着搬，别的都往后放**。
            // 闸在容器构造时就关上了（见 `downloadLocation`），所以 `pump` 这时
            // 即使被调也不会入队；迁移 Worker 收尾时会自己开闸并 pump。
            if (downloadBoot.migration != null) {
                runCatching { DownloadMigrationWorker.enqueue(appContext) }
                return@launch
            }
            runCatching { database.downloadDao().requeueUnfinished(System.currentTimeMillis()) }
            runCatching { DownloadScheduler.pump(appContext, downloadRepo) }
        }
    }

    /** [bootstrapDownloads] 的一次性护栏。见那边的说明。 */
    private val bootstrapped = java.util.concurrent.atomic.AtomicBoolean(false)

    /**
     * 冷启动静默重登（拿本地保存的账号密码重新换一次登录态）。
     *
     * ⚠️ **调用点必须与 [bootstrapDownloads] 一样在 `ProxyGate` 放行之后** ——
     * 代理检测门禁还没放行时不能发任何请求。没有本地凭据时它只读一次 DataStore、
     * 不入网。
     */
    fun bootstrapAccount() {
        if (!accountBootstrapped.compareAndSet(false, true)) return
        scope.launch {
            runCatching { accountRepo.bootstrap() }
                .onFailure { ErrorLog.record("Account.bootstrap", it) }
            val user = (accountRepo.state.value as? com.nekotoon.app.data.repo.AccountState.LoggedIn)?.user
            if (user != null) {
                runCatching { cnDirectManager.restoreAndSyncIfNeeded(user.uid) }
            }
        }
    }

    private val accountBootstrapped = java.util.concurrent.atomic.AtomicBoolean(false)

    private companion object {
        const val MEMORY_CACHE_FRACTION = 0.25
        const val TAG = "AppContainer"
    }
}

/**
 * 一次「切到某个 tab」的请求。见 [AppContainer.requestTab]。
 *
 * `tabKey` = `null` 表示当前没有待处理的请求（已被 `AppNavHost` 消费）。
 */
data class TabRequest(val id: Long = 0L, val tabKey: String? = null)
