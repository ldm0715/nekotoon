package com.wnacgreader.app.ui.lock

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/**
 * 指纹解锁。`androidx.biometric` 把各版本 / 各 ROM 的差异抹平 —— 直接用系统 API
 * 的话 API 28 以下没有 `BiometricPrompt`，而 28 那版的框架实现在各家 ROM 上
 * 行为差得很远。
 *
 * ## 为什么用 `BIOMETRIC_WEAK`
 *
 * 指纹只是**快捷方式**，主凭据（六位数字 / 九宫格手势）永远在，随时可以退回去。
 * 这种场景下 Class 2（弱生物识别，含人脸）足够了 —— 要求 STRONG 会把一堆
 * 只能用 2D 人脸解锁的机器排除掉，换来的安全性提升对这个锁没有意义。
 *
 * ## 为什么可以在这里强转 `FragmentActivity`
 *
 * 项目惯例是「不持有 Activity，意图由宿主传进来」（见 `AppNavHost` 的 `onExit`），
 * 这里是个**刻意的例外**：`BiometricPrompt` 的构造函数只接受 `FragmentActivity`，
 * 没有任何绕开的办法。而锁屏**只**在 `MainActivity` 的 `setContent` 里跑，
 * 那已经是 `FragmentActivity` 了。用 `as?` 兜住，拿不到就是「指纹不可用」，
 * 不会崩。`AppNavHost` 那一侧的惯例不受影响。
 */
class BiometricUnlock internal constructor(private val activity: FragmentActivity) {

    /** 有硬件**且**用户已经录入了生物识别。两者缺一都返回 false。 */
    fun isAvailable(): Boolean =
        BiometricManager.from(activity)
            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
            BiometricManager.BIOMETRIC_SUCCESS

    /**
     * 弹指纹。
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
            .setSubtitle("验证指纹后进入应用")
            // ⚠️ 「使用密码」这个负向按钮**不能省**：没有它，用户指纹一直识别不出来时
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
 * 拿一个 [BiometricUnlock]；`null` = 这台设备上走不了指纹这条路。
 *
 * 调用方拿到 `null` 时应该**把指纹那一整块藏掉**，而不是显示一个点了没用的按钮。
 */
@Composable
fun rememberBiometricUnlock(): BiometricUnlock? {
    val context = LocalContext.current
    return remember(context) { (context as? FragmentActivity)?.let(::BiometricUnlock) }
}
