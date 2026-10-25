package com.nekotoon.app

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nekotoon.app.data.download.DownloadNotifier
import com.nekotoon.app.data.prefs.ThemeMode
import com.nekotoon.app.data.update.UpdateNotifier
import com.nekotoon.app.ui.lock.AppLockGate
import com.nekotoon.app.ui.nav.AppNavHost
import com.nekotoon.app.ui.proxy.ProxyGate
import com.nekotoon.app.ui.reader.VolumeKeys
import com.nekotoon.app.ui.theme.GlassConfig
import com.nekotoon.app.ui.theme.NekoToonTheme
import com.nekotoon.app.ui.theme.paletteStyleOf
import com.nekotoon.app.ui.theme.windowBackgroundArgb

/**
 * ⚠️ 继承的是 `FragmentActivity` 而**不是** `ComponentActivity`，也不是 `AppCompatActivity`。
 *
 * 唯一的理由是启动密码的生物识别解锁：`androidx.biometric.BiometricPrompt` 的构造函数
 * 只接受 `FragmentActivity`，没有别的绕法。`FragmentActivity` 是 `ComponentActivity`
 * 的子类，所以 `setContent` / `enableEdgeToEdge` / `setRecentsScreenshotEnabled`
 * 全都照常；而 **appcompat 依旧没有引入**（`themes.xml` 那句「纯 Compose，
 * 不依赖 appcompat」仍然成立）—— `androidx.fragment` 和 `androidx.appcompat`
 * 是两个 artifact。
 */
class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as App).container

        // ⚠️ **必须在 `setContent` 之前。** `AppNavHost` 里 `rememberPagerState` 的
        // `initialPage` 只在首次组合求值 —— 晚一步就变成「先落默认那一页再滑过去」，
        // 而这段多余滑动**只在冷启动那一次**出现，热机测试看不到。
        acceptTabRequest(intent)
        acceptUpdateRequest(intent)

        // ⚠️ **同步**读一次镜像，而且必须在 `setContent` 之前 ——
        // 窗口底色、玻璃、字体都要在「窗口创建 → Compose 画第一帧」这段就位，
        // 而 DataStore 那时候还没发出值。少了这一步，改过的用户每次冷启动都会先闪一帧默认形态。
        // 镜像只在各自的 setter 里写，见 `SettingsStore.mirroredTheme` 那一段。
        val mirrored = container.settings.mirroredTheme()
        val mirroredGlass = container.settings.mirroredGlass()
        val mirroredFont = container.settings.mirroredBundledFont()
        // ⚠️ 同步挂上，必须在 `setContent` 之前：窗口画出来之后再挂，中间那一帧
        // 系统已经能截了。与下面 `hideRecents` 的初值同一角色，只是它没有安全侧默认值
        // 可退，只能靠镜像。
        val mirroredBlockScreenshots = container.settings.mirroredBlockScreenshots()
        applyBlockScreenshots(mirroredBlockScreenshots)

        val initialDark = resolveDark(mirrored.mode, isSystemDark(resources.configuration))
        window.setBackgroundDrawable(
            ColorDrawable(
                windowBackgroundArgb(
                    this,
                    mirrored.source,
                    mirrored.seedArgb,
                    paletteStyleOf(mirrored.styleName),
                    initialDark,
                    mirrored.uiStyle,
                ),
            ),
        )

        setContent {
            val themeMode by container.settings.themeMode
                .collectAsStateWithLifecycle(initialValue = mirrored.mode)

            // 配色来源 / 种子色 / 风格。初始值同样来自镜像，避免首帧用默认配色画一次再切过去。
            val themeSource by container.settings.themeSource
                .collectAsStateWithLifecycle(initialValue = mirrored.source)
            val seedArgb by container.settings.themeSeed
                .collectAsStateWithLifecycle(initialValue = mirrored.seedArgb)
            val styleName by container.settings.themeStyle
                .collectAsStateWithLifecycle(initialValue = mirrored.styleName)
            val paletteStyle = paletteStyleOf(styleName)
            // 界面风格。首帧也要对 —— 圆角形态异步读会先按圆弧画一帧再跳成连续曲率。
            val uiStyle by container.settings.uiStyle
                .collectAsStateWithLifecycle(initialValue = mirrored.uiStyle)

            // ⚠️ 初值必须是 `true`（隐藏），不能图省事写 `false` 或直接取默认 ——
            // 这是「读盘回来之前那一小段」的状态。写 false 的话，冷启动瞬间把 App
            // 切到后台，系统会抢在 DataStore 发出值之前按**不隐藏**拍一张快照。
            val hideRecents by container.settings.hideRecents
                .collectAsStateWithLifecycle(initialValue = true)

            val dark = resolveDark(themeMode, isSystemInDarkTheme())

            // 液态玻璃。初值同样取自镜像 —— 开关错了的话，底栏会先按实心画几帧
            // 再跳成玻璃，比配色闪一帧显眼。六个值合成一个 `GlassConfig` 往下发。
            val glassOn by container.settings.liquidGlass
                .collectAsStateWithLifecycle(initialValue = mirroredGlass.enabled)
            val glassBlur by container.settings.glassBlur
                .collectAsStateWithLifecycle(initialValue = mirroredGlass.blurDp)
            val glassDistortion by container.settings.glassDistortion
                .collectAsStateWithLifecycle(initialValue = mirroredGlass.distortionDp)
            val glassTranslucency by container.settings.glassTranslucency
                .collectAsStateWithLifecycle(initialValue = mirroredGlass.translucency)
            val glassHighlight by container.settings.glassHighlight
                .collectAsStateWithLifecycle(initialValue = mirroredGlass.highlight)
            val glassDispersion by container.settings.glassDispersion
                .collectAsStateWithLifecycle(initialValue = mirroredGlass.dispersion)
            val glass = remember(
                glassOn,
                glassBlur,
                glassDistortion,
                glassTranslucency,
                glassHighlight,
                glassDispersion,
            ) {
                GlassConfig(
                    enabled = glassOn,
                    blurDp = glassBlur,
                    distortionDp = glassDistortion,
                    translucency = glassTranslucency,
                    highlight = glassHighlight,
                    dispersion = glassDispersion,
                )
            }

            // 界面用打包进来的字体。初值同样取自镜像 —— 关掉它的用户冷启动时
            // 会先按内置字体画几帧再跳成系统字体，那是整屏文字一起换一次字形。
            val bundledFont by container.settings.bundledFont
                .collectAsStateWithLifecycle(initialValue = mirroredFont)

            // 在「最近任务」里不显示本应用的画面。
            //
            // 用的是 Android 13（API 33）才加的 `Activity.setRecentsScreenshotEnabled`：
            // 设为 false 后系统**不再为概览界面截图**，改拿主题的 windowBackground
            // 顶替 —— 本项目那个是纯色，所以任务卡会是一块素色。
            //
            // ⚠️ 它**只**影响概览界面那一处。和 `FLAG_SECURE` 不同，用户自己按截屏键、
            // 投屏、录屏**都不受影响** —— 这正是选它而不是 FLAG_SECURE 的原因。
            //
            // ⚠️ API 33 以下**刻意不做兜底**：唯一的手段就是 `FLAG_SECURE`，
            // 而它会把用户主动截屏一起禁掉，副作用远大于收益。低版本的用户
            // 在设置页会看到这一项被置灰 + 写明「需要 Android 13」。
            LaunchedEffect(hideRecents) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    setRecentsScreenshotEnabled(!hideRecents)
                }
            }

            // 禁止截图。初值取自同步镜像（同 `mirroredFont`），所以这一条只在用户
            // 在设置里拨动开关时才真的改窗口 —— 首次组合那次是重复设置同一个值。
            val blockScreenshots by container.settings.blockScreenshots
                .collectAsStateWithLifecycle(initialValue = mirroredBlockScreenshots)
            LaunchedEffect(blockScreenshots) {
                applyBlockScreenshots(blockScreenshots)
            }

            // 应用内配色覆盖会盖掉系统设置，所以系统栏图标和窗口底色都得手动翻 ——
            // 否则「应用内选深色 + 系统是浅色」会变成深色界面配深色状态栏图标，看不见。
            //
            // ⚠️ 依赖里**必须带上配色三元组**：换配色会改页面底色，窗口底色不跟上的话
            // 下拉通知栏、多任务切换时会露出旧配色的一层。
            LaunchedEffect(dark, themeSource, seedArgb, paletteStyle, uiStyle) {
                enableEdgeToEdge(
                    statusBarStyle = systemBarStyle(dark),
                    navigationBarStyle = systemBarStyle(dark),
                )
                window.setBackgroundDrawable(
                    ColorDrawable(
                        windowBackgroundArgb(
                            this@MainActivity,
                            themeSource,
                            seedArgb,
                            paletteStyle,
                            dark,
                            uiStyle,
                        ),
                    ),
                )
            }

            NekoToonTheme(
                darkTheme = dark,
                source = themeSource,
                seedArgb = seedArgb,
                style = paletteStyle,
                glass = glass,
                bundledFont = bundledFont,
                uiStyle = uiStyle,
            ) {
                // 启动密码门。⚠️ 它在**替换**内容，不是盖在上面 —— 未解锁时
                // `AppNavHost` 根本没被组合，所以首页的 ViewModel 和请求都不会跑。
                //
                // onExit 有三个来源：锁屏上的返回键、输错满 5 次、下面首页的「再返回一次退出」。
                // AppNavHost 与这个门都不持有 Activity，退出的意图全部由宿主传进去。
                AppLockGate(container = container, onExit = { finish() }) {
                    // 代理检测门。**套在启动密码门之内** —— 顺序是「先用密码进去，
                    // 再被问代理」，而不是反过来：没解锁的人不该先看到任何关于
                    // 这个应用在访问什么的提示。
                    //
                    // 它同样是**替换**内容而不是盖在上面（理由见 `ProxyGate` 的 KDoc），
                    // 所以「仍然继续」之前 `AppNavHost` 不组合、不发任何请求。
                    ProxyGate(container = container, onExit = { finish() }) {
                        AppNavHost(container, onExit = { finish() })
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // 不调 `setIntent` 的话，之后 `getIntent()` 拿到的还是上一次那个。
        setIntent(intent)
        acceptTabRequest(intent)
        acceptUpdateRequest(intent)
    }

    /**
     * 音量键 → 阅读器翻页。
     *
     * ⚠️ **只能从 Activity 拦。** Compose 的 `Modifier.onKeyEvent` 要在节点持有焦点时才收得到，
     * 而阅读器里没有任何可获焦节点（全 App 唯一的 `FocusRequester` 在搜索框）。
     *
     * 「阅读器在不在前台」由 `VolumeKeys.handler` 在不在表示 —— 它由 `ReaderViewModel`
     * 进出时注册 / 注销，所以离开阅读器后这里自然放行，音量键照常调音量。
     * 弹层（`ModalBottomSheet`）是独立 window，开着时按键根本到不了这里 —— 那也正是想要的。
     */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        // ⚠️ 音量「+」是物理上**上面**那个键，映射到**往回**翻（`-1`）。
        //
        // 一开始按「+ = 往后翻」写，装机实测方向反了 —— 参照滑动模式的手感：
        // 上面那个键对应「视口往上走」，也就是看到前面的内容。
        val delta = when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> -1
            KeyEvent.KEYCODE_VOLUME_DOWN -> 1
            else -> return super.onKeyDown(keyCode, event)
        }
        return VolumeKeys.handler?.invoke(delta) == true || super.onKeyDown(keyCode, event)
    }

    /**
     * 通知点进来要求切到的 tab（见 `DownloadNotifier` 的 `contentIntent`）。
     *
     * ⚠️ **读完就把那个 extra 删掉。** 进程被系统回收后重建时 `onCreate` 拿到的是
     * **同一个 Intent 对象**，extra 还在 —— 不删的话每次重建都会再跳一次 tab，
     * 把 pager 自己 saver 恢复出来的位置盖掉。症状是「从后台回来总是跳回下载页」。
     */
    private fun acceptTabRequest(intent: Intent?) {
        val key = intent?.getStringExtra(DownloadNotifier.EXTRA_TAB) ?: return
        intent.removeExtra(DownloadNotifier.EXTRA_TAB)
        (application as App).container.requestTab(key)
    }

    /**
     * 点通知栏那条下载进度要求把更新弹层调出来（见 `UpdateNotifier.openSheetIntent`）。
     *
     * ⚠️ 同 [acceptTabRequest]：**读完必须删 extra**，否则进程重建时会再调一次弹层。
     *
     * ⚠️ 这个请求**不能**在 `onCreate` 里同步消费掉 —— 消费它的 `UpdateViewModel` 建在
     * `AppNavHost` 里，晚于这里。所以只往容器投一个带 id 的请求，由 VM 那边读。
     */
    private fun acceptUpdateRequest(intent: Intent?) {
        if (intent?.getBooleanExtra(UpdateNotifier.EXTRA_UPDATE_SHEET, false) != true) return
        intent.removeExtra(UpdateNotifier.EXTRA_UPDATE_SHEET)
        (application as App).container.requestUpdateSheet()
    }

    /**
     * 「禁止截图」的唯一落点。
     *
     * `FLAG_SECURE` 一挂上，系统截屏、录屏、投屏全部拿不到画面；Android 13 以下它还顺带
     * 把「最近任务」快照变空白，也就是 [setRecentsScreenshotEnabled] 的替代品。
     */
    private fun applyBlockScreenshots(blocked: Boolean) {
        if (blocked) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

}

/**
 * 应用内配色覆盖会盖掉系统设置，所以「深色」不能直接读系统的 ——
 * 必须先看用户在设置里选了什么（[ThemeMode]），只有 FOLLOW 才听系统的。
 */
private fun resolveDark(mode: ThemeMode, systemDark: Boolean): Boolean = when (mode) {
    ThemeMode.SYSTEM -> systemDark
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

/** 非 Composable 版本的系统深浅色判断 —— `onCreate` 里 `setContent` 之前要用。 */
private fun isSystemDark(configuration: android.content.res.Configuration): Boolean =
    (configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
        android.content.res.Configuration.UI_MODE_NIGHT_YES

/**
 * 深色底 → 浅色图标；浅色底 → 深色图标。
 *
 * `SystemBarStyle.light` 本来会按系统深浅自动挑 scrim，这里两个参数都传透明，
 * 就是为了**强制**不跟随系统、只听我们的 [dark]。
 */
private fun systemBarStyle(dark: Boolean): SystemBarStyle =
    if (dark) {
        SystemBarStyle.dark(Color.TRANSPARENT)
    } else {
        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
    }
