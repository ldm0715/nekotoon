package com.nekotoon.app

import android.app.Application
import android.util.Log
import androidx.work.Configuration
import androidx.work.WorkManager
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import com.nekotoon.app.data.download.AppWorkerFactory
import com.nekotoon.app.data.log.ErrorLog
import com.nekotoon.app.di.AppContainer
import com.nekotoon.app.ui.common.JankMonitor
import com.nekotoon.app.ui.common.maskedTitle

class App : Application(), SingletonImageLoader.Factory, Configuration.Provider {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // 必须最先装：下面 `AppContainer` 的构造里有 `runBlocking { settings.cacheLimitMb.first() }`
        // 和裸的 `Room.databaseBuilder(...).build()`，都是真实的可崩点。
        // ⚠️ manifest 里 provider 的 `onCreate` 早于这里（`FileProvider` 就在那一档），
        // 那一段崩了抓不到 —— 别以为「装在最前面所以全覆盖」。
        ErrorLog.install(this)

        container = runCatching { AppContainer(this, ::maskedTitle) }
            .onFailure { ErrorLog.record("AppContainer", it) }
            .getOrThrow()
        Log.i("NekoToon", "App 启动，线路种子 ${com.nekotoon.app.data.net.LineManager.SEED_LINES.size} 条")
        // 逐帧掉帧日志（tag = JankMonitor）。Choreographer 自带的那条只报 500ms 以上，
        // 这台机型的 gfxinfo 又拿不到 —— 100~500ms 的偶发卡顿只能靠它数出来。
        JankMonitor.start(this)
        // ⚠️ 必须在 `container.bootstrapDownloads()` 之前 —— 那个会调
        // `WorkManager.getInstance(...)`，而 manifest 里移除了 `androidx.startup`
        // 的初始化器，不先跑这一句就会抛 `IllegalStateException`。
        //
        // `bootstrapDownloads()` 的调用点**不在这里**了，在 `ui/proxy/ProxyGate.kt`：
        // 启动代理门禁要求「用户点『仍然继续』之前不发任何请求」，而它会把排队中的
        // 下载交给 WorkManager 去跑。这里仍然要初始化 WorkManager —— 它是
        // 「挡住 WorkManager」还是「只挡应用自己的入队动作」的分界，
        // 目前选的是后者，WorkManager 自身库里残留的任务照旧按约束重跑。
        initWorkManager()
    }

    /**
     * 给 WorkManager 一个能构造 [com.nekotoon.app.data.download.DownloadWorker] 的工厂，
     * Worker 才能显式拿到 [AppContainer]（而不是回头去 `applicationContext as App`）。
     *
     * ⚠️ 日志级别写死 INFO，**不要用 `BuildConfig.DEBUG`** —— AGP 8 默认不开
     * `buildFeatures.buildConfig`，引用它会直接编译失败。
     */
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(AppWorkerFactory(container))
            .setMinimumLoggingLevel(Log.INFO)
            .build()

    /**
     * **必须手动初始化** —— `AndroidManifest.xml` 里已经把
     * `androidx.startup` 的 `WorkManagerInitializer` 移除了。
     *
     * 原因：WorkManager 2.11 的那个初始化器无条件用默认配置，完全不看
     * `Configuration.Provider`（反编译确认它的 `create()` 里没有 instanceof 分支）。
     * 不禁用的话上面这个 `workManagerConfiguration` 永远不会被读到，
     * Worker 会因为找不到 `(Context, WorkerParameters)` 构造函数而全部 FAILED。
     */
    private fun initWorkManager() {
        runCatching { WorkManager.initialize(this, workManagerConfiguration) }
            .onFailure { Log.w("NekoToon", "WorkManager 初始化失败：${it.message}") }
    }

    /** Coil 复用容器里那个走 DoH + 限速的 client。 */
    override fun newImageLoader(context: PlatformContext): ImageLoader = container.imageLoader
}
