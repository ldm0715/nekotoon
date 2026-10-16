package com.nekotoon.app.data.prefs

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import kotlinx.serialization.Serializable

/**
 * 启动密码的凭据与规则。
 *
 * ## 规则全在这里，而且是**纯函数**
 *
 * 项目**没有 Robolectric**（见 `docs/learning/12-testing-debugging.md`），
 * `OutlinedTextField` 那一侧的校验在单测里验不了。所以「什么样的 PIN 算合法」
 * 「手势怎么补中间点」这类判断必须抽到这里，才能被 `AppLockTest` 覆盖 ——
 * 同 `SearchHistory.kt` / `parseReaderMode` 的惯例。
 *
 * ## ⚠️ 这里**不是**加密
 *
 * 六位数字的空间只有 10⁶。加盐 + PBKDF2 挡得住「随手拿到手机翻两下」的人，
 * **挡不住**拿到本机 DataStore 文件后的离线爆破（10⁶ 次迭代在几台机器上并行跑，
 * 以小时计）。这个锁的定位是**防旁人**，不是防取证。
 *
 * 刻意**不用 Android Keystore**：它会在备份 / 恢复、或用户清掉锁屏密码之后失效，
 * 结果是把人**永久锁在自己的 App 外面**。那个代价比多挡一点爆破更糟。
 */

enum class LockMethod { PIN, PATTERN }

/**
 * 存盘的凭据。
 *
 * [method] 存**字符串**而不是直接存枚举：枚举遇到解不出来的值会抛异常，
 * 上层只能退化成「没有锁」；字符串永远解得出来，最差也只是回落到 [LockMethod.PIN]。
 *
 * ⚠️ [iterations] **必须跟着凭据一起存**。它是生成这条哈希时用的次数 ——
 * 不存的话，以后调 [PBKDF2_ITERATIONS] 会让**所有老密码当场失效**，
 * 等于把已经设过锁的用户全部关在门外。
 */
@Serializable
data class LockCredential(
    val method: String,
    /** Base64。每条凭据一个随机盐。 */
    val salt: String,
    /** Base64，PBKDF2-HMAC-SHA256 的输出。 */
    val hash: String,
    /** 生成这条哈希时用的迭代次数。缺省值是**最早那版**的固定值，见 [LEGACY_ITERATIONS]。 */
    val iterations: Int = LEGACY_ITERATIONS,
) {
    val lockMethod: LockMethod
        get() = LockMethod.entries.firstOrNull { it.name == method } ?: LockMethod.PIN
}

/**
 * 读取结果的三态。
 *
 * ⚠️ **不能只用 `LockCredential?`** —— `null` 会同时意味着「DataStore 还没读回来」
 * 和「确实没设锁」，而这两者必须分开：前者绝不能把 App 内容渲染出来（那会在
 * 冷启动时先亮一帧内容再盖锁屏）。这就是 [Unknown] 存在的理由。
 */
sealed interface AppLockState {
    /** DataStore 还没读回来。**这一态不渲染任何 App 内容。** */
    data object Unknown : AppLockState

    data object Off : AppLockState

    /**
     * ⚠️ 生物识别开关**和凭据同一次发射**，不要另开一条 Flow 去读。两者在同一条
     * Preferences 记录里，分两次读会让门禁拿到「凭据已就绪、生物识别开关还是默认 false」
     * 这种半截状态 —— 锁屏据此把默认解锁方式定死成密码，且不再回正。
     */
    data class On(
        val credential: LockCredential,
        val biometricEnabled: Boolean,
    ) : AppLockState
}

// ---------------- PIN ----------------

internal const val PIN_LENGTH = 6

enum class PinError { Length, NotDigits, AllSame, Sequential }

/**
 * 六位数字密码的合法性。`null` = 合法。
 *
 * 只拦两类**白给**的：六位全同（`000000`）和六位连号（`123456` / `654321` / `234567`…）。
 * 再往下加规则就开始烦人了，而这个锁本来也不是靠密码强度守的。
 */
internal fun pinError(pin: String): PinError? = when {
    pin.length != PIN_LENGTH -> PinError.Length
    !pin.all { it in '0'..'9' } -> PinError.NotDigits
    pin.all { it == pin[0] } -> PinError.AllSame
    isSequential(pin) -> PinError.Sequential
    else -> null
}

private fun isSequential(pin: String): Boolean {
    val digits = pin.map { it - '0' }
    val steps = digits.zipWithNext { a, b -> b - a }
    return steps.all { it == 1 } || steps.all { it == -1 }
}

// ---------------- 手势 ----------------

/**
 * 九宫格最少连几个点。和 Android 系统手势锁一致 —— 少于 4 个点的组合太少，
 * 等于没设。
 */
internal const val PATTERN_MIN_DOTS = 4

enum class PatternError { TooShort }

internal fun patternError(dots: List<Int>): PatternError? =
    if (dots.size < PATTERN_MIN_DOTS) PatternError.TooShort else null

/**
 * 把 [next] 接到 [current] 后面，**并自动补上被跨过的中间点**。
 *
 * 这是九宫格手势的通行规则：从左上直接划到右下时，中间那个点也应该被连上 ——
 * 否则「0→8」和「0→4→8」会变成两条不同的手势，而用户根本分不出来。
 *
 * 已经连过的点直接跳过（手势锁不允许重复连同一个点）。
 */
internal fun extendPattern(current: List<Int>, next: Int): List<Int> {
    if (next in current) return current
    val result = current.toMutableList()
    current.lastOrNull()?.let { last ->
        middleOf(last, next)?.let { mid -> if (mid !in current) result += mid }
    }
    result += next
    return result
}

/**
 * 两个点中间隔着的那一个点；不隔就是 `null`。
 *
 * 只有三种情况隔点：同一**行/列**两端（`0↔2`、`0↔6`…）、同一**对角线**两端
 * （`0↔8`、`2↔6`）。共 8 对，其余 28 对都相邻。
 */
private val MIDDLES: Map<Int, Int> = buildMap {
    fun link(a: Int, b: Int, mid: Int) {
        put(a * 9 + b, mid)
        put(b * 9 + a, mid)
    }
    link(0, 2, 1); link(3, 5, 4); link(6, 8, 7)   // 横
    link(0, 6, 3); link(1, 7, 4); link(2, 8, 5)   // 竖
    link(0, 8, 4); link(2, 6, 4)                  // 斜
}

private fun middleOf(from: Int, to: Int): Int? = MIDDLES[from * 9 + to]

/**
 * 手势存进哈希的「口令」形式。下标只有 0..8，都是一位数字，所以直接拼起来无歧义。
 */
internal fun encodePattern(dots: List<Int>): String = dots.joinToString("")

// ---------------- 哈希 ----------------

/**
 * 生成**新**凭据时用多少次迭代。
 *
 * ## 为什么只有 2 万，不是密码库那种几十万
 *
 * PBKDF2 的迭代次数是给**真正是密码**的秘密用的 —— 那里空间是 2^40 以上，
 * 每一次迭代都实打实地乘在攻击成本上。这里不是：**六位数字只有 10⁶ 的空间**，
 * 拿到 DataStore 文件的人在任何实用的迭代次数下都能爆破出来（几小时和几十分钟的区别）。
 * 也就是说这个数字**几乎不影响安全性**，却实打实地影响每一次解锁的等待。
 *
 * 所以按「够用就行」取：实测本机 PC 上 10 万次约 60–110ms，手机再慢 2–4 倍，
 * 于是 10 万次会让每次解锁冻结 200–400ms。2 万次把这一段压到百毫秒以内。
 * 密码强度那边的补偿在 [pinError]（拒绝全同和连号）。
 *
 * ⚠️ 调这个值**是安全的** —— 每条凭据都把自己那次用的次数存下来了
 * （[LockCredential.iterations]），老凭据照旧能开。
 */
internal const val PBKDF2_ITERATIONS = 20_000

/**
 * [LockCredential.iterations] 的缺省值。
 *
 * 只有**字段还没被写进 JSON 的老凭据**会用到它 —— 也就是这个功能最早那版
 * 固定用 100_000 的时候设的。新写的凭据一律把自己的次数带上。
 *
 * ⚠️ **永远不要改这个数字。** 它不是"默认迭代次数"，是"历史事实"。
 */
private const val LEGACY_ITERATIONS = 100_000

private const val KEY_LENGTH_BITS = 256
private const val SALT_BYTES = 16

internal fun newSalt(): ByteArray = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }

internal fun hashSecret(secret: String, salt: ByteArray, iterations: Int): ByteArray =
    SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        .generateSecret(
            PBEKeySpec(secret.toCharArray(), salt, iterations, KEY_LENGTH_BITS),
        )
        .encoded

/**
 * 定一份新的凭据。[secret] 是 PIN 原文，或 [encodePattern] 的结果。
 */
internal fun createCredential(method: LockMethod, secret: String): LockCredential {
    val salt = newSalt()
    return LockCredential(
        method = method.name,
        salt = encode64(salt),
        hash = encode64(hashSecret(secret, salt, PBKDF2_ITERATIONS)),
        iterations = PBKDF2_ITERATIONS,
    )
}

/**
 * 校验。用**凭据自己带的**迭代次数，不是当前常量 —— 见 [PBKDF2_ITERATIONS]。
 *
 * ⚠️ 必须用 [MessageDigest.isEqual]（**定长比较**）而不是 `contentEquals` ——
 * 后者一遇到不同的字节就返回，比较耗时随前缀匹配长度变化，理论上能被计时攻击
 * 一个字节一个字节地试出来。这里代价是零，没有理由不写对。
 *
 * 凭据里的 Base64 解不出来（数据损坏）时返回 `false` 而不是抛异常：
 * 调用方按「这次输入不对」处理即可。
 */
internal fun verify(credential: LockCredential, secret: String): Boolean {
    val expected = runCatching { decode64(credential.hash) }.getOrNull() ?: return false
    val salt = runCatching { decode64(credential.salt) }.getOrNull() ?: return false
    return MessageDigest.isEqual(
        expected,
        hashSecret(secret, salt, credential.iterations()),
    )
}

/**
 * 迭代次数的**防御性钳制**。
 *
 * 它是从磁盘上读回来的外部输入：文件被改坏、或者有人手动塞一个 `1000000000`
 * 进去，都会让校验卡到 ANR。夹在 `1..1_000_000` 之间，超出就落到默认值。
 */
private fun LockCredential.iterations(): Int =
    if (iterations in 1..1_000_000) iterations else PBKDF2_ITERATIONS

/**
 * 用 `java.util.Base64` 而不是 `android.util.Base64`。
 *
 * ⚠️ 后者是 Android API，在**纯 JVM 单测里会抛「not mocked」** —— 项目没有
 * Robolectric，这个文件里的东西全都要能在 JVM 上跑。`java.util.Base64` 需要
 * API 26，正好是本项目的 `minSdk`（`DohDns.kt` 也是这个先例）。
 */
private fun encode64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

private fun decode64(text: String): ByteArray = Base64.getDecoder().decode(text)
