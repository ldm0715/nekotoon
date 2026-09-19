package com.wnacgreader.app

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wnacgreader.app.data.prefs.ThemeMode
import com.wnacgreader.app.ui.lock.AppLockGate
import com.wnacgreader.app.ui.nav.AppNavHost
import com.wnacgreader.app.ui.proxy.ProxyGate
import com.wnacgreader.app.ui.theme.WnacgReaderTheme

/**
 * ⚠️ 继承的是 `FragmentActivity` 而**不是** `ComponentActivity`，也不是 `AppCompatActivity`。
 *
 * 唯一的理由是启动密码的指纹解锁：`androidx.biometric.BiometricPrompt` 的构造函数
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

        setContent {
            val themeMode by container.settings.themeMode
                .collectAsStateWithLifecycle(initialValue = ThemeMode.SYSTEM)

            // ⚠️ 初值必须是 `true`（隐藏），不能图省事写 `false` 或直接取默认 ——
            // 这是「读盘回来之前那一小段」的状态。写 false 的话，冷启动瞬间把 App
            // 切到后台，系统会抢在 DataStore 发出值之前按**不隐藏**拍一张快照。
            val hideRecents by container.settings.hideRecents
                .collectAsStateWithLifecycle(initialValue = true)

            val dark = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            // 在「最近任务」里不显示本应用的画面。
            //
            // 用的是 Android 13（API 33）才加的 `Activity.setRecentsScreenshotEnabled`：
            // 设为 false 后系统**不再为概览界面截图**，改拿主题的 windowBackground
            // 顶替 —— 本项目那个是纯色（见 `res/values{,-night}/colors.xml`），
            // 所以任务卡会是一块素色。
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

            // 应用内配色覆盖会盖掉系统设置，所以系统栏图标和窗口底色都得手动翻 ——
            // 否则「应用内选深色 + 系统是浅色」会变成深色界面配深色状态栏图标，看不见。
            LaunchedEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = systemBarStyle(dark),
                    navigationBarStyle = systemBarStyle(dark),
                )
                // 窗口底色跟上，避免 Activity 重建时闪一帧浅色
                window.setBackgroundDrawable(
                    ColorDrawable(if (dark) WINDOW_BG_DARK else WINDOW_BG_LIGHT),
                )
            }

            WnacgReaderTheme(darkTheme = dark) {
                // 启动密码门。⚠️ 它在**替换**内容，不是盖在上面 —— 未解锁时
                // `AppNavHost` 根本没被组合，所以首页的 ViewModel 和请求都不会跑。
                //
                // onExit 有两个来源：这里的「输错满 5 次」和下面首页的「再返回一次退出」。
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

    private companion object {
        /**
         * 与 `GroupedBg` / `GroupedBgDark` 保持一致。
         *
         * ⚠️ 改这里必须**同时**改 `res/values{,-night}/colors.xml` 的 `window_background`
         * 和 `Colors.kt` 里的 `GroupedBg*` —— 三处任一处不同步，冷启动第一帧就会跳色。
         */
        const val WINDOW_BG_LIGHT = 0xFFF2F2F7.toInt()
        const val WINDOW_BG_DARK = 0xFF101112.toInt()
    }
}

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
