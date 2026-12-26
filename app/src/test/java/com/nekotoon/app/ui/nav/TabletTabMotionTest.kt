package com.nekotoon.app.ui.nav

import androidx.compose.runtime.MonotonicFrameClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TabletTabMotionTest {
    private class FrameClock(val afterFrame: () -> Unit) : MonotonicFrameClock {
        private var nanos = 0L

        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
            nanos += 16_000_000L
            return onFrame(nanos).also { afterFrame() }
        }
    }

    @Test
    fun switchingBetweenHomeAndSettingsOnlyVisitsTheDestination() {
        for ((from, to) in listOf(0 to 3, 3 to 0)) {
            val motion = TabletTabMotion(from)
            val visited = mutableListOf<Int>()
            val frames = mutableListOf<Float>()
            val direction = to.compareTo(from).toFloat()
            motion.select(to)
            assertEquals(to, motion.target)
            runBlocking(FrameClock { frames += motion.offset }) {
                motion.transitionTo(to, from) {
                    assertEquals(-direction, motion.offset, 0.001f)
                    visited += it
                }
            }
            assertEquals(listOf(to), visited)
            assertTrue(frames.any { it * direction < 0f && it * direction > -1f })
            assertTrue(frames.any { it * direction > 0f && it * direction < 1f })
            assertEquals(0f, motion.offset, 0f)
        }
    }

    @Test
    fun changingTargetDuringExitSkipsTheStalePage() {
        val motion = TabletTabMotion(0)
        val visited = mutableListOf<Int>()
        motion.select(3)
        runBlocking(FrameClock { if (motion.offset < 0f) motion.select(1) }) {
            motion.transitionTo(3, 0) { visited += it }
            motion.transitionTo(1, 0) { visited += it }
        }
        assertEquals(listOf(1), visited)
        assertEquals(0f, motion.offset, 0f)
    }

    @Test
    fun reversingDuringExitRestoresTheCurrentPageWithoutVisitingAnotherTab() {
        val motion = TabletTabMotion(0)
        motion.select(3)
        val interrupted = FrameClock {
            if (motion.offset < 0f) throw CancellationException("Tab changed")
        }
        try {
            runBlocking(interrupted) {
                motion.transitionTo(3, 0) { error("Unexpected page change") }
            }
        } catch (_: CancellationException) {
            motion.select(0)
        }
        assertTrue(motion.offset < 0f)
        runBlocking(FrameClock {}) {
            motion.transitionTo(0, 0) { error("Unexpected page change") }
        }
        assertEquals(0f, motion.offset, 0f)
    }

    @Test
    fun selectingCurrentTabDoesNotStartAnAnimation() {
        val motion = TabletTabMotion(2)
        motion.select(2)
        runBlocking(FrameClock { error("Unexpected frame") }) {
            motion.transitionTo(2, 2) { error("Unexpected page change") }
        }
    }
}
