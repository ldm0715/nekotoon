package com.nekotoon.app.data.repo

import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * 更新包下载**必须能被取消**。
 *
 * 为什么值得起一个真服务：要守的是「协程取消 → 阻塞中的 socket 真的断开」，
 * 而这正是 mock 掉 OkHttp 会谎报的地方 —— 桩对象一 cancel 就返回，证明不了
 * 真 socket 会被掐断。同 `WebdavClientTest` 的理由。
 *
 * ⚠️ 这两条守的是**真机上踩过的坑**：连接正常时 `ensureActive()` 每 64KB 就能停住，
 * 但数据不再流动时 `read()` 会一直阻塞到 `readTimeout`（30s）—— 表现是
 * 「卡在 0%，点取消没反应」。只有 `call.cancel()` 能立刻断开。
 */
class UpdateRepoDownloadTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var server: MockWebServer
    private lateinit var repo: UpdateRepo

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        repo = UpdateRepo(client = OkHttpClient(), json = Json)
    }

    @After
    fun tearDown() {
        // 先关服务：万一用例失败留下了卡死的协程，关掉 socket 能让它退出来，JVM 才不会挂着
        runCatching { server.shutdown() }
    }

    /** 响应头到达、body 每 5 秒才吐 1 字节 —— 复现真机上「卡在 0%」。 */
    @Test
    fun cancelUnblocksAStalledBody() = runBlocking {
        server.enqueue(
            MockResponse()
                .setBody("x".repeat(200_000))
                .throttleBody(1, 5, TimeUnit.SECONDS),
        )
        assertCancelsPromptly()
    }

    /** 连上了但服务器一个字都不回 —— 卡在 `execute()` 里。 */
    @Test
    fun cancelUnblocksAStalledResponse() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.NO_RESPONSE))
        assertCancelsPromptly()
    }

    private suspend fun CoroutineScope.assertCancelsPromptly() {
        val target = File(tmp.root, "nekotoon.apk")
        val job = launch(Dispatchers.IO) {
            repo.download(server.url("/nekotoon.apk").toString(), target) { }
        }

        // 让它真的进到那次阻塞的读里
        Thread.sleep(500)
        job.cancel()

        try {
            withTimeout(3_000) { job.join() }
        } catch (e: TimeoutCancellationException) {
            fail("取消后 3 秒还没停 —— 阻塞中的 socket 没被掐断")
        }

        // ⚠️ 取消**不得**以别的异常姿态收场。漏出 `SocketException: Socket closed`
        // 的话它会一路冒到调用方，那边就成了「下载失败：下载中断」；
        // 而在这里，任何非取消异常都会被 `runBlocking` 捕获、判这条用例失败 —— 正是上面抓到的坑。
        assertNotNull("请求根本没发出去，这条用例是空转的", server.takeRequest(1, TimeUnit.SECONDS))
    }
}
