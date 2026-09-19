package com.wnacgreader.app.ui.proxy

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wnacgreader.app.data.net.ProxyStatus
import com.wnacgreader.app.data.net.detectProxy
import com.wnacgreader.app.data.net.shouldWarn
import com.wnacgreader.app.di.AppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 门禁的四态。**`Unknown` 和 `Warn` 必须分开** —— 见下。
 */
private enum class GateState {
    /** 还不知道（配置没读回来 / 检测没回来）。**什么都不渲染**。 */
    Unknown,

    /** 放行。 */
    Allowed,

    /** 测出来确实没开代理 —— 这才是要拦的那一态。 */
    Warn,
}

/**
 * 启动代理检测的门。
 *
 * ## 它**替换**内容，不是盖在上面
 *
 * 同 `AppLockGate`：未放行时 `content()` **根本不会被调用**，于是 `AppNavHost`
 * 不组合、没有 ViewModel、没有请求。`AppNav.kt` 里那个 `workModeAsked` 是反例 ——
 * 它是盖在**已经完整组合、首页已经在发请求**的内容上的一层 `AlertDialog`，
 * `docs/changes/app-lock.md` 点名批评过，不要照抄。
 *
 * ## ⚠️ `Unknown` 和 `Warn` 分开是这里最容易写错的地方
 *
 * 有两个「还不知道」的状态：DataStore 里那个开关还没读回来、代理检测还没返回。
 * 这两个都**不能**放行（会先亮一帧首页再被盖住，就是 `app-lock.md` 记的
 * `AppLockState.Unknown` 那个坑），也**不能**当成 `Warn`（会在没开这个功能的
 * 用户面前弹一个他们没要求过的全屏提醒）。
 *
 * ## 检测只做一次
 *
 * `LaunchedEffect(enabled)` 的 key 是开关本身，所以整个进程里检测最多跑两次
 * （一次是配置读回来、值为 true 时）。用户点「仍然继续」后 [ProxyGateViewModel.confirmed]
 * 生效，状态机直接落到 `Allowed`，**不会**再测。切后台再回来不重触发 —— 原因见 ViewModel。
 *
 * @param onExit 「退出应用」按钮和被拦时的返回键都走它。门本身不持有 Activity。
 */
@Composable
fun ProxyGate(
    container: AppContainer,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val viewModel: ProxyGateViewModel = viewModel()
    val context = LocalContext.current

    // ⚠️ 初值必须是 null（「还没读回来」），不能是 false —— 那等于替用户先决定「功能没开」。
    val enabled by container.settings.proxyGuard
        .collectAsStateWithLifecycle<Boolean?>(initialValue = null)

    var status by remember { mutableStateOf<ProxyStatus?>(null) }
    LaunchedEffect(enabled) {
        status = if (enabled == true) {
            // 会走 binder，不能在主线程上问
            withContext(Dispatchers.IO) { detectProxy(context) }
        } else {
            null
        }
    }

    val gate = when {
        enabled == null -> GateState.Unknown           // 配置还没读回来
        enabled == false -> GateState.Allowed          // 功能没开（默认）
        viewModel.confirmed -> GateState.Allowed       // 这次进程已经确认过
        status == null -> GateState.Unknown            // 检测还没回来
        shouldWarn(enabled = true, status = status!!) -> GateState.Warn
        else -> GateState.Allowed
    }

    // 补下载队列。原调用点在 `App.onCreate`，挪到这里是为了让它排在用户选择之后 ——
    // 否则冷启动时排队中的下载会在用户还没点之前就开始发图片请求。
    // `bootstrapDownloads` 自己带一次性护栏，配置变更导致这里重跑也没关系。
    LaunchedEffect(gate) {
        if (gate == GateState.Allowed) container.bootstrapDownloads()
    }

    Box(modifier.fillMaxSize()) {
        when (gate) {
            // 空着。主题那层 Surface 已经铺了底色，看起来就是启动闪一下
            GateState.Unknown -> Unit
            GateState.Allowed -> content()
            GateState.Warn -> ProxyWarningScreen(
                onExit = onExit,
                onContinue = viewModel::confirm,
            )
        }
    }
}
