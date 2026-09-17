package com.wnacgreader.app.data.net

import android.util.Log
import com.wnacgreader.app.data.api.apiUrl
import com.wnacgreader.app.data.api.dto.ApiEnvelope
import com.wnacgreader.app.data.api.dto.AppConfigData
import com.wnacgreader.app.data.api.dto.AppConfigPayload
import com.wnacgreader.app.data.prefs.SettingsStore
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

/** 一条 API 线路。[rttMs] 为 `null` 表示探测失败 / 尚未探测。 */
data class Line(val baseUrl: String, val rttMs: Long? = null) {
    val isReachable: Boolean get() = rttMs != null
}

data class LinesUiState(
    val lines: List<Line> = emptyList(),
    val currentBase: String? = null,
    val imgDomains: List<String> = emptyList(),
    val probing: Boolean = false,
    val lastError: String? = null,
)

/**
 * 线路池：种子 ∪ 服务端下发，去重、探测、择优、失败切换、持久化。
 *
 * ## 冷启动顺序（`reader-api.md` §1.3）
 *
 * ```
 * 本地种子(4条，写死) → 探测 → 连上 → 调 app_config → 得到服务端列表
 *   → 合并去重 → 重新探测 → 持久化
 * ```
 *
 * ⚠️ 两条都不能只用：只用种子会错过服务端轮换，只用服务端列表则首次启动时它是空的
 * （拿它本身就需要先连上一条线路）。
 *
 * ## 为什么只在这里裸用 OkHttp
 *
 * `app_config` 是**引导阶段**的接口 —— 它要用来确定线路，所以不能反过来依赖线路。
 * 其余接口一律走 `WnacgService` + [withLine]。
 */
class LineManager(
    private val client: OkHttpClient,
    private val json: Json,
    private val settings: SettingsStore,
) {

    private val _state = MutableStateFlow(LinesUiState(imgDomains = DEFAULT_IMG_DOMAINS))
    val state: StateFlow<LinesUiState> = _state.asStateFlow()

    /** 当前选中线路的 `domains.img`，供 `ImageHostMapper` 使用。 */
    val imgDomains: List<String> get() = _state.value.imgDomains

    /** 冷启动用：只用本地种子，不依赖任何已持久化的状态。 */
    suspend fun bootstrapIfNeeded() {
        if (_state.value.lines.isNotEmpty()) return
        val persisted = settings.knownLines.first()
        val domains = settings.imgDomains.first()
        if (domains.isNotEmpty()) {
            _state.value = _state.value.copy(imgDomains = domains)
        }
        if (persisted.isNotEmpty()) {
            _state.value = _state.value.copy(
                lines = persisted.map { Line(it.baseUrl, it.rttMs) },
                currentBase = persisted.firstOrNull { it.rttMs != null }?.baseUrl,
            )
        }
    }

    /** 探测全部线路、拉 `app_config`、合并服务端列表并持久化。 */
    suspend fun refresh() {
        _state.value = _state.value.copy(probing = true, lastError = null)
        try {
            val known = (SEED_LINES + settings.knownLines.first().map { it.baseUrl }).distinct()

            // ① 探测已知线路
            val first = probeAll(known)
            val best = first.filter { it.line.isReachable }.minByOrNull { it.line.rttMs!! }
            if (best == null) {
                _state.value = _state.value.copy(
                    lines = first.map { it.line },
                    probing = false,
                    lastError = "所有 ${first.size} 条线路均不可达",
                )
                return
            }

            // ② 从最快的那条拉 app_config
            val payload = best.payload ?: fetchConfig(best.line.baseUrl)

            // ③ 服务端下发的线路里，只探测没见过的那几条
            val fresh = payload?.domains?.api.orEmpty().filter { it !in known }
            val second = if (fresh.isEmpty()) emptyList() else probeAll(fresh)

            val merged = (first + second)
                .distinctBy { it.line.baseUrl }
                .sortedWith(compareBy({ !it.line.isReachable }, { it.line.rttMs ?: Long.MAX_VALUE }))
                .map { it.line }

            val imgDomains = payload?.domains?.img.orEmpty().ifEmpty { DEFAULT_IMG_DOMAINS }
            val current = merged.first { it.isReachable }.baseUrl

            _state.value = LinesUiState(
                lines = merged,
                currentBase = current,
                imgDomains = imgDomains,
                probing = false,
            )
            settings.setKnownLines(merged.map { SettingsStore.LineRecord(it.baseUrl, it.rttMs) })
            settings.setImgDomains(imgDomains)
            settings.setSelectedLine(current)
        } catch (e: Exception) {
            Log.e(TAG, "刷新线路失败", e)
            _state.value = _state.value.copy(probing = false, lastError = e.message ?: "未知错误")
        }
    }

    /**
     * 用当前最优线路执行 [block]，**网络层失败时自动切下一条**。
     *
     * ⚠️ 只有 [IOException]（连不上 / 超时 / DNS 失败）才触发切换。
     * [com.wnacgreader.app.data.api.ApiException] 是服务端给出的合法业务响应，换线路也没用；
     * Retrofit 的 `HttpException` 表示 action 不存在（多半是参数名写错），同样不该换。
     */
    suspend fun <T> withLine(block: suspend (base: String) -> T): T {
        var lastError: IOException? = null
        for (base in orderedBases()) {
            try {
                val result = block(base)
                if (_state.value.currentBase != base) {
                    Log.i(TAG, "线路已切换到 $base")
                    _state.value = _state.value.copy(currentBase = base)
                }
                return result
            } catch (e: IOException) {
                Log.w(TAG, "线路 $base 失败，切下一条：${e.message}")
                lastError = e
            }
        }
        throw lastError ?: IOException("没有可用线路")
    }

    /** 当前线路优先，其余按延迟升序，探测失败的排最后（仍会尝试）。 */
    private fun orderedBases(): List<String> {
        val current = _state.value.currentBase
        val sorted = _state.value.lines
            .sortedWith(compareBy({ !it.isReachable }, { it.rttMs ?: Long.MAX_VALUE }))
            .map { it.baseUrl }
        return (listOfNotNull(current) + sorted + SEED_LINES).distinct()
    }

    private class ProbeResult(val line: Line, val payload: AppConfigPayload?)

    private suspend fun probeAll(bases: List<String>): List<ProbeResult> = coroutineScope {
        bases.map { base -> async(Dispatchers.IO) { probe(base) } }.awaitAll()
    }

    private suspend fun probe(base: String): ProbeResult = withContext(Dispatchers.IO) {
        val start = System.nanoTime()
        try {
            client.newCall(Request.Builder().url(apiUrl(base, "app_config")).build())
                .execute()
                .use { response ->
                    val took = (System.nanoTime() - start) / 1_000_000
                    val text = if (response.isSuccessful) response.body.string() else null
                    if (text == null) {
                        ProbeResult(Line(base), null)
                    } else {
                        ProbeResult(Line(base, took), parsePayload(text))
                    }
                }
        } catch (e: IOException) {
            Log.d(TAG, "探测 $base 失败：${e.message}")
            ProbeResult(Line(base), null)
        }
    }

    private suspend fun fetchConfig(base: String): AppConfigPayload? = withContext(Dispatchers.IO) {
        runCatching {
            client.newCall(Request.Builder().url(apiUrl(base, "app_config")).build())
                .execute()
                .use { response ->
                    if (response.isSuccessful) parsePayload(response.body.string()) else null
                }
        }.getOrNull()
    }

    /**
     * `app_config` 的 `data.payload` 是**一个 JSON 字符串**，需要**二次解析**。
     * 任何一层失败都返回 `null`（探测场景下不值得抛，降级成「这条线路没有配置」即可）。
     */
    private fun parsePayload(body: String): AppConfigPayload? = runCatching {
        val envelope = json.decodeFromString<ApiEnvelope<AppConfigData>>(body)
        envelope.data?.let { json.decodeFromString<AppConfigPayload>(it.payload) }
    }.onFailure { Log.d(TAG, "解析 app_config 失败：${it.message}") }
        .getOrNull()

    companion object {
        private const val TAG = "LineManager"

        /** 本地种子。首次启动时服务端列表还是空的，只能靠这几条先连上。 */
        val SEED_LINES = listOf(
            "https://api.wnacgapp1.date",
            "https://api.wnacgapp2.date",
            "https://api.wnapi1.cfd",
            "https://api.wnapi2.cfd",
        )

        /**
         * 首次启动时的图片域名兜底。
         *
         * `qy0.ru` 排第一 —— 实测 `img5.qy0.ru` 可直连返回 200。
         * `wnimg*.cfd` 是**裸域名**，必须与原 subdomain 拼接后才能用（见 `ImageHostMapper`）。
         */
        val DEFAULT_IMG_DOMAINS = listOf(
            "qy0.ru",
            "wnimg1.cfd",
            "wnimg2.cfd",
            "wnimg3.cfd",
            "wnimg4.cfd",
            "wnimg5.cfd",
        )
    }
}
