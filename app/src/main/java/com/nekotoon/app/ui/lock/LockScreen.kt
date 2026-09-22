package com.nekotoon.app.ui.lock

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withStateAtLeast
import com.nekotoon.app.data.prefs.LockCredential
import com.nekotoon.app.data.prefs.LockMethod
import com.nekotoon.app.ui.theme.Spacing
import kotlinx.coroutines.launch

/** 解锁用哪条路。两者**任一通过就进**，不是"两步验证"。 */
private enum class UnlockMode { BIOMETRIC, CREDENTIAL }

/**
 * 锁屏。**冷启动时这一层出现意味着 `AppNavHost` 根本没有被组合** —— 没有 ViewModel、
 * 没有请求。这是它和 `WorkModeDialog` 最本质的区别（那个是盖在已经在跑的内容上的）。
 *
 * ⚠️ **但本次进程解锁过一次之后再上锁，内容只是在下面继续组合着。** 所以本屏
 * **自己不铺底色、也不挡触摸**，这两件事由 [AppLockGate] 通过 `modifier` 传进来 ——
 * 它才知道底下有没有东西。单独复用本屏时必须自己补上这两样。
 *
 * ## 指纹和主凭据是**平级的两个选项**，可随时切换
 *
 * 同时设了指纹和密码时，顶上给一个分段控件让用户自己选走哪条 —— 不是
 * 「先弹指纹、失败了再退回密码」那种隐式顺序。两条路**任一通过就进**，
 * 不做两步验证：这是个「锁」，不是「二次确认」。
 *
 * **默认停在指纹那一侧**（开了指纹时），用户点了分段控件才改。
 *
 * 没有开指纹时这个控件整个不出现，只剩主凭据那一条路。
 *
 * ## 没有「取消」出口
 *
 * 唯一的出路是验证通过。要离开只能按系统返回 / Home —— 那会走到 [AppLockGate]
 * 的 1 分钟宽限逻辑上，超时回来照样要验。
 *
 * ⚠️ **返回键必须由本屏自己接管**（[BackHandler]），不能放它落到下面去：
 * 首次解锁之后内容仍在组合里（见 [AppLockGate]），`AppNavHost` 和阅读器各自的
 * `BackHandler` 都还活着 —— 不管的话，在锁屏上按返回会在**看不见的地方**
 * 把二级页弹掉、把 tab 切回去，解锁后看到的就不是刚才那一页了。
 * 出口取 [onExit]，和加锁之前的行为一致（那时下面没组合，返回就是退出应用）。
 */
@Composable
fun LockScreen(
    viewModel: LockViewModel,
    credential: LockCredential,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    biometric: BiometricUnlock? = null,
    // 不给默认值：`false` 会让「忘了传」静默退成密码入口，正是这次要修的形态。
    biometricEnabled: Boolean,
) {
    val usePattern = credential.lockMethod == LockMethod.PATTERN
    val credentialLabel = if (usePattern) "手势" else "密码"
    // 记忆化：这里每次重组都会走到，而 `isAvailable()` 是一次到 BIOSERVICE 的 binder 调用。
    // 让它跟着抖动的话，下面 `mode` 会跟着翻，指纹被反复弹出来。
    // ⚠️ 两个 `val` 分开写 —— 塞进 `&&` 会变成**有条件调用 `remember`**。
    val biometricAvailable = remember(biometric) { biometric?.isAvailable() == true }
    val canUseBiometric = biometricEnabled && biometricAvailable

    // 默认停在指纹那一边：开了指纹的人就是不想每次打字。
    // 没开指纹时只能是主凭据，分段控件也随之隐藏。
    //
    // ⚠️ `picked` 只记**用户显式**的点击，默认值靠上面两行派生出来，不落进 state。
    // 一次性采样（`remember { mutableStateOf(if (canUseBiometric) ...) }`）会把
    // 「指纹开关还没读回来」的那一帧永久定死成密码，之后再也不会弹指纹。
    var picked by remember { mutableStateOf<UnlockMode?>(null) }
    val mode =
        if (picked == UnlockMode.CREDENTIAL || !canUseBiometric) UnlockMode.CREDENTIAL
        else UnlockMode.BIOMETRIC
    var biometricHint by remember { mutableStateOf<String?>(null) }

    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    // ⚠️ 接管返回键，理由见类头。注册顺序也重要：本屏由 [AppLockGate] 排在
    // `content()` **之后**组合，因此这条回调比内容里那些后注册、优先级更高。
    BackHandler { onExit() }

    /** 弹指纹。**必须等 Activity 到 RESUMED** —— 见下面那段注释。 */
    suspend fun promptOrFail() {
        // `BiometricPrompt` 内部是个 Fragment：在冷启动那一帧（还在 onStart）
        // 就调 `authenticate` 会抛 `IllegalStateException`。
        lifecycleOwner.lifecycle.withStateAtLeast(Lifecycle.State.RESUMED) {
            biometric?.authenticate(
                onSuccess = { viewModel.onBiometricSuccess() },
                onError = { message -> biometricHint = message },
            )
        }
    }

    // 进锁屏、或者切到指纹那一栏，就弹一次。
    LaunchedEffect(mode, canUseBiometric) {
        if (mode != UnlockMode.BIOMETRIC || !canUseBiometric) return@LaunchedEffect
        promptOrFail()
    }

    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = Spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Outlined.Lock,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(32.dp),
        )
        Spacer(Modifier.height(Spacing.md))
        Text(
            text = if (mode == UnlockMode.BIOMETRIC) {
                "验证指纹以进入"
            } else if (usePattern) {
                "绘制解锁手势"
            } else {
                "输入启动密码"
            },
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )

        Spacer(Modifier.height(Spacing.lg))

        // 两条路都在时才给选择器。只有一条路时摆一个只有一个选项的分段控件很蠢。
        if (canUseBiometric) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().widthIn(max = 260.dp)) {
                SegmentedButton(
                    selected = mode == UnlockMode.BIOMETRIC,
                    onClick = {
                        biometricHint = null
                        picked = UnlockMode.BIOMETRIC
                    },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    label = { Text("指纹") },
                )
                SegmentedButton(
                    selected = mode == UnlockMode.CREDENTIAL,
                    onClick = { picked = UnlockMode.CREDENTIAL },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    label = { Text(credentialLabel) },
                )
            }
            Spacer(Modifier.height(Spacing.lg))
        }

        // 提示区占固定高度：有没有错误都一样高，否则出错时整块内容会上下跳
        Column(
            modifier = Modifier.height(56.dp).widthIn(min = 200.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val message = if (mode == UnlockMode.BIOMETRIC) biometricHint else viewModel.error
            message?.let {
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
            }
            // 剩余次数只在主凭据那一边显示 —— 指纹失败是系统自己管的，
            // 和「密码错了几次」不是同一个计数器
            if (mode == UnlockMode.CREDENTIAL && viewModel.attemptsLeft < MAX_ATTEMPTS) {
                Text(
                    text = "还可以试 ${viewModel.attemptsLeft} 次",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }

        Spacer(Modifier.height(Spacing.md))

        if (mode == UnlockMode.BIOMETRIC) {
            // 已经自动弹过了；这里是「刚才没识别出来 / 取消了」之后的重试入口
            Box(
                modifier = Modifier
                    .size(96.dp)
                    .clip(CircleShape)
                    .clickable {
                        biometricHint = null
                        scope.launch { promptOrFail() }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Fingerprint,
                    contentDescription = "重试指纹",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(64.dp),
                )
            }
            Spacer(Modifier.height(Spacing.sm))
            Text(
                text = "点一下重新验证",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (usePattern) {
            PatternLock(
                path = viewModel.path,
                onPathChange = viewModel::onPathChange,
                onFinish = { viewModel.onPatternFinish(credential, onExit) },
                enabled = !viewModel.verifying,
            )
        } else {
            PinDots(filled = viewModel.pin.length, error = viewModel.error != null)
            Spacer(Modifier.height(Spacing.xl))
            PinPad(
                onDigit = { digit ->
                    viewModel.onDigit(digit)
                    // 六位输满立刻提交，不另设确定键
                    viewModel.onPinComplete(credential, onExit)
                },
                onBackspace = viewModel::onBackspace,
                enabled = !viewModel.verifying,
            )
        }
    }
}
