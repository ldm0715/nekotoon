package com.wnacgreader.app

import android.app.Application
import android.util.Log
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import com.wnacgreader.app.di.AppContainer

class App : Application(), SingletonImageLoader.Factory {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Log.i("wnacgReader", "App 启动，线路种子 ${com.wnacgreader.app.data.net.LineManager.SEED_LINES.size} 条")
    }

    /** Coil 复用容器里那个走 DoH + 限速的 client。 */
    override fun newImageLoader(context: PlatformContext): ImageLoader = container.imageLoader
}
