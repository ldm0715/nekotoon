package com.nekotoon.app.ui.lock

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nekotoon.app.data.prefs.AppLockState
import com.nekotoon.app.di.AppContainer
import com.nekotoon.app.ui.nav.blockTouches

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
 * ## 冷启动是**替换**内容，重新上锁只是**盖住**内容 ★
 *
 * 冷启动未解锁时 `content()` **不能被调用**：已有的 `WorkModeDialog` 不能照抄 ——
 * 那是个 `AlertDialog`，底下 `AppNavHost` 已经完整组合、可见、而且首页已经在发请求了。
 * 所以第一次解锁之前，这里连 ViewModel、请求、详情页、阅读器都不存在。
 *
 * ⚠️ 但**解锁过一次之后，重新上锁不许再把内容拆掉**。`AppNavHost` 一旦离开组合，
 * 它里面的 `rememberNavController` / `rememberPagerState` 和四个 tab 的滚动位置
 * 全部销毁 —— 表现就是「切出去超过 1 分钟回来，验完生物识别发现自己回到了首页」，
 * 阅读进度、导航栈全没了。1 分钟宽限本来只是个防旁人的措施，不该有这种代价。
 *
 * 判据是 [LockViewModel.unlockedOnce]（本次进程解锁过），不是 `unlocked`：
 * 后者在上锁时又会变回 false。冷启动那一次两者都是 false，于是照旧不组合内容。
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

    // 要露锁屏的那一态（`null` = 这一帧不锁）。`unlockedOnce` 的用法见类头。
    val lockedOn = (state as? AppLockState.On)?.takeIf { !viewModel.unlocked }

    Box(modifier.fillMaxSize()) {
        // ⚠️ `content()` **只能有这一个调用点**，条件也只能在这一个 `if` 上。
        // 改成 `when (state) { Off -> content(); is On -> ... }` 会让 `Off` 与 `On`
        // 落在两个不同的分支组里，状态一变整个内容就被拆掉重建。
        if (state != AppLockState.Unknown && (viewModel.unlockedOnce || lockedOn == null)) {
            content()
        }

        if (lockedOn != null) {
            LockScreen(
                viewModel = viewModel,
                credential = lockedOn.credential,
                onExit = onExit,
                // ⚠️ 盖住只是画面上的事，两个后果都得自己兜：
                // 1. 下面那层还在画，而 `LockScreen` 自己不铺底 —— 不铺就会漏出来；
                // 2. 命中测试照旧会落到底下那些按钮上 —— 必须消费掉 DOWN
                //    （`LockScreen` 停在生物识别那一栏时整屏几乎没有可点区域，尤其明显）。
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.background)
                    .blockTouches(),
                // ⚠️ 取快照里的那一份，**不要**另订阅 `lockStore.biometricEnabled`：
                // 两条独立的异步读会让锁屏在生物识别开关还没落地时先组合一次，
                // 那次采样会把默认解锁方式定死成密码。
                biometric = biometric,
                biometricEnabled = lockedOn.biometricEnabled,
            )
        }
    }
}
