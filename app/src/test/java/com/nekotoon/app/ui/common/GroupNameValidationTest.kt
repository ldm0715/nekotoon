package com.nekotoon.app.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 分组名校验。
 *
 * 抽成纯函数才测得动 —— Compose 那侧（`OutlinedTextField` + `isError`）在无设备环境里验不了。
 * 同 `TagBlockTest` 测 `fitInLines` 的做法。
 */
class GroupNameValidationTest {

    private val existing = listOf("本子", "待读")

    @Test
    fun `空串与全空白都算空`() {
        assertEquals(GroupNameError.Blank, groupNameError("", existing))
        assertEquals(GroupNameError.Blank, groupNameError("   ", existing))
        assertEquals(GroupNameError.Blank, groupNameError("\n\t", existing))
    }

    @Test
    fun `全部与未分组是保留名`() {
        assertEquals(GroupNameError.Reserved, groupNameError("全部", existing))
        assertEquals(GroupNameError.Reserved, groupNameError("未分组", existing))
        // 先 trim 再判，否则「  全部 」能绕过去，筛选按钮上就出现两个「全部」
        assertEquals(GroupNameError.Reserved, groupNameError("  全部 ", existing))
    }

    @Test
    fun `只是包含保留字的名字不算保留`() {
        assertNull(groupNameError("全部2", existing))
        assertNull(groupNameError("不是未分组的", existing))
    }

    @Test
    fun `重名按 trim 之后的完全相等判定`() {
        assertEquals(GroupNameError.Duplicate, groupNameError("本子", existing))
        assertEquals(GroupNameError.Duplicate, groupNameError("  本子  ", existing))
        // 只是包含，不算重名
        assertNull(groupNameError("本子们", existing))
    }

    @Test
    fun `长度按 trim 之后算`() {
        val twelve = "一二三四五六七八九十十一"
        assertEquals(12, twelve.length)
        assertNull(groupNameError(twelve, existing))
        assertEquals(GroupNameError.TooLong, groupNameError(twelve + "二", existing))
        // 两边空白不该把名字顶过上限
        assertNull(groupNameError("  $twelve  ", existing))
    }

    @Test
    fun `正常名字没有错误`() {
        assertNull(groupNameError("还没看", existing))
        assertNull(groupNameError("  还没看  ", existing))
    }

    @Test
    fun `空名单时任何非空名字都不算重名`() {
        assertNull(groupNameError("本子", emptyList()))
    }
}
