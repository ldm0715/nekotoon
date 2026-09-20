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
import com.wnacgreader.app.ui.common.SettingsCardPosition
import com.wnacgreader.app.ui.common.SettingsContentCard
import com.wnacgreader.app.ui.common.SettingsGroup
import com.wnacgreader.app.ui.common.SettingsOptionRow
import com.wnacgreader.app.ui.common.SettingsSwitchRow
import com.wnacgreader.app.ui.theme.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 设置流程走到哪一步了。 */
private enum class Stage {
    /** 已设置：先验证当前凭据。 */
    VERIFY,

    /** 选择解锁方式。 */
    CHOOSE,

    /** 首次输入。 */
    ENTER,

    /** 二次输入确认。 */
    CONFIRM,
}

/**
 * 启动密码的设置流程。整页自成一级（`SettingsSection.APP_LOCK`），自带顶栏。
 *
 * ⚠️ **已设置过时必须先验证原凭据** —— 否则持有已解锁设备者可直接进入设置关闭该锁；
 * 连续失败 5 次退出本页。整个流程仅在最后一步落盘，返回键一律直接退出。
 *
 * @param current 当前凭据；`null` 表示尚未设置。
 * @param onSave [secret] 为 PIN 原文，或手势的 [encodePattern] 结果。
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

    /** 正在计算哈希。PBKDF2 为同步阻塞，期间需阻止重复提交。 */
    var verifying by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    BackHandler(onBack = onBack)

    fun clearInput() {
        pin = ""
        path = emptyList()
    }

    /** 单次输入完成。PIN 满六位与手势抬手均进入此处。 */
    fun accept(secret: String) {
        when (stage) {
            Stage.VERIFY -> {
                // ⚠️ **不得在此直接调用 `verify(...)`**：PBKDF2 为同步阻塞，在主线程执行
                // 会造成数百毫秒的 UI 冻结，须交由 `Dispatchers.Default` 处理。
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
                    // 哈希在 SettingsViewModel 中计算，已切换至 `Dispatchers.Default`
                    onSave(method, secret)
                } else {
                    // 不一致时退回第一步：仅清除确认输入会使用户无法判断出错的是哪一遍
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
            // ⚠️ 弱口令仅在**设置新密码**时拦截：该规则为后续新增，验证旧密码时拦截会
            // 导致既有的弱口令无法再修改。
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
            // 输入步骤内容居中，使视线落在输入区；「选择方式」步骤为顶对齐列表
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

                // 提示区固定高度：有无错误时高度一致，否则出错时整块内容会跳动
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
 * 选择解锁方式。版式同 `ThemeSection`：**一行一张卡，卡间 2dp**。
 *
 * 「方式」与「指纹」分为两组：前者是主凭据（必需、二选一），后者是从属的快捷方式
 * （可选）；并入同一组会被读作三个平级选项。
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
    Column(
        modifier = Modifier
            .fillMaxSize()
            // 左右 16dp 由**页面**提供，卡片自身不带
            .padding(horizontal = Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.xxl),
    ) {
        SettingsGroup {
            SettingsCard(SettingsCardPosition.FIRST) {
                SettingsOptionRow(
                    title = "数字密码",
                    description = "六位数字。不能是全同或连号。",
                    selected = current?.lockMethod == LockMethod.PIN,
                    onClick = { onPick(LockMethod.PIN) },
                )
            }
            SettingsCard(SettingsCardPosition.LAST) {
                SettingsOptionRow(
                    title = "手势密码",
                    description = "九宫格，至少连 $PATTERN_MIN_DOTS 个点。",
                    selected = current?.lockMethod == LockMethod.PATTERN,
                    onClick = { onPick(LockMethod.PATTERN) },
                )
            }
        }

        // 指纹仅在**已设置主凭据**时有效，且任何情况下都不能作为唯一凭据
        if (current != null && biometricAvailable) {
            SettingsGroup {
                SettingsCard(SettingsCardPosition.SINGLE) {
                    SettingsSwitchRow(
                        title = "指纹解锁",
                        subtitle = "开锁屏时优先停在指纹那一栏；识别不了随时可以切回主密码。",
                        checked = biometricEnabled,
                        onCheckedChange = onBiometricChange,
                    )
                }
            }
        }

        if (current != null) {
            SettingsGroup {
                SettingsContentCard(position = SettingsCardPosition.SINGLE) {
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
