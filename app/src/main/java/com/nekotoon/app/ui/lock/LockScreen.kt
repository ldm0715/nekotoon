package com.nekotoon.app.ui.lock

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Gesture
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withStateAtLeast
import com.nekotoon.app.data.prefs.LockCredential
import com.nekotoon.app.data.prefs.LockMethod
import com.nekotoon.app.ui.common.CapsuleSegmentedButton
import com.nekotoon.app.ui.common.SegmentOption
import com.nekotoon.app.ui.theme.Sizes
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
 * ## 版式跟着空态 / 错误态的那副骨架
 *
 * **图形（64dp）→ 主句 → 说明 → 内容**，同 `StateLayout`（见 `ui-design.md` 第七节）：
 * 这一屏本来就是「整屏居中一块内容」。宽度上限 [Sizes.LockContentWidth] 由分段控件、
 * 数字键盘、九宫格三处共用，它们不会各宽一截。
 *
 * ## 生物识别和主凭据是**平级的两个选项**，可随时切换
 *
 * 同时开了生物识别和密码时，顶上给一个分段控件让用户自己选走哪条 —— 不是
 * 「先弹生物识别、失败了再退回密码」那种隐式顺序。两条路**任一通过就进**，
 * 不做两步验证：这是个「锁」，不是「二次确认」。
 *
 * 分段控件走全 App 唯一那条实现（`ui/common/SegmentedButton.kt` 的
 * `CapsuleSegmentedButton`），同设置页那几行。
 *
 * **默认停在生物识别那一侧**（开了它时），用户点了分段控件才改。
 *
 * 没有开生物识别时这个控件整个不出现，只剩主凭据那一条路。
 *
 * ⚠️ 称呼（指纹 / 人脸）取自 [BiometricUnlock.kind]，即**硬件特征**，
 * 不代表实际用哪一种 —— 见那个枚举的说明。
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
    // 让它跟着抖动的话，下面 `mode` 会跟着翻，生物识别弹窗被反复弹出来。
    // ⚠️ 两个 `val` 分开写 —— 塞进 `&&` 会变成**有条件调用 `remember`**。
    val biometricAvailable = remember(biometric) { biometric?.isAvailable() == true }
    val biometricKind = remember(biometric) { biometric?.kind }
    // 只在 `canUseBiometric` 时显示；那时 `kind` 必然非空，兜底只是为了让类型简单
    val bioNoun = (biometricKind ?: BiometricKind.OTHER).noun
    val canUseBiometric = biometricEnabled && biometricAvailable

    // 默认停在生物识别那一边：开了它的人就是不想每次打字。
    // 没开时只能是主凭据，分段控件也随之隐藏。
    //
    // ⚠️ `picked` 只记**用户显式**的点击，默认值靠上面两行派生出来，不落进 state。
    // 一次性采样（`remember { mutableStateOf(if (canUseBiometric) ...) }`）会把
    // 「开关还没读回来」的那一帧永久定死成密码，之后再也不会弹。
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

    /** 弹生物识别。**必须等 Activity 到 RESUMED** —— 见下面那段注释。 */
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

    // 进锁屏、或者切到生物识别那一栏，就弹一次。
    LaunchedEffect(mode, canUseBiometric) {
        if (mode != UnlockMode.BIOMETRIC || !canUseBiometric) return@LaunchedEffect
        promptOrFail()
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize().padding(horizontal = Spacing.lg),
        contentAlignment = Alignment.Center,
    ) {
        // 矮屏档收两样：键盘 / 九宫格**共用的宽度上限**收一档（键与键之间不至于散开），
        // 再给它们一个高度上限（横屏塞不下）。
        // 两个触发条件各有各的理由（见两个 token）：**不够高**是为了塞得下（横屏下
        // 不收这一屏约 670dp 高、比 666dp 的窗口还高，居中之后最后一行正好压在系统栏上），
        // **够宽**是为了不摊开（平板竖屏 711dp，最下一行离拇指太远）。
        // ⚠️ 图标与各段间距**不动** —— 一开始连它们一起收，整屏挤成一团，退回来了。
        val tight = maxHeight < Sizes.LockRoomyMin || maxWidth >= Sizes.LockWideMin
        // 分段控件 / 键盘 / 九宫格共用这一个宽度上限，收的时候一起收（不能各宽一截）
        val contentWidth =
            if (tight) Sizes.LockContentWidthTight else Sizes.LockContentWidth
        // 上面那一摞的高度：图标 + 标题 + 可选的分段控件 + 提示区 + 圆点（逐项对着下面的子项）
        val chrome = Sizes.EmptyArtwork + Spacing.md + rememberTitleLineHeight() + Spacing.lg +
            (if (canUseBiometric) Sizes.ChipHeight + Spacing.lg else 0.dp) +
            Sizes.LockHintHeight + Spacing.md + Sizes.PinDot + Spacing.xl
        val inputMax = if (tight) lockInputMaxHeight(maxHeight, chrome) else Dp.Infinity

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = Icons.Outlined.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(Sizes.EmptyArtwork),
            )
            Spacer(Modifier.height(Spacing.md))
            Text(
                text = when {
                    mode == UnlockMode.BIOMETRIC -> "验证${bioNoun}以进入"
                    usePattern -> "绘制解锁手势"
                    else -> "输入启动密码"
                },
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Spacer(Modifier.height(Spacing.lg))

            // 两条路都在时才给选择器。只有一条路时摆一个只有一个选项的分段控件很蠢。
            if (canUseBiometric) {
                CapsuleSegmentedButton(
                    options = listOf(
                        SegmentOption(
                            label = bioNoun,
                            value = UnlockMode.BIOMETRIC,
                            // 只有人脸硬件时才换图标；认不出的那种沿用指纹图形
                            icon = if (biometricKind == BiometricKind.FACE) {
                                Icons.Outlined.Face
                            } else {
                                Icons.Outlined.Fingerprint
                            },
                        ),
                        // 主凭据的文案有三种可能（密码 / 手势），图标跟着文案走 ——
                        // 「手势」对应九宫格连线，是个划过的弧线。
                        SegmentOption(
                            label = credentialLabel,
                            value = UnlockMode.CREDENTIAL,
                            icon = if (usePattern) Icons.Outlined.Gesture else Icons.Outlined.Password,
                        ),
                    ),
                    selectedValue = mode,
                    onOptionSelected = { next ->
                        // 提示属于生物识别那一路：切走就把它清掉，免得回头还挂着上一次的报错
                        biometricHint = null
                        picked = next
                    },
                    modifier = Modifier.fillMaxWidth().widthIn(max = contentWidth),
                )
                Spacer(Modifier.height(Spacing.lg))
            }

            // 提示区占固定高度：有没有错误都一样高，否则出错时整块内容会上下跳
            Column(
                modifier = Modifier.fillMaxWidth().height(Sizes.LockHintHeight),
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
                // 剩余次数只在主凭据那一边显示 —— 生物识别失败是系统自己管的，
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
                LockDiscButton(onClick = {
                    biometricHint = null
                    scope.launch { promptOrFail() }
                }) {
                    Icon(
                        imageVector = if (biometricKind == BiometricKind.FACE) {
                            Icons.Filled.Face
                        } else {
                            Icons.Filled.Fingerprint
                        },
                        contentDescription = "重试$bioNoun",
                        tint = MaterialTheme.colorScheme.onSurface,
                        // 四档图标里最大的一档；这枚图形是那一格的唯一内容，24dp 撑不住
                        modifier = Modifier.size(Sizes.IconEmpty),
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
                    modifier = Modifier
                        .widthIn(max = contentWidth)
                        .heightIn(max = inputMax),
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
                    modifier = Modifier
                        .widthIn(max = contentWidth)
                        .heightIn(max = inputMax),
                )
            }
        }
    }
}
