package com.nekotoon.app.ui.lock

import android.content.pm.PackageManager
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/**
 * 这台设备上的生物识别是哪一种。**只用来选称呼与图标，锁不住实际用哪一种。**
 *
 * `BiometricPrompt` 只接受安全等级（`BIOMETRIC_STRONG` / `BIOMETRIC_WEAK`），
 * 没有模态开关 —— 系统弹窗会列出设备上**所有已录入**的生物识别，同时录了指纹与人脸时
 * 用户仍可在弹窗里自己换。所以这里读的是**硬件特征**，不是「用哪个解锁」。
 */
enum class BiometricKind {
    FINGERPRINT,
    FACE,

    /** 认不出是哪一种（虹膜等）。文案回落成中性的「生物识别」。 */
    OTHER,
}

/** 用户可见的称呼。锁屏标题、分段控件标签、设置行副标题共用同一份。 */
internal val BiometricKind.noun: String
    get() = when (this) {
        BiometricKind.FINGERPRINT -> "指纹"
        BiometricKind.FACE -> "人脸"
        BiometricKind.OTHER -> "生物识别"
    }

/** 宿主不是 `FragmentActivity`，连 [BiometricUnlock] 都拿不到。 */
internal const val BIOMETRIC_NO_HOST = -100

/**
 * 「走不了」的原因，写成一行给用户看的话。
 *
 * ⚠️ **不能揉成一句「此设备不支持」**：没硬件、没录入、硬件忙、拿不到宿主是四回事，
 * 合成一句之后，「我明明录了人脸」的用户只会以为是自己没弄对。
 *
 * ⚠️ `NO_HARDWARE` 那句**不能写成「此设备没有生物识别硬件」**。ColorOS 的人脸设备上
 * 它就是常态：OPPO 的 face HAL 把强度报成 `4095`，而 Android 的三档是
 * Class 1 = 4095 / Class 2 = 255 / Class 3 = 15 —— 应用请求 `BIOMETRIC_WEAK`(255) 时
 * 强度判不过，人脸被整个排除，返回码就落到 12。**设备明明有人脸，系统自己也能用**，
 * 只有第三方应用拿不到。这不是本项目的 bug，应用层没有任何绕法（真机实测）。
 */
internal fun biometricUnavailableText(code: Int): String = when (code) {
    BIOMETRIC_NO_HOST -> "此设备无法使用生物识别"
    BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> "系统没有可用的生物识别"
    BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> "生物识别硬件暂时不可用"
    BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> "系统里还没有录入生物识别"
    BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED -> "需要先安装系统安全更新"
    else -> "此设备无法使用生物识别"
}

/**
 * 生物识别解锁。`androidx.biometric` 把各版本 / 各 ROM 的差异抹平 —— 直接用系统 API
 * 的话 API 28 以下没有 `BiometricPrompt`，而 28 那版的框架实现在各家 ROM 上
 * 行为差得很远。
 *
 * ## 为什么用 `BIOMETRIC_WEAK`
 *
 * 生物识别只是**快捷方式**，主凭据（六位数字 / 九宫格手势）永远在，随时可以退回去。
 * 这种场景下 Class 2（弱生物识别，含人脸）足够了 —— 要求 STRONG 会把一堆
 * 只能用 2D 人脸解锁的机器排除掉，换来的安全性提升对这个锁没有意义。
 *
 * ## 为什么可以在这里强转 `FragmentActivity`
 *
 * 项目惯例是「不持有 Activity，意图由宿主传进来」（见 `AppNavHost` 的 `onExit`），
 * 这里是个**刻意的例外**：`BiometricPrompt` 的构造函数只接受 `FragmentActivity`，
 * 没有任何绕开的办法。而锁屏**只**在 `MainActivity` 的 `setContent` 里跑，
 * 那已经是 `FragmentActivity` 了。用 `as?` 兜住，拿不到就是「不可用」，
 * 不会崩。`AppNavHost` 那一侧的惯例不受影响。
 */
class BiometricUnlock internal constructor(private val activity: FragmentActivity) {

    /**
     * 这台设备的称呼。**指纹优先** —— 两种硬件都有的机器（绝大多数）按指纹说，
     * 只有人脸硬件的（少数平板 / 折叠屏）才说人脸。
     *
     * ⚠️ `FEATURE_FACE` 是 API 29 的常量，但它是 `static final String`，
     * 编译期内联，在 minSdk 26 上用不着版本判断。
     */
    val kind: BiometricKind = when {
        activity.packageManager.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT) ->
            BiometricKind.FINGERPRINT

        activity.packageManager.hasSystemFeature(PackageManager.FEATURE_FACE) ->
            BiometricKind.FACE

        else -> BiometricKind.OTHER
    }

    /**
     * `canAuthenticate(BIOMETRIC_WEAK)` 的**原样返回码**。
     *
     * ⚠️ 别把它收成一个布尔就扔掉 —— 设置页要拿它区分「没硬件 / 没录入 / 硬件忙」，
     * 见 [biometricUnavailableText]。
     */
    fun availability(): Int =
        BiometricManager.from(activity)
            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK)

    /** 有硬件**且**用户已经录入了生物识别。两者缺一都返回 false。 */
    fun isAvailable(): Boolean = availability() == BiometricManager.BIOMETRIC_SUCCESS

    /**
     * 弹生物识别。
     *
     * [onError] 只在**取消、锁定、硬件出错**这类终止性错误时回调；「按上去但没识别出来」
     * 不算 —— 用户还能再按一次，或者改用主凭据。把它当错误处理的话，一次没对准就会
     * 弹一条红字，很吵。
     */
    fun authenticate(onSuccess: () -> Unit, onError: (String) -> Unit) {
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onError(errString.toString())
                }

                override fun onAuthenticationFailed() = Unit
            },
        )

        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("解锁")
            .setSubtitle("验证${kind.noun}后进入应用")
            // ⚠️ 「使用密码」这个负向按钮**不能省**：没有它，用户一直识别不出来时
            // 就只剩「取消」，而取消之后要靠他自己想到去点下面的输入区。显式给一条
            // 退路更清楚。
            //
            // 注意：只有**不**包含 DEVICE_CREDENTIAL 时才允许设置它 —— 我们的
            // authenticator 只有 BIOMETRIC_WEAK，所以合法。
            .setNegativeButtonText("使用密码")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
            .build()

        prompt.authenticate(info)
    }
}

/**
 * 拿一个 [BiometricUnlock]；`null` = 这台设备上走不了这条路。
 *
 * 调用方拿到 `null` 时按「不可用」处理：设置页那一行**置灰**并写明原因，
 * 锁屏则整个收起生物识别那一栏。
 */
@Composable
fun rememberBiometricUnlock(): BiometricUnlock? {
    val context = LocalContext.current
    return remember(context) { (context as? FragmentActivity)?.let(::BiometricUnlock) }
}
