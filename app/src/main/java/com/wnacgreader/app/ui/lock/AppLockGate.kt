package com.wnacgreader.app.ui.lock

import android.os.SystemClock
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wnacgreader.app.data.prefs.AppLockState
import com.wnacgreader.app.di.AppContainer

/**
 * 离开多久之后要重新验证。
 *
 * 取 1 分钟是个折中：切去浏览器查个词再回来不该被打断，而「把手机递给别人看照片、
 * 拿回来再进 App」这种最常见的泄露场景仍然拦得住。
 */
private const val LOCK_AFTER_MS = 60_000L

/**
 * 应用锁的门。
 *
 * ## ⚠️ 它**替换**内容，不是盖在上面
 *
 * 这是本项目第一个真正的启动前置门。已有的 `WorkModeDialog` **不能**照抄 ——
 * 那是个 `AlertDialog`，底下 `AppNavHost` 已经完整组合、可见、而且首页已经在发请求了。
 * 这里用的是 `if/else`：未解锁时 `content()` **根本不会被调用**，于是没有
 * ViewModel、没有请求、没有详情页 / 阅读器。
 *
 * ## 三个分支对应 `AppLockState` 的三态
 *
 * - [AppLockState.Unknown] —— DataStore 还没读回来。**什么都不渲染**。这一态如果
 *   当成「没设锁」，冷启动就会先亮一帧首页内容再盖锁屏。
 * - [AppLockState.Off] —— 确实没设锁，直接进。
 * - [AppLockState.On] —— 看 [LockViewModel.unlocked]。
 *
 * ⚠️ **三个分支都写在一个 `when` 里，而 `content()` 只出现一次。** 见下面那段注释：
 * 让 `Off` 和 `On` 各自调一次 `content()`，状态一变整个内容就被拆掉重建。
 *
 * @param onExit 输错满 5 次时调用。由宿主传进来（`finish()`），门本身不持有 Activity。
 */
@Composable
fun AppLockGate(
    container: AppContainer,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val viewModel: LockViewModel = viewModel()
    // ⚠️ 读的是**冷启动快照**（`AppContainer.lockStateAtLaunch`），不是实时的 `lockStore.state`。
    // 实时值会让下面的 `when` 分支在用户拨设置页那个开关时翻一次，
    // Compose 把整个 `content()` 拆掉重建 —— 表现就是「一开/一关启动密码，应用刷新一遍」。
    // 运行时改的锁一律**下次冷启动生效**，和「启动时检查代理」同一套。
    val state by container.lockStateAtLaunch.collectAsStateWithLifecycle()
    val biometric = rememberBiometricUnlock()

    // 离开超过 LOCK_AFTER_MS 再回来 → 重新上锁。
    //
    // ⚠️ 是 `ON_START` 才判、而不是 `ON_STOP` 就锁 —— 后者会把 1 分钟宽限取消掉。
    // 代价是这段时间里概览（最近任务）可能拍到上锁前的画面；那个由「隐藏内容于
    // 最近任务」兜底（默认开），不在这里偷偷覆盖用户的显式选择。
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        var leftAt = 0L
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> leftAt = SystemClock.elapsedRealtime()
                Lifecycle.Event.ON_START -> {
                    val away = SystemClock.elapsedRealtime() - leftAt
                    if (leftAt != 0L && away > LOCK_AFTER_MS) viewModel.relock()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val on = state as? AppLockState.On

    Box(modifier.fillMaxSize()) {
        // ⚠️ `content()` **只能有这一个调用点**。写成
        // `when (state) { Off -> content(); is On -> if (unlocked) content() else LockScreen() }`
        // 会让 `Off` 与 `On` 落在两个不同的分支组里：状态一变，整个内容就被拆掉重建。
        when {
            // 还没读回来 —— 空着。主题那层 Surface 已经铺了底色，看起来就是启动闪一下
            state == AppLockState.Unknown -> Unit

            on != null && !viewModel.unlocked -> LockScreen(
                viewModel = viewModel,
                credential = on.credential,
                onExit = onExit,
                biometric = biometric,
                // ⚠️ 取快照里的那一份，**不要**另订阅 `lockStore.biometricEnabled`：
                // 两条独立的异步读会让锁屏在指纹开关还没落地时先组合一次，
                // 那次采样会把默认解锁方式定死成密码。
                biometricEnabled = on.biometricEnabled,
            )

            else -> content()
        }
    }
}
