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
import kotlinx.coroutines.flow.update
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
    /**
     * 用户**手动固定**的线路；`null` = 自动择优。
     *
     * 和 [currentBase] 的区别：`currentBase` 是「这一刻实际在用的」，
     * 会随失败切换漂移；`pinnedBase` 是**用户意图**，只有主动解除或探测到
     * 它确实不可达时才会变。
     */
    val pinnedBase: String? = null,
    val imgDomains: List<String> = emptyList(),
    /** 用户手选的图片裸域名；`null` = 按延迟自动排序 */
    val pinnedImgDomain: String? = null,
    /** 图片域名 → TTFB，探测过才有值 */
    val imgRtt: Map<String, Long> = emptyMap(),
    val probing: Boolean = false,
    val probingImg: Boolean = false,
    val lastError: String? = null,
) {
    val isPinned: Boolean get() = pinnedBase != null

    val isImgPinned: Boolean get() = pinnedImgDomain != null

    /**
     * 实际该用的图片域名顺序：固定的排第一，其余按 TTFB 升序（没测过的排最后）。
     *
     * 这是 Phase 5 的杠杆点 —— 全 App 的封面都走 `ApiUrls.coverUrl(cover, imgDomains)`，
     * 而它只看 `first()`。把它喂给各个界面，用户的域名选择就自动生效，
     * 首页 / 搜索 / 详情 / 书架一行都不用改。
     */
    val orderedImgDomains: List<String>
        get() = imgDomains.sortedWith(
            compareBy(
                { it != pinnedImgDomain },
                { imgRtt[it] ?: Long.MAX_VALUE },
            ),
        )
}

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
 * ## 固定 / 自动
 *
 * 用户可以在设置里手动固定一条线路。固定之后 [refresh] **只更新各条的 RTT，
 * 不再抢走 [LinesUiState.currentBase]** —— 否则每次进设置页自动探测一次，
 * 手动选择就被静默覆盖了。只有探测发现固定的那条**不可达**时才自动解除。
 *
 * 运行时的一次 [IOException] 不算数：只做 60s 降权，不解除固定。
 *
 * ## 为什么只在这里裸用 OkHttp
 *
 * `app_config` 是**引导阶段**的接口 —— 它要用来确定线路，所以不能反过来依赖线路。
 * 其余接口一律走 `WnacgService` + [withLine]。
 */
class LineManager(
    /** 探测专用（无限速、不复用连接），见 `HttpClients.probe` */
    private val client: OkHttpClient,
    private val json: Json,
    private val settings: SettingsStore,
    private val imgProbe: ImageDomainProbe,
) {

    private val _state = MutableStateFlow(LinesUiState(imgDomains = DEFAULT_IMG_DOMAINS))
    val state: StateFlow<LinesUiState> = _state.asStateFlow()

    /** 固定的从域名优先的有序列表，供 `ImageHostMapper` 使用。 */
    val imgDomains: List<String> get() = _state.value.orderedImgDomains

    /** 固定线路刚失败过的时刻。避免每次请求都先白等一遍超时。 */
    @Volatile
    private var pinnedUnhealthyAt: Long = 0L

    /** 冷启动用：先把持久化的状态恢复出来，不发任何请求。 */
    suspend fun bootstrapIfNeeded() {
        if (_state.value.lines.isNotEmpty()) return
        val persisted = runCatching { settings.knownLines.first() }.getOrNull().orEmpty()
        val domains = runCatching { settings.imgDomains.first() }.getOrNull().orEmpty()
        val pinned = runCatching { settings.selectedLine.first() }.getOrNull()
        val pinnedImg = runCatching { settings.pinnedImgDomain.first() }.getOrNull()
        val pinnedLine = persisted.firstOrNull { it.baseUrl == pinned }

        _state.value = LinesUiState(
            lines = persisted.map { Line(it.baseUrl, it.rttMs) },
            // ⚠️ 固定线路**优先于**「最快的」—— 哪怕它持久化的 rttMs 是 null。
            // 真不可达时由 refresh() 解除固定，withLine 也会自动回落。
            currentBase = pinnedLine?.baseUrl
                ?: persisted.firstOrNull { it.rttMs != null }?.baseUrl,
            pinnedBase = pinnedLine?.baseUrl,
            imgDomains = domains.ifEmpty { DEFAULT_IMG_DOMAINS },
            pinnedImgDomain = pinnedImg,
        )
    }

    /** 探测全部线路、拉 `app_config`、合并服务端列表并持久化。 */
    suspend fun refresh() {
        _state.update { it.copy(probing = true, lastError = null) }
        try {
            val known = (SEED_LINES + settings.knownLines.first().map { it.baseUrl }).distinct()

            // ① 探测已知线路
            val first = probeAll(known)
            val best = first.filter { it.line.isReachable }.minByOrNull { it.line.rttMs!! }
            if (best == null) {
                _state.update { it.copy(
                    lines = first.map { it.line },
                    probing = false,
                    lastError = "所有 ${first.size} 条线路均不可达",
                ) }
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

            // ④ 择优。**固定线路可达就不动它** —— 这是与旧实现最关键的差别。
            val pinned = _state.value.pinnedBase
            val pinnedLine = merged.firstOrNull { it.baseUrl == pinned }
            val pinDropped = pinned != null && pinnedLine?.isReachable != true
            val current = when {
                pinnedLine?.isReachable == true -> pinnedLine.baseUrl
                else -> merged.firstOrNull { it.isReachable }?.baseUrl
            } ?: merged.first().baseUrl

            _state.update { it.copy(
                lines = merged,
                currentBase = current,
                pinnedBase = if (pinDropped) null else pinned,
                imgDomains = payload?.domains?.img.orEmpty().ifEmpty { DEFAULT_IMG_DOMAINS },
                probing = false,
                lastError = if (pinDropped) "固定的线路探测不可达，已切回自动选择" else null,
            ) }
            pinnedUnhealthyAt = 0L

            settings.setKnownLines(merged.map { SettingsStore.LineRecord(it.baseUrl, it.rttMs) })
            settings.setImgDomains(_state.value.imgDomains)
            // ⚠️ 不要在这里写 setSelectedLine(current) —— 那等于每次探测都做一次
            // 「自动固定」，用户的手动选择永远会被下一轮探测覆盖。
            // selected_line 现在只由 select()/reset() 写。
            if (pinDropped) settings.clearSelectedLine()
        } catch (e: Exception) {
            Log.e(TAG, "刷新线路失败", e)
            _state.update { it.copy(probing = false, lastError = e.message ?: "未知错误") }
        }
    }

    /** 单独测一条线路的延迟，只更新这一条。 */
    suspend fun probeOne(base: String): Line {
        val line = probe(base).line
        _state.update { it.copy(
            lines = _state.value.lines
                .map { if (it.baseUrl == base) line else it }
                .sortedWith(compareBy({ !it.isReachable }, { it.rttMs ?: Long.MAX_VALUE })),
        ) }
        return line
    }

    /**
     * 手动固定一条线路。
     *
     * 固定的是**用户意图**，之后 [refresh] 不会再抢走它。
     */
    suspend fun select(base: String) {
        val line = _state.value.lines.firstOrNull { it.baseUrl == base } ?: return
        _state.update { it.copy(
            currentBase = line.baseUrl,
            pinnedBase = line.baseUrl,
            lastError = null,
        ) }
        pinnedUnhealthyAt = 0L
        settings.setSelectedLine(line.baseUrl)
    }

    /** 解除固定，回到自动择优。 */
    suspend fun reset() {
        val fastest = _state.value.lines
            .filter { it.isReachable }
            .minByOrNull { it.rttMs ?: Long.MAX_VALUE }
        _state.update { it.copy(
            pinnedBase = null,
            currentBase = fastest?.baseUrl ?: _state.value.currentBase,
            lastError = null,
        ) }
        pinnedUnhealthyAt = 0L
        settings.clearSelectedLine()
    }

    /** 探测每个图片域名的 TTFB。样本不足时返回空表并留下提示。 */
    suspend fun probeImgDomains(): Map<String, Long> {
        _state.update { it.copy(probingImg = true) }
        val raw = imgProbe.sample()
        if (raw == null) {
            _state.update { it.copy(
                probingImg = false,
                lastError = "拿不到图片样本，先随便浏览一下首页再试",
            ) }
            return emptyMap()
        }
        val rtt = imgProbe.probeAll(raw, _state.value.imgDomains)
        _state.update { it.copy(imgRtt = rtt, probingImg = false) }
        if (rtt.isEmpty()) {
            _state.update { it.copy(lastError = "所有图片域名都探测失败") }
        }
        return rtt
    }

    /** 手动固定一个图片域名。 */
    suspend fun selectImgDomain(domain: String) {
        _state.update { it.copy(pinnedImgDomain = domain) }
        settings.setPinnedImgDomain(domain)
    }

    /** 解除图片域名固定，回到按延迟自动排序。 */
    suspend fun resetImgDomain() {
        _state.update { it.copy(pinnedImgDomain = null) }
        settings.setPinnedImgDomain(null)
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
                    _state.update { it.copy(currentBase = base) }
                }
                return result
            } catch (e: IOException) {
                Log.w(TAG, "线路 $base 失败，切下一条：${e.message}")
                // 固定线路失败也**不解除固定** —— 一次瞬时 IOException 不该悄悄
                // 丢掉用户的选择，只做 60s 降权。解除固定在 refresh() 里做。
                if (base == _state.value.pinnedBase) {
                    pinnedUnhealthyAt = System.currentTimeMillis()
                    _state.update { it.copy(
                        lastError = "固定线路暂时不可达，正在临时使用其它线路",
                    ) }
                }
                lastError = e
            }
        }
        throw lastError ?: IOException("没有可用线路")
    }

    /** 固定的（若健康）优先，然后当前线路，其余按延迟升序，探测失败的排最后。 */
    private fun orderedBases(): List<String> {
        val s = _state.value
        val healthyPin = s.pinnedBase
            ?.takeIf { System.currentTimeMillis() - pinnedUnhealthyAt > PINNED_COOLDOWN_MS }
        val sorted = s.lines
            .sortedWith(compareBy({ !it.isReachable }, { it.rttMs ?: Long.MAX_VALUE }))
            .map { it.baseUrl }
        // 指定了固定线路且健康时，它必须是第一个 —— 否则会先白等当前线路的超时
        val head = if (healthyPin != null) listOf(healthyPin, s.currentBase) else listOf(s.currentBase)
        return (head.filterNotNull() + sorted + SEED_LINES).distinct()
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
                    // ⚠️ 先取时间戳再读 body：`app_config` 的 payload 是嵌套 JSON 字符串，
                    // 服务端现拼，解析和传输耗时会把网络 RTT 淹掉。
                    val took = (System.nanoTime() - start) / 1_000_000
                    if (!response.isSuccessful) {
                        ProbeResult(Line(base), null)
                    } else {
                        ProbeResult(Line(base, took), parsePayload(response.body.string()))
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

        /** 固定线路连续失败后的降权时长。 */
        private const val PINNED_COOLDOWN_MS = 60_000L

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
