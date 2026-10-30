package com.nekotoon.app.ui.common

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 腿栈跟导航栈对账。这里只测状态推进（`sync` / `end`），不跑动画 ——
 * 动画由浮层驱动，和这套记账是两件事。
 */
class MorphFlightSyncTest {

    private val rect = Rect(0f, 0f, 10f, 10f)

    private fun MorphFlight.push(key: String) {
        begin(key, MorphContent.Cover(key.hashCode().toLong(), null), rect)
    }

    @Test
    fun `正常返回只收回看得见的那一条`() {
        val flight = MorphFlight()
        flight.push("a")
        flight.push("b")
        flight.sync(listOf("a", "b"))
        assertEquals("b", flight.key)
        assertFalse(flight.leaving)

        flight.sync(listOf("a"))
        // 收回中：还没出栈，浮层要接着画
        assertEquals("b", flight.key)
        assertTrue(flight.leaving)

        flight.end()
        assertEquals("a", flight.key)
        assertFalse(flight.leaving)
    }

    @Test
    fun `连按返回时被弹掉的下一层不会留在栈里`() {
        val flight = MorphFlight()
        flight.push("a")
        flight.push("b")
        flight.sync(listOf("a", "b"))

        // 第一次返回：b 开始收回
        flight.sync(listOf("a"))
        // 收回还没跑完又按了一次：导航栈连 a 也弹掉了
        flight.sync(emptyList())

        flight.end()
        assertFalse(flight.active)
        assertNull(flight.key)
    }

    @Test
    fun `批量弹出只给最上面那一条留动画`() {
        val flight = MorphFlight()
        flight.push("a")
        flight.push("b")
        flight.push("c")
        flight.sync(listOf("a", "b", "c"))

        flight.sync(emptyList())
        assertEquals("c", flight.key)
        assertTrue(flight.leaving)

        flight.end()
        assertFalse(flight.active)
    }

    @Test
    fun `同一本作品出现两次时按靠后的那条收`() {
        val flight = MorphFlight()
        flight.push("x")
        flight.push("y")
        flight.push("x")
        flight.sync(listOf("x", "y", "x"))

        flight.sync(listOf("x", "y"))
        assertEquals("x", flight.key)
        assertTrue(flight.leaving)
        flight.end()
        assertEquals("y", flight.key)

        flight.sync(listOf("x"))
        flight.end()
        assertEquals("x", flight.key)

        flight.sync(emptyList())
        flight.end()
        assertFalse(flight.active)
    }

    @Test
    fun `收回中的那条被新的推入顶掉`() {
        val flight = MorphFlight()
        flight.push("a")
        flight.sync(listOf("a"))
        flight.sync(emptyList())
        assertTrue(flight.leaving)

        flight.push("b")
        assertEquals("b", flight.key)
        assertFalse(flight.leaving)
        flight.end()
        assertFalse(flight.active)
    }
}
