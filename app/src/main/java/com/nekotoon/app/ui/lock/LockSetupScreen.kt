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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import com.nekotoon.app.data.prefs.LockCredential
import com.nekotoon.app.data.prefs.LockMethod
import com.nekotoon.app.data.prefs.PATTERN_MIN_DOTS
import com.nekotoon.app.data.prefs.PIN_LENGTH
import com.nekotoon.app.data.prefs.PatternError
import com.nekotoon.app.data.prefs.PinError
import com.nekotoon.app.data.prefs.encodePattern
import com.nekotoon.app.data.prefs.patternError
import com.nekotoon.app.data.prefs.pinError
import com.nekotoon.app.data.prefs.verify
import com.nekotoon.app.ui.common.AppTopBar
import com.nekotoon.app.ui.common.SettingsCard
import com.nekotoon.app.ui.common.SettingsCardPosition
import com.nekotoon.app.ui.common.SettingsGroup
import com.nekotoon.app.ui.common.SettingsOptionRow
import com.nekotoon.app.ui.common.SettingsSwitchRow
import com.nekotoon.app.ui.common.settingsCardPosition
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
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
 * 页面 = 顶上一个总开关 + 三种解锁方式（数字 / 手势 / 指纹），关掉总开关时后三行整块置灰。
 * 总开关代表「有没有锁」，所以在真正存下凭据之前它只是一段临时状态（[pendingEnable]）。
 *
 * ⚠️ **已设置过时必须先验证原凭据** —— 否则持有已解锁设备者可直接进入设置关闭该锁；
 * 连续失败 5 次退出本页。整个流程仅在最后一步落盘。
 * **保存成功后停在本页**（退回「选择解锁方式」）—— 紧接着常要做的是开指纹，
 * 弹回设置首页会逼用户重进一次、再验一遍旧凭据。
 * 返回键（顶栏箭头与系统键同源）先把流程往回退一步，退到「选择方式」再按才离开本页。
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

    /**
     * 总开关已打开、但还没设过凭据的中间态。
     *
     * 开关表达的是「有没有锁」，落到持久化上就是 [current] 是否存在。用户打开了开关却没挑
     * 解锁方式就退出，本页连同这个标记一起销毁，开关自然回到关闭 —— 不会留下
     * 「开关开着但没有密码」这种进不去的状态。
     */
    var pendingEnable by remember { mutableStateOf(false) }
    val lockEnabled = current != null || pendingEnable

    // 凭据一旦落地，临时标记就该交还 —— 保存成功后停在本页，若它还留着 true，
    // 在同一趟会话里回头关掉锁时 `lockEnabled` 会靠它撑着，开关卡在打开位置。
    LaunchedEffect(current) { if (current != null) pendingEnable = false }

    /** 正在计算哈希。PBKDF2 为同步阻塞，期间需阻止重复提交。 */
    var verifying by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun clearInput() {
        pin = ""
        path = emptyList()
    }

    /**
     * 返回。**先把设置流程往回退一步，退到头才离开本页。**
     *
     * 输入到一半按返回直接弹掉整个 `settings/app-lock`，用户会掉回设置首页 ——
     * 想改个解锁方式就得从头再进来一次。顶栏箭头与系统返回键共用这一个出口。
     *
     * [Stage.VERIFY] 不退：退回去等于绕过「已设锁必须先验证旧凭据」。
     */
    fun back() {
        when (stage) {
            Stage.ENTER, Stage.CONFIRM -> {
                firstSecret = null
                clearInput()
                error = null
                stage = Stage.CHOOSE
            }

            Stage.VERIFY, Stage.CHOOSE -> onBack()
        }
    }

    BackHandler(onBack = { back() })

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
                    // 落盘是异步的，这里不等待：退回方式列表，选中态随后由 `current`
                    // 随 DataStore 回流补上（几十毫秒），不值得为它加一层「保存中」。
                    firstSecret = null
                    clearInput()
                    error = null
                    stage = Stage.CHOOSE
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
        AppTopBar(onBack = { back() }, title = "启动密码")

        if (stage == Stage.CHOOSE) {
            ChooseStage(
                current = current,
                lockEnabled = lockEnabled,
                onToggleEnabled = { want ->
                    when {
                        want -> pendingEnable = true
                        // 已经设过锁，关掉等于删除凭据，必须二次确认
                        current != null -> confirmDisable = true
                        else -> pendingEnable = false
                    }
                },
                biometricEnabled = biometricEnabled,
                biometricAvailable = biometric?.isAvailable() == true,
                onPick = { picked ->
                    method = picked
                    clearInput()
                    error = null
                    stage = Stage.ENTER
                },
                onBiometricChange = onBiometricChange,
            )
        } else {
            // 输入步骤内容居中，使视线落在输入区；「选择方式」步骤为顶对齐列表。
            //
            // ⚠️ 矮屏档与锁屏（`LockScreen`）同一套：不够高就收一档把键盘塞下，够宽就
            // 收一档免得摊开 —— 见 `Sizes.LockRoomyMin` / `Sizes.LockWideMin`。
            BoxWithConstraints(
                modifier = Modifier.fillMaxSize().padding(horizontal = Spacing.lg),
                contentAlignment = Alignment.Center,
            ) {
                val tight = maxHeight < Sizes.LockRoomyMin || maxWidth >= Sizes.LockWideMin
                // 与锁屏同一档：键盘 / 九宫格在矮屏下收窄，键与键之间不至于散开
                val contentWidth =
                    if (tight) Sizes.LockContentWidthTight else Sizes.LockContentWidth
                // 上面那一摞：标题 + 提示区 + 圆点（逐项对着下面的子项）。
                // 这一屏比锁屏少一个图标与分段控件，上限要按自己的账算 —— 按比例算
                // 会让它白白缩一截，看着「明明有空间却缩在下面」。
                val chrome = rememberTitleLineHeight() + Sizes.LockHintHeight +
                    Sizes.PinDot + Spacing.xl
                val inputMax = if (tight) lockInputMaxHeight(maxHeight, chrome) else Dp.Infinity

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = stage.title(method),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )

                    // 提示区固定高度：有无错误时高度一致，否则出错时整块内容会跳动
                    Column(
                        modifier = Modifier.fillMaxWidth().height(Sizes.LockHintHeight),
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
                            modifier = Modifier
                                .widthIn(max = contentWidth)
                                .heightIn(max = inputMax),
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
                            modifier = Modifier
                                .widthIn(max = contentWidth)
                                .heightIn(max = inputMax),
                        )
                    }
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
 * **分为两组**：总开关一组，三种解锁方式一组。开关是「这一页要不要锁」，
 * 下面三行是「用什么解锁」—— 同一组里放这两件事，四行会被读成平级的四个选项。
 *
 * @param lockEnabled 总开关。传 `false` 时下面三行整块置灰不可点。
 */
@Composable
private fun ChooseStage(
    current: LockCredential?,
    lockEnabled: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    biometricEnabled: Boolean,
    biometricAvailable: Boolean,
    onPick: (LockMethod) -> Unit,
    onBiometricChange: (Boolean) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            // 左右 16dp 由**页面**提供，卡片自身不带
            .padding(horizontal = Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.xxl),
    ) {
        SettingsGroup {
            SettingsCard(SettingsCardPosition.SINGLE) {
                SettingsSwitchRow(
                    title = "开启启动密码",
                    // ⚠️ 必须写明「下次启动才生效」：门禁读的是冷启动快照（见 `AppLockGate`），
                    // 本次会话内开关不会改变已经进来的这趟 —— 不写用户会以为它没生效。
                    subtitle = "打开应用时验证身份。下次启动才生效。",
                    checked = lockEnabled,
                    onCheckedChange = onToggleEnabled,
                )
            }
        }

        // 指纹那一行只在设备录了指纹时出现，故行数在运行期确定
        val rowCount = if (biometricAvailable) 3 else 2
        SettingsGroup {
            SettingsCard(settingsCardPosition(0, rowCount)) {
                SettingsOptionRow(
                    title = "数字密码",
                    description = "六位数字。不能是全同或连号。",
                    selected = current?.lockMethod == LockMethod.PIN,
                    enabled = lockEnabled,
                    onClick = { onPick(LockMethod.PIN) },
                )
            }
            SettingsCard(settingsCardPosition(1, rowCount)) {
                SettingsOptionRow(
                    title = "手势密码",
                    description = "九宫格，至少连 $PATTERN_MIN_DOTS 个点。",
                    selected = current?.lockMethod == LockMethod.PATTERN,
                    enabled = lockEnabled,
                    onClick = { onPick(LockMethod.PATTERN) },
                )
            }
            if (biometricAvailable) {
                SettingsCard(settingsCardPosition(2, rowCount)) {
                    SettingsSwitchRow(
                        title = "指纹解锁",
                        // 指纹只是快捷方式，**主凭据不能省**（见 `app-lock.md`）。
                        // ⚠️ 所以开关的启用条件是「真的存了凭据」，不是「总开关开着」——
                        // 后者在「刚打开总开关、还没挑方式」时也成立，会做出
                        // 「开着指纹却没有密码」这种说不通的状态。
                        subtitle = if (current != null) {
                            "使用设备录入的指纹"
                        } else {
                            "先设置数字密码或手势密码"
                        },
                        checked = biometricEnabled,
                        onCheckedChange = onBiometricChange,
                        enabled = current != null,
                    )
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
