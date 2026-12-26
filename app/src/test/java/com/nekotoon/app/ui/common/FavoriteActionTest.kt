package com.nekotoon.app.ui.common

import com.nekotoon.app.data.api.ApiException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoriteActionTest {
    @Test
    fun successWaitsForWriteCompletion() = runBlocking {
        val messages = mutableListOf<String>()
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val job = launchFavoriteAction({ messages.add(it) }, "已收藏") {
            started.complete(Unit)
            finish.await()
        }
        started.await()
        assertTrue(messages.isEmpty())
        finish.complete(Unit)
        job.join()
        assertEquals(listOf("已收藏"), messages)
    }

    @Test
    fun rejectionOnlyShowsTheFailure() = runBlocking {
        val messages = mutableListOf<String>()
        launchFavoriteAction({ messages.add(it) }, "已收藏") {
            throw ApiException(401, "请先登录官方账号")
        }.join()
        assertEquals(listOf("收藏操作失败，请先登录官方账号"), messages)
    }

    @Test
    fun cancellationDoesNotReportSuccessOrFailure() = runBlocking {
        val messages = mutableListOf<String>()
        val started = CompletableDeferred<Unit>()
        val job = launchFavoriteAction({ messages.add(it) }, "已收藏") {
            started.complete(Unit)
            kotlinx.coroutines.awaitCancellation()
        }
        started.await()
        job.cancelAndJoin()
        assertTrue(messages.isEmpty())
    }
}
