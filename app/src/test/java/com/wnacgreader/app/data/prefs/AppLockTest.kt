package com.wnacgreader.app.data.prefs

import java.util.Base64
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 启动密码的规则与哈希。
 *
 * ⚠️ 这里只测**纯函数**。项目没有 Robolectric，`ui/lock/` 那几屏的交互
 * （数字键盘、九宫格手势、指纹弹窗）没有任何自动化验证手段，只能真机走查 ——
 * 所以能被证的部分必须真的证到。
 *
 * PBKDF2 是十万次迭代，这个文件里每次 `createCredential` / `verify` 都要几十到
 * 几百毫秒，所以**刻意控制哈希次数**：能用纯函数测的绝不顺手多哈希一次。
 */
class AppLockTest {

    // ---------------- 哈希 ----------------

    @Test
    fun `设好的密码能用同一个口令打开`() {
        val credential = createCredential(LockMethod.PIN, "285719")
        assertTrue(verify(credential, "285719"))
    }

    @Test
    fun `口令不对就打不开`() {
        val credential = createCredential(LockMethod.PIN, "285719")
        assertFalse(verify(credential, "285718"))
        assertFalse(verify(credential, "28571"))
        assertFalse(verify(credential, ""))
    }

    @Test
    fun `同一个口令设两次，盐和哈希都不一样`() {
        val first = createCredential(LockMethod.PIN, "285719")
        val second = createCredential(LockMethod.PIN, "285719")

        // 盐不同 = 同样的密码在两台设备上（或重设两次后）哈希也不同，
        // 拿到一个库没法反推出「谁用了 1234」
        assertNotEquals(first.salt, second.salt)
        assertNotEquals(first.hash, second.hash)
        // 但两个都能开
        assertTrue(verify(first, "285719"))
        assertTrue(verify(second, "285719"))
    }

    @Test
    fun `凭据里的 Base64 坏掉了，是打不开而不是崩掉`() {
        val broken = LockCredential(LockMethod.PIN.name, "不是base64", "也不是")
        assertFalse(verify(broken, "285719"))
    }

    @Test
    fun `method 存的是字符串，认不出来的值回落到数字密码而不是抛异常`() {
        // 用枚举存的话，以后改了枚举名就会在解码时抛异常 —— 上层只能退化成
        // 「没有锁」，那是安全侧的失败。字符串永远解得出来。
        assertEquals(LockMethod.PIN, LockCredential("PIN", "", "").lockMethod)
        assertEquals(LockMethod.PATTERN, LockCredential("PATTERN", "", "").lockMethod)
        assertEquals(LockMethod.PIN, LockCredential("谁知道这是什么", "", "").lockMethod)
    }

    // ---------------- 迭代次数 ----------------

    @Test
    fun `老凭据没带 iterations 字段时按 100000 解`() {
        // ⚠️ 这条专门给「以后想把 PBKDF2_ITERATIONS 调小一点」挡路：
        // 那个常量随便调，但这个**历史事实**不行 —— 一改，
        // 最早那版设的密码就全打不开了。
        val legacy = Json.decodeFromString<LockCredential>(
            """{"method":"PIN","salt":"AAAA","hash":"AAAA"}""",
        )
        assertEquals(100_000, legacy.iterations)
    }

    @Test
    fun `老凭据用自己带的次数校验，不受当前常量影响`() {
        val salt = newSalt()
        val legacy = LockCredential(
            method = LockMethod.PIN.name,
            salt = base64(salt),
            hash = base64(hashSecret("285719", salt, 100_000)),
            iterations = 100_000,
        )
        assertTrue(verify(legacy, "285719"))
    }

    @Test
    fun `凭据里塞了离谱的迭代次数会被钳回去，不会卡死`() {
        val salt = newSalt()
        val tampered = LockCredential(
            method = LockMethod.PIN.name,
            salt = base64(salt),
            hash = base64(hashSecret("285719", salt, PBKDF2_ITERATIONS)),
            iterations = 1_000_000_000,
        )
        // 越界就落回当前默认值，所以用默认次数算出来的哈希仍然对得上 —— 而且很快返回
        assertTrue(verify(tampered, "285719"))
    }

    private fun base64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    // ---------------- PIN 规则 ----------------

    @Test
    fun `六位数字是合法的`() {
        assertNull(pinError("285719"))
        assertNull(pinError("100000"))
    }

    @Test
    fun `位数不对、有非数字都要拦下`() {
        assertEquals(PinError.Length, pinError("28571"))
        assertEquals(PinError.Length, pinError("2857190"))
        assertEquals(PinError.Length, pinError(""))
        assertEquals(PinError.NotDigits, pinError("28571a"))
    }

    @Test
    fun `六位全同和连号都要拦下`() {
        assertEquals(PinError.AllSame, pinError("000000"))
        assertEquals(PinError.AllSame, pinError("777777"))
        assertEquals(PinError.Sequential, pinError("123456"))
        assertEquals(PinError.Sequential, pinError("654321"))
        // 只要有一处断开就不算连号
        assertNull(pinError("123457"))
    }

    // ---------------- 手势规则 ----------------

    @Test
    fun `手势至少要连四个点`() {
        assertEquals(PatternError.TooShort, patternError(emptyList()))
        assertEquals(PatternError.TooShort, patternError(listOf(0, 1, 2)))
        assertNull(patternError(listOf(0, 1, 2, 3)))
    }

    @Test
    fun `普通的追加就是接到末尾`() {
        assertEquals(listOf(0, 1), extendPattern(listOf(0), 1))
        // 已经在路径里的点直接跳过，不重复连
        assertEquals(listOf(0, 1, 2), extendPattern(listOf(0, 1, 2), 1))
    }

    @Test
    fun `跨过中间点时会自动把它补上`() {
        // 横：0 → 2 要补 1
        assertEquals(listOf(0, 1, 2), extendPattern(listOf(0), 2))
        // 竖：0 → 6 要补 3
        assertEquals(listOf(0, 3, 6), extendPattern(listOf(0), 6))
        // 斜：0 → 8 要补 4
        assertEquals(listOf(0, 4, 8), extendPattern(listOf(0), 8))
        // 反向斜：2 → 6 要补 4
        assertEquals(listOf(2, 4, 6), extendPattern(listOf(2), 6))
    }

    @Test
    fun `中间点已经连过就不再插一次`() {
        // 0 → 4 → 8：4 已经在路径里，追加 8 时不能再插一个 4
        assertEquals(listOf(0, 4, 8), extendPattern(listOf(0, 4), 8))
    }

    @Test
    fun `不相邻的两点之间没有中间点，不补`() {
        // 0 和 5 不在同一行/列/对角线上
        assertEquals(listOf(0, 5), extendPattern(listOf(0), 5))
    }

    @Test
    fun `手势转成口令：下标只有 0 到 8，拼起来不会有歧义`() {
        assertEquals("01258", encodePattern(listOf(0, 1, 2, 5, 8)))
        // 顺序不同 = 手势不同，拼出来必须不同（不然两个不同的手势会互相能开）
        assertNotEquals(encodePattern(listOf(0, 1, 2)), encodePattern(listOf(2, 1, 0)))
    }
}
