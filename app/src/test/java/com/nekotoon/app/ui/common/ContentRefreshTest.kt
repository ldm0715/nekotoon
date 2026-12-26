package com.nekotoon.app.ui.common

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.Assert.assertEquals
import org.junit.Test

class ContentRefreshTest {
    @Test
    fun batchesHiddenChangesAndSkipsUnchangedReturns() {
        val scope = CoroutineScope(Dispatchers.Unconfined)
        try {
            val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
            var calls = 0
            val refresh = ContentRefresh(scope, changes) { calls++ }
            refresh.setVisible(true)
            assertEquals(0, calls)
            refresh.setVisible(false)
            repeat(4) { changes.tryEmit(Unit) }
            assertEquals(0, calls)
            refresh.setVisible(true)
            assertEquals(1, calls)
            refresh.setVisible(false)
            refresh.setVisible(true)
            assertEquals(1, calls)
            changes.tryEmit(Unit)
            assertEquals(2, calls)
        } finally {
            scope.cancel()
        }
    }
}
