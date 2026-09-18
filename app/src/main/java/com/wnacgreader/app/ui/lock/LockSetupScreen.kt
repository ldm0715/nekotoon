package com.wnacgreader.app.ui.lock

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wnacgreader.app.data.prefs.LockCredential
import com.wnacgreader.app.data.prefs.LockMethod
import com.wnacgreader.app.data.prefs.PATTERN_MIN_DOTS
import com.wnacgreader.app.data.prefs.PIN_LENGTH
import com.wnacgreader.app.data.prefs.PatternError
import com.wnacgreader.app.data.prefs.PinError
import com.wnacgreader.app.data.prefs.encodePattern
import com.wnacgreader.app.data.prefs.patternError
import com.wnacgreader.app.data.prefs.pinError
import com.wnacgreader.app.data.prefs.verify
import com.wnacgreader.app.ui.common.AppTopBar
import com.wnacgreader.app.ui.common.SecondaryButton
import com.wnacgreader.app.ui.common.SettingsCard
import com.wnacgreader.app.ui.settings.ChoiceRow
import com.wnacgreader.app.ui.settings.SwitchRow
import com.wnacgreader.app.ui.theme.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 设置流程走到哪一步了。 */
private enum class Stage {
    /** 已经设过：先验当前凭据。 */
    VERIFY,

    /** 选方式。 */
    CHOOSE,

    /** 输第一遍。 */
    ENTER,

    /** 再输一遍确认。 */
    CONFIRM,
}

/**
 * 启动密码的设置流程。整页自成一级（`SettingsSection.APP_LOCK`），自带顶栏。
 *
 * ## 版式照 `ThemeSection` / `WorkModeSection`
 *
 * 选项行**必须装在 `SettingsCard` 里** —— M3 的设置列表是成组的行放在一个容器里，
 * 裸铺在页面灰底上就是一堆悬空的文字（`SettingsCard` 的 KDoc 专门写了这一条）。
 * 「选方式」和「指纹」是两组不同的语义，所以是两张卡。
 *
 * ## 已设过就必须先验旧的
 *
 * 没有这一步的话，任何拿到**已解锁手机**的人都能进设置把这个锁关掉 ——
 * 那这个功能就只剩下"防自己"了。验证不过 5 次直接退出这一页，
 * 和锁屏那边同一个数量级。
 *
 * ## 中途返回 = 丢弃
 *
 * 整个流程只有**最后一步**才落盘。所以返回键一律直接退出，没有半保存状态 ——
 * 同这个 App 里所有弹层的「取消即丢弃」惯例。
 *
 * @param current 当前凭据；`null` = 还没设过。
 * @param onSave [secret] 是 PIN 原文，或手势的 [encodePattern] 结果。
 */
@Composable
fun LockSetupScreen(
    current: LockCredential?,
    biometricEnabled: Boolean,
    onSave: (method: LockMethod, secret: String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    biometric: BiometricUnlock? = null,
    onBiometricChange: (Boolean) -> Unit = {},
    onDisable: () -> Unit = {},
) {
    var stage by remember { mutableStateOf(if (current == null) Stage.CHOOSE else Stage.VERIFY) }
    var method by remember { mutableStateOf(current?.lockMethod ?: LockMethod.PIN) }
    var pin by remember { mutableStateOf("") }
    var path by remember { mutableStateOf(emptyList<Int>()) }
    var firstSecret by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var verifyLeft by remember { mutableIntStateOf(MAX_ATTEMPTS) }
    var confirmDisable by remember { mutableStateOf(false) }

    /** 正在算哈希。PBKDF2 是同步阻塞的，期间要挡住重复提交。 */
    var verifying by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    BackHandler(onBack = onBack)

    fun clearInput() {
        pin = ""
        path = emptyList()
    }

    /** 一遍输入完成。PIN 满六位、手势抬手都走这里。 */
    fun accept(secret: String) {
        when (stage) {
            Stage.VERIFY -> {
                // ⚠️ **不能在这里直接 `verify(...)`**。PBKDF2 是同步阻塞的，
                // 在主线程上跑会把 UI 冻住几百毫秒 —— 表现就是"输完密码卡一下"。
                // 锁屏那边（`LockViewModel.submit`）一直是丢到 `Dispatchers.Default` 的，
                // 这一页漏了同样的处理。
                if (current == null || verifying) return
                verifying = true
                scope.launch {
                    val ok = withContext(Dispatchers.Default) { verify(current, secret) }
                    verifying = false
                    if (ok) {
                        error = null
                        clearInput()
                        stage = Stage.CHOOSE
                    } else {
                        verifyLeft -= 1
                        clearInput()
                        if (verifyLeft <= 0) onBack() else error = "密码不对，还可以试 $verifyLeft 次"
                    }
                }
            }

            Stage.ENTER -> {
                firstSecret = secret
                clearInput()
                error = null
                stage = Stage.CONFIRM
            }

            Stage.CONFIRM -> {
                if (secret == firstSecret) {
                    // 哈希在 SettingsViewModel 里算，那边已经丢到 Default 上了
                    onSave(method, secret)
                } else {
                    // 不一致就退回第一步重来 —— 只清确认那一次的话，用户会分不清
                    // 到底哪一遍打错了
                    clearInput()
                    firstSecret = null
                    stage = Stage.ENTER
                    error = "两次输入不一样，重新来一遍"
                }
            }

            Stage.CHOOSE -> Unit
        }
    }

    fun submitPin() {
        if (verifying || pin.length < PIN_LENGTH) return
        val problem = pinError(pin)
        if (problem != null && stage != Stage.VERIFY) {
            // ⚠️ 弱口令只在**设置新密码**时拦。验证旧密码时不能拦 ——
            // 规则是后来才加的，老密码可能正好踩中，那就再也改不掉了。
            clearInput()
            error = problem.message()
            return
        }
        accept(pin)
    }

    fun submitPattern() {
        if (verifying) return
        val dots = path
        if (dots.isEmpty()) return
        val problem = patternError(dots)
        if (problem != null && stage != Stage.VERIFY) {
            clearInput()
            error = problem.message()
            return
        }
        accept(encodePattern(dots))
    }

    Column(modifier.fillMaxSize()) {
        AppTopBar(onBack = onBack, title = "启动密码")

        if (stage == Stage.CHOOSE) {
            ChooseStage(
                current = current,
                biometricEnabled = biometricEnabled,
                biometricAvailable = biometric?.isAvailable() == true,
                onPick = { picked ->
                    method = picked
                    clearInput()
                    error = null
                    stage = Stage.ENTER
                },
                onBiometricChange = onBiometricChange,
                onDisable = { confirmDisable = true },
            )
        } else {
            // 输入那几步把内容居中，视线落在输入区上；「选方式」那一步是顶对齐的列表
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = Spacing.lg),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = stage.title(method),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )

                // 提示区占固定高度：有没有错误都一样高，否则出错时整块内容会跳一下
                Column(
                    modifier = Modifier.height(56.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (verifying) {
                        Spacer(Modifier.height(Spacing.sm))
                        Text(
                            text = "验证中…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                    error?.let {
                        Spacer(Modifier.height(Spacing.sm))
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                if (method == LockMethod.PATTERN) {
                    PatternLock(
                        path = path,
                        onPathChange = { path = it },
                        onFinish = ::submitPattern,
                        enabled = !verifying,
                    )
                } else {
                    PinDots(filled = pin.length, error = error != null)
                    Spacer(Modifier.height(Spacing.xl))
                    PinPad(
                        onDigit = { digit ->
                            if (pin.length < PIN_LENGTH) {
                                pin += digit
                                submitPin()
                            }
                        },
                        onBackspace = {
                            pin = pin.dropLast(1)
                            error = null
                        },
                        enabled = !verifying,
                    )
                }
            }
        }
    }

    if (confirmDisable) {
        AlertDialog(
            onDismissRequest = { confirmDisable = false },
            title = { Text("关闭启动密码？") },
            text = { Text("关掉之后，打开应用不再需要验证。指纹解锁的开关也一起清掉。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDisable = false
                    onDisable()
                }) { Text("关闭") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDisable = false }) { Text("取消") }
            },
        )
    }
}

/**
 * 选解锁方式。版式同 `ThemeSection`：**一组行共用一张卡**。
 *
 * 「方式」和「指纹」分成两张卡，因为它们是两件事 —— 前者是主凭据（必需、二选一），
 * 后者是快捷方式（可选、从属于主凭据）。塞进同一张卡会读成"三个平级选项"。
 */
@Composable
private fun ChooseStage(
    current: LockCredential?,
    biometricEnabled: Boolean,
    biometricAvailable: Boolean,
    onPick: (LockMethod) -> Unit,
    onBiometricChange: (Boolean) -> Unit,
    onDisable: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        SettingsCard(modifier = Modifier.padding(top = Spacing.sm)) {
            ChoiceRow(
                title = "数字密码",
                description = "六位数字。不能是全同或连号。",
                selected = current?.lockMethod == LockMethod.PIN,
                onClick = { onPick(LockMethod.PIN) },
                showDivider = true,
            )
            ChoiceRow(
                title = "手势密码",
                description = "九宫格，至少连 $PATTERN_MIN_DOTS 个点。",
                selected = current?.lockMethod == LockMethod.PATTERN,
                onClick = { onPick(LockMethod.PATTERN) },
            )
        }

        // 指纹只在**已经设了主凭据**时才有意义，而且没有任何一种情况能让它当唯一凭据
        if (current != null && biometricAvailable) {
            SettingsCard(modifier = Modifier.padding(top = Spacing.xl)) {
                SwitchRow(
                    title = "指纹解锁",
                    description = "开锁屏时优先停在指纹那一栏；识别不了随时可以切回主密码。",
                    checked = biometricEnabled,
                    onCheckedChange = onBiometricChange,
                )
            }
        }

        if (current != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(Spacing.lg),
            ) {
                SecondaryButton(
                    onClick = onDisable,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("关闭启动密码")
                }
            }
        }
    }
}

private fun Stage.title(method: LockMethod): String = when (this) {
    Stage.VERIFY -> if (method == LockMethod.PATTERN) "先画出当前手势" else "先输入当前密码"
    Stage.CHOOSE -> "选择解锁方式"
    Stage.ENTER -> if (method == LockMethod.PATTERN) "画一个解锁手势" else "设置六位数字密码"
    Stage.CONFIRM -> if (method == LockMethod.PATTERN) "再画一遍确认" else "再输一遍确认"
}

private fun PinError.message(): String = when (this) {
    PinError.Length -> "要六位数字"
    PinError.NotDigits -> "只能是数字"
    PinError.AllSame -> "六位不能全一样"
    PinError.Sequential -> "不能用连号"
}

private fun PatternError.message(): String = when (this) {
    PatternError.TooShort -> "至少连 $PATTERN_MIN_DOTS 个点"
}
