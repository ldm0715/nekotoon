package com.nekotoon.app.ui.lock

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nekotoon.app.data.prefs.LockCredential
import com.nekotoon.app.data.prefs.LockMethod
import com.nekotoon.app.data.prefs.PIN_LENGTH
import com.nekotoon.app.data.prefs.encodePattern
import com.nekotoon.app.data.prefs.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 连续输错几次就退出。 */
internal const val MAX_ATTEMPTS = 5

/**
 * 锁屏与解锁的状态。
 *
 * ## 为什么不持有 Activity
 *
 * 项目惯例是「跳转与退出的意图全部由宿主传进来」（见 `AppNavHost` 的 `onExit`）。
 * 输错第 5 次要退出时，[submit] 通过 [onAttemptsExhausted] 回调把决定交回调用方，
 * 自己不去碰 `finish()`。
 *
 * ## 作用域是 Activity
 *
 * [unlocked] 必须活到进程结束 —— 它是「这次前台会话已经验过了」的记号，
 * 跟着锁屏那一层的重组丢掉的话，每次切走再回来都会被重新问一次。
 *
 * ⚠️ **设置页里改锁不影响本次会话**：门禁读的是冷启动快照
 * （`AppContainer.lockStateAtLaunch`），所以这里不需要「会话中凭据变了就放行」那套逻辑。
 * 早先有一套（`markUnlocked` / `relockOnNextStart`），但门禁的状态一变就会让
 * `content()` 被拆掉重建 —— 拨一下开关整个应用刷新一遍。改成快照之后一并删掉了。
 *
 * ## 输错次数**不持久化**
 *
 * 第 5 次错了就退出，下次进来重新从 [MAX_ATTEMPTS] 开始。持久化会把自己
 * 永久锁在 App 外面，而这个锁要防的是「手机被旁边人拿去翻」，不是防取证 ——
 * 代价和收益不成比例。
 *
 * ⚠️ **重置点是一次成功的验证**（凭据或生物识别），不是进程重启也不是 [relock] ——
 * 否则「错一次 → 输对进来 → 超时重新上锁」这一趟会话里会一直少一次机会。
 */
class LockViewModel : ViewModel() {

    var unlocked by mutableStateOf(false)
        private set

    /**
     * 本次进程里**成功解锁过至少一次**。
     *
     * 门禁用它决定内容是「被拆掉」还是「只被盖住」—— 见 [AppLockGate]。
     * 放在 VM 里是为了扛住配置变更：放进门的 `remember` 里，旋转一次就归零，
     * 于是下次重新上锁又把整个导航栈拆掉。
     */
    var unlockedOnce by mutableStateOf(false)
        private set

    var attemptsLeft by mutableIntStateOf(MAX_ATTEMPTS)
        private set

    /** 正在算哈希。PBKDF2 要几百毫秒，期间要挡住重复提交。 */
    var verifying by mutableStateOf(false)
        private set

    /** 错误提示。`null` = 没有。 */
    var error by mutableStateOf<String?>(null)
        private set

    /** 已输入的 PIN。 */
    var pin by mutableStateOf("")
        private set

    /** 已经连过的点。 */
    var path by mutableStateOf(emptyList<Int>())
        private set

    // ---- PIN ----

    fun onDigit(digit: Char) {
        if (verifying || pin.length >= PIN_LENGTH) return
        pin += digit
    }

    fun onBackspace() {
        if (verifying || pin.isEmpty()) return
        pin = pin.dropLast(1)
        error = null
    }

    /** 六位输满就自动提交 —— 锁屏上再摆一个「确定」是多余的。 */
    fun onPinComplete(credential: LockCredential, onAttemptsExhausted: () -> Unit) {
        if (pin.length < PIN_LENGTH) return
        submit(credential, pin, onAttemptsExhausted)
    }

    // ---- 手势 ----

    fun onPathChange(dots: List<Int>) {
        if (!verifying) path = dots
    }

    fun onPatternFinish(credential: LockCredential, onAttemptsExhausted: () -> Unit) {
        val dots = path
        if (dots.isEmpty()) return
        submit(credential, encodePattern(dots), onAttemptsExhausted)
    }

    // ---- 公共 ----

    private fun submit(
        credential: LockCredential,
        secret: String,
        onAttemptsExhausted: () -> Unit,
    ) {
        if (verifying) return
        verifying = true
        error = null
        viewModelScope.launch {
            // PBKDF2 十万次迭代是**同步阻塞**的，放主线程会卡住一帧以上
            val ok = withContext(Dispatchers.Default) { verify(credential, secret) }
            verifying = false
            clearInput()
            if (ok) {
                attemptsLeft = MAX_ATTEMPTS
                markUnlocked()
                return@launch
            }
            attemptsLeft -= 1
            if (attemptsLeft <= 0) {
                // ⚠️ 退出由宿主决定 —— 这里只把「次数用完了」这件事说出去
                onAttemptsExhausted()
            } else {
                error = if (credential.lockMethod == LockMethod.PIN) "密码不对" else "手势不对"
            }
        }
    }

    /**
     * 生物识别验证通过。
     *
     * 和输对主凭据走**同一个出口**（[unlocked]），失败也不扣次数 —— 生物识别失败由系统
     * 自己管（连续失败会临时锁定），不该和「密码错了几次」混在一个计数器里。
     * 但成功**要复位**：进来的人已经验明正身，没有理由留着之前错的那几次。
     */
    fun onBiometricSuccess() {
        clearInput()
        error = null
        attemptsLeft = MAX_ATTEMPTS
        markUnlocked()
    }

    /**
     * 唯一的解锁出口。⚠️ 解锁必须同时置上 [unlockedOnce] ——
     * 它是「门禁此后只盖住内容、不再拆掉」的判据，漏了就会丢导航栈。
     */
    private fun markUnlocked() {
        unlockedOnce = true
        unlocked = true
    }

    private fun clearInput() {
        pin = ""
        path = emptyList()
    }

    /**
     * 重新上锁。由宿主在「离开超过 1 分钟又回来」时调用。
     *
     * 次数**不重置** —— 同一次前台会话里反复超时回来，不该把机会刷新掉。
     * 重置点是成功解锁（见 [submit] / [onBiometricSuccess]），这里不动它。
     */
    fun relock() {
        unlocked = false
        error = null
        clearInput()
    }
}
