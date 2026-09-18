package com.wnacgreader.app.ui.lock

import android.os.SystemClock
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
    val state by container.lockStore.state
        .collectAsStateWithLifecycle(initialValue = AppLockState.Unknown)
    val biometricEnabled by container.lockStore.biometricEnabled
        .collectAsStateWithLifecycle(initialValue = false)
    val biometric = rememberBiometricUnlock()

    /**
     * 首帧读回来之前先不管；**第一次**拿到确定值只记一笔，之后再变就是用户在现场改的。
     *
     * 为什么需要这个：用户在设置里**刚设好**密码时，`state` 会从 `Off` 变成 `On`。
     * 不特殊处理的话 `unlocked` 还是 false，门会当场把刚设完密码的用户锁在外面 ——
     * 明明他一秒前还在用这个 App。运行期间发生的状态变化一律当成「他自己改的」。
     */
    var initialStateResolved by remember { mutableStateOf(false) }
    LaunchedEffect(state) {
        if (state == AppLockState.Unknown) return@LaunchedEffect
        if (initialStateResolved) viewModel.markUnlocked() else initialStateResolved = true
    }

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

    Box(modifier.fillMaxSize()) {
        when (val current = state) {
            // 还没读回来 —— 空着。主题那层 Surface 已经铺了底色，看起来就是启动闪一下
            AppLockState.Unknown -> Unit

            AppLockState.Off -> content()

            is AppLockState.On ->
                if (viewModel.unlocked) {
                    content()
                } else {
                    LockScreen(
                        viewModel = viewModel,
                        credential = current.credential,
                        onExit = onExit,
                        biometric = biometric,
                        biometricEnabled = biometricEnabled,
                    )
                }
        }
    }
}
