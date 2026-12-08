package com.nekotoon.app.data.net

import android.os.SystemClock
import android.util.Log
import com.nekotoon.app.data.api.ApiException
import com.nekotoon.app.data.api.apiBodyCode
import com.nekotoon.app.data.api.apiUrl
import com.nekotoon.app.data.api.dto.ApiEnvelope
import com.nekotoon.app.data.api.dto.AppConfigData
import com.nekotoon.app.data.api.dto.AppConfigPayload
import com.nekotoon.app.data.prefs.SettingsStore
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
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

/**
 * 线路池的状态。
 *
 * ## 模型：**永远有一条固定的线路，永远不自动测速**
 *
 * - [currentBase] / [pinnedBase] 现在是**同一个东西**（保留两个字段只是因为
 *   [currentBase] 在状态还没恢复出来时可以是 null，读的地方要能回落）
 * - 首次安装直接定 [LineManager.DEFAULT_BASE]，**零请求**
 * - 想换线路只有两条路：点某一行（[LineManager.select]），
 *   或者点顶栏 ↻ 测速（[LineManager.refresh]，测完自动切最快的那条）
 *
 * 以前这里是「自动择优 + 失败自动切换」，那是个请求放大器：
 * 每次进设置页探一轮、失败时一条请求放大成 N 条，出口 IP 被限速时
 * 会变成「重试 → 更被限速」的自锁。现在全 App 没有任何自动探测点。
 */
data class LinesUiState(
    val lines: List<Line> = emptyList(),
    /** 当前在用的线路。状态未就绪时为 `null`，读的地方回落到 [LineManager.DEFAULT_BASE]。 */
    val currentBase: String? = null,
    /** 用户定下的那条。语义上和 [currentBase] 相同，见类注释。 */
    val pinnedBase: String? = null,
    val imgDomains: List<String> = emptyList(),
    /** 用户定下的图片裸域名。**永远非空** —— 首次安装就是 [LineManager.DEFAULT_IMG_DOMAINS] 的第一条。 */
    val pinnedImgDomain: String? = null,
    /** 图片域名 → TTFB，探测过才有值 */
    val imgRtt: Map<String, Long> = emptyMap(),
    /** 整轮接口线路测速在跑。分组标题那个 ↻ 的转圈看它。 */
    val probing: Boolean = false,
    /** 整轮图片域名测速在跑。 */
    val probingImg: Boolean = false,
    /**
     * **正在探测的那一条**接口线路。`null` = 没有在测。
     *
     * ⚠️ 是单值不是 `Set<String>`。测速已经改成**串行**了，同一时刻最多只有一条在飞；
     * 用集合会诱导调用方把整个等待队列都标成"正在测"，那正好又变回「所有行一起转圈」——
     * 和这次要修的现象一模一样。
     */
    val probingBase: String? = null,
    /** **正在探测的那一个**图片域名。同上，串行所以是单值。 */
    val probingImgDomain: String? = null,
    /**
     * 整轮接口测速的冷却截止时刻（`SystemClock.elapsedRealtime()`）。
     *
     * `0` = 没有冷却。**只由 [LineManager.refresh] 设**，[LineManager.probeOne] 不设 ——
     * 单条测速只发 1 个请求，是排查工具，不该被冷却挡。
     *
     * ⚠️ 用 `elapsedRealtime` 而不是墙钟：用户改系统时间不该能绕过冷却。
     */
    val probeCooldownUntilMs: Long = 0L,
    val lastError: String? = null,
) {
    /**
     * 实际该用的图片域名：**用户在设置页选的那个排第一**，其余保持下发/内置顺序。
     *
     * ⚠️ **不按测速结果排序。** 2026-09-18 删掉了这里的 RTT 排序：
     * 全 App 只用一个全局图片域名，用哪个**只由用户的选择决定**，
     * 程序不许根据实测数据自己挑。`imgRtt` 仍然采集并在设置页展示给用户看，
     * 但**不参与选择**。
     *
     * 顺序仍然保留（而不是只留一个），是因为 [imgDomains] 是内置列表，
     * 用户没选过时得有个稳定的默认 —— 那是 [DEFAULT_IMG_DOMAINS] 的第一条，
     * 是个写死的值，不是跑出来的值。
     */
    val orderedImgDomains: List<String>
        get() = imgDomains.sortedBy { it != pinnedImgDomain }
}

/**
 * 线路池：种子 ∪ 服务端下发，去重、探测、持久化。
 *
 * ## 模型：永远有一条固定的线路，永远不自动测速
 *
 * - **首次安装**直接定 [DEFAULT_BASE]（种子第一条），**零请求**即可开始工作
 * - **冷启动**用持久化的那条，同样零请求
 * - **想换线路只有两条路**：[select]（点设置页里的某一行）或
 *   [refresh]（点顶栏 ↻ 测速，测完自动切最快的那条）
 *
 * 接口线路和图片线路是两套独立的设置，但**模型完全一样**：
 * 平时固定用一条，想换就手动测一次。
 *
 * ## ⚠️ 为什么把「自动择优」整套删了
 *
 * 旧实现里 `refresh()` 会在每次进设置页时被自动调用（`SettingsViewModel.init`），
 * 一次要打 8~10 个请求。更糟的是它有个**自锁**：
 * 「探测失败 → 重试 → 更被限速 → 再重试」，出口 IP 一旦被限速就再也出不来。
 * 出口 IP 是共用的（校园网 / 公共 WiFi），触发门槛比想象中低。
 *
 * 另外旧实现还会在失败时**依次重试所有线路**，把一次请求放大成 N 次 ——
 * 在被限速的场景下这等于火上浇油。现在 [withLine] 失败就失败。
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
    /** 接口签名。测速前先预热 token，403 时作废重签。 */
    private val signer: ApiSigner,
) {

    private val _state = MutableStateFlow(LinesUiState(imgDomains = DEFAULT_IMG_DOMAINS))
    val state: StateFlow<LinesUiState> = _state.asStateFlow()

    /** 固定的从域名优先的有序列表，供 `ImageHostMapper` 使用。 */
    val imgDomains: List<String> get() = _state.value.orderedImgDomains

    /** 冷启动用：先把持久化的状态恢复出来，**不发任何请求**。 */
    suspend fun bootstrapIfNeeded() {
        if (_state.value.lines.isNotEmpty()) return
        val rawPersisted = runCatching { settings.knownLines.first() }.getOrNull().orEmpty()
        val persisted = rawPersisted.filter { isActiveApiLine(it.baseUrl) }
        val rawDomains = runCatching { settings.imgDomains.first() }.getOrNull().orEmpty()
        val domains = normalizeImgDomains(rawDomains)
        val pinned = runCatching { settings.selectedLine.first() }.getOrNull()
        val pinnedImg = runCatching { settings.pinnedImgDomain.first() }.getOrNull()
            ?.let(::normalizeImgDomain)
            ?.takeIf { it.isNotBlank() }

        val activePinned = pinned?.takeIf { isActiveApiLine(it) }?.let(::normalizeApiBase)
        val pinnedLine = persisted.firstOrNull { normalizeApiBase(it.baseUrl) == activePinned }

        // 首次安装或旧版持久化线路全部废弃时，立刻定下有效默认线路（零请求）。
        val defaultBase = persisted.firstOrNull { it.rttMs != null }?.baseUrl
            ?: persisted.firstOrNull()?.baseUrl
            ?: SEED_LINES.first()
        val selected = pinnedLine?.baseUrl ?: defaultBase

        // 旧默认图片池（含已下架的 wnimg5.cfd 且无 wnimg6.cfd）自动迁移到 1.2.5 OTA 列表。
        val resolvedDomains = if (domains.isEmpty() || ("wnimg5.cfd" in domains && "wnimg6.cfd" !in domains)) {
            DEFAULT_IMG_DOMAINS
        } else {
            domains
        }
        val resolvedPinnedImg = pinnedImg?.takeIf { it in resolvedDomains } ?: resolvedDomains.first()

        _state.value = LinesUiState(
            lines = persisted.map { Line(normalizeApiBase(it.baseUrl), it.rttMs) }
                .distinctBy { it.baseUrl }
                .ifEmpty { SEED_LINES.map { Line(it) } },
            currentBase = selected,
            pinnedBase = selected,
            imgDomains = resolvedDomains,
            pinnedImgDomain = resolvedPinnedImg,
        )

        // 仅在缺失或剔除了废弃线路时回写 DataStore，避免每次启动空写。
        if (persisted.size != rawPersisted.size && persisted.isNotEmpty()) {
            runCatching { settings.setKnownLines(persisted) }
        }
        if (pinnedLine == null || pinned != selected) {
            runCatching { settings.setSelectedLine(selected) }
        }
        if (resolvedDomains != rawDomains && rawDomains.isNotEmpty()) {
            runCatching { settings.setImgDomains(resolvedDomains) }
        }
        if (pinnedImg == null || pinnedImg != resolvedPinnedImg) {
            runCatching { settings.setPinnedImgDomain(resolvedPinnedImg) }
        }
    }

    /**
     * **手动**测速：探测全部线路、拉 `app_config`、合并服务端列表、**切到最快的那条**、持久化。
     *
     * ## 只由用户点 ↻ 触发，绝不自动调用
     *
     * 一次要打 8~10 个请求（探 N 条 + 拉 `app_config` + 对新发现的线路再探一轮）。
     * 以前它在 `SettingsViewModel.init` 里被无条件调用，等于每次进设置页都来一轮 ——
     * 出口 IP 被限速时还会「重试 → 更被限速」自锁。现在**没有任何自动调用点**。
     *
     * ## 测完就切最快的
     *
     * 既然这是用户主动要求的一次测速，结果就该直接生效 ——
     * 测完把最快的那条固定下来（[LinesUiState.pinnedBase]），与旧行为一致。
     * 平时不测速时，用的始终是用户上次定下的那条，不会自己漂。
     */
    suspend fun refresh() {
        // 冷却期内直接不动。界面那边也会把 ↻ 换成倒计时，这里是第二道闸 ——
        // 别指望界面永远拦住（快速连点、无障碍服务、程序化调用都能绕过去）。
        val now = SystemClock.elapsedRealtime()
        if (now < _state.value.probeCooldownUntilMs) {
            Log.d(TAG, "测速冷却中，跳过这轮")
            return
        }
        // 冷却从**这一轮开始**计时，不是结束后 ——
        // 否则"开始 → 立刻取消 → 再开始"可以无限重试。
        _state.update {
            it.copy(probing = true, lastError = null, probeCooldownUntilMs = now + PROBE_COOLDOWN_MILLIS)
        }
        try {
            // ⚠️ **探测顺序 = 显示顺序。**
            //
            // 这里以前是 `SEED_LINES + knownLines`，而列表显示的是**上一轮排完序**的结果
            // （可达到前、快的在前）。两者对不上，串行测速时那个转圈就会在行与行之间乱跳 ——
            // 用户看到的是「第 3 行在转，然后第 1 行，然后第 5 行」。
            //
            // 现在先把当前显示顺序摆在前面，再补上还没进列表的（首次启动时列表是空的，
            // 就完全按种子顺序来）。
            val known = filterActiveApiLines(
                _state.value.lines.map { it.baseUrl } +
                    SEED_LINES +
                    settings.knownLines.first().map { it.baseUrl },
            )

            // ① 串行探测已知线路。每回来一条就写回一条，且不排序。
            val first = probeSerially(
                bases = known,
                onStart = { base -> _state.update { it.copy(probingBase = base) } },
                onResult = { result ->
                    _state.update { s -> s.copy(lines = s.lines.withProbed(result.line)) }
                },
            )
            val best = first.filter { it.line.isReachable }.minByOrNull { it.line.rttMs!! }

            // ② 从最快线路拉 app_config；若全部不可达且非限速，则尝试控制面域名兜底。
            val payload: AppConfigPayload? = if (best != null) {
                best.payload ?: fetchConfig(best.line.baseUrl)
            } else {
                val allThrottled = first.isNotEmpty() && first.all { it.throttled }
                if (allThrottled) {
                    _state.update {
                        it.copy(
                            lines = first.map { r -> r.line },
                            probing = false,
                            lastError = THROTTLED_MESSAGE,
                        )
                    }
                    return
                }
                rescueConfigFromControlOrigins()
            }

            // ③ 服务端下发的线路里，只探测没见过且未废弃的新线路。
            val fresh = filterActiveApiLines(payload?.domains?.api.orEmpty()).filter { it !in known }
            val second = if (fresh.isEmpty()) emptyList() else probeSerially(
                bases = fresh,
                onStart = { base -> _state.update { it.copy(probingBase = base) } },
                onResult = { result ->
                    _state.update { s -> s.copy(lines = s.lines.withProbed(result.line)) }
                },
            )

            val merged = (first + second)
                .distinctBy { it.line.baseUrl }
                .sortedWith(compareBy({ !it.line.isReachable }, { it.line.rttMs ?: Long.MAX_VALUE }))
                .map { it.line }

            val fastest = merged.firstOrNull { it.isReachable }?.baseUrl
            if (fastest == null) {
                _state.update {
                    it.copy(
                        lines = merged,
                        probing = false,
                        lastError = "所有 ${merged.size} 条线路均不可达",
                    )
                }
                return
            }

            val nextImgDomains = normalizeImgDomains(payload?.domains?.img.orEmpty())
                .ifEmpty { DEFAULT_IMG_DOMAINS }

            // 整轮里唯一一次重排。
            _state.update {
                it.copy(
                    lines = merged,
                    currentBase = fastest,
                    pinnedBase = fastest,
                    imgDomains = nextImgDomains,
                    pinnedImgDomain = it.pinnedImgDomain?.takeIf { d -> d in nextImgDomains }
                        ?: nextImgDomains.first(),
                    lastError = null,
                )
            }

            settings.setKnownLines(merged.map { SettingsStore.LineRecord(it.baseUrl, it.rttMs) })
            settings.setImgDomains(_state.value.imgDomains)
            settings.setSelectedLine(fastest)
            _state.value.pinnedImgDomain?.let { settings.setPinnedImgDomain(it) }
        } catch (e: CancellationException) {
            // ⚠️ **必须原样抛出。** `CancellationException` 也是 `Exception`，
            // 被下面那个 catch 吃掉的话协程的取消语义就断了 —— 而「用户退出页面就停止测速」
            // 正是靠取消实现的。
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "刷新线路失败", e)
            _state.update { it.copy(lastError = e.message ?: "未知错误") }
        } finally {
            // 归零放 finally：取消路径（用户退出页面）也要走到这里，
            // 否则下次进来会看到一堆永远不会灭的转圈。
            // `MutableStateFlow.update` 不挂起，在已取消的协程里照样能执行。
            _state.update { it.copy(probing = false, probingBase = null) }
        }
    }

    /**
     * 把刚测出来的一条写回列表：**有就替换，没有就追加**。
     *
     * 两种都要 —— ① 测已知线路时它在表里，② 测服务端新下发的线路时它不在。
     * **不排序**：排序只在 [refresh] 结尾做一次。
     */
    private fun List<Line>.withProbed(line: Line): List<Line> =
        if (any { it.baseUrl == line.baseUrl }) {
            map { if (it.baseUrl == line.baseUrl) line else it }
        } else {
            this + line
        }

    /** 单独测一条线路的延迟，只更新这一条。 */
    suspend fun probeOne(base: String) {
        _state.update { it.copy(probingBase = base) }
        try {
            val result = probe(base)
            _state.update { s ->
                s.copy(
                    // ⚠️ 不排序。`lines` 的顺序只在「重测全部」结尾变一次 ——
                    // 单条测速顺手重排，就是「点一条像是全部重测」那个错觉的来源。
                    lines = s.lines.withProbed(
                        // ⚠️ 被限速时**保留原来那条**：`result.line` 在限速路径上 rtt 是 null，
                        // 直接写回去会把这一行从「120 ms」抹成「未测速」—— 那是在丢已有信息。
                        if (result.throttled) {
                            s.lines.firstOrNull { it.baseUrl == base } ?: result.line
                        } else {
                            result.line
                        },
                    ),
                    // 被限速 ≠ 不可达。整轮重测早就分开报这两种情况了，
                    // 单条这边以前一律回落成「未测速」，是同一类误导。
                    lastError = if (result.throttled) THROTTLED_MESSAGE else s.lastError,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "单条测速失败 $base", e)
        } finally {
            _state.update { it.copy(probingBase = null) }
        }
    }

    /**
     * 手动选定一条线路。这是换线路的**唯一**入口
     * （除了设置页的 ↻ 测速会自动选最快的那条）。
     */
    suspend fun select(base: String) {
        val line = _state.value.lines.firstOrNull { it.baseUrl == base } ?: return
        _state.update { it.copy(
            currentBase = line.baseUrl,
            pinnedBase = line.baseUrl,
            lastError = null,
        ) }
        settings.setSelectedLine(line.baseUrl)
    }

    /** 恢复默认线路：种子列表第一条。 */
    suspend fun reset() {
        val fallback = DEFAULT_BASE
        _state.update { it.copy(
            currentBase = fallback,
            pinnedBase = fallback,
            lastError = null,
        ) }
        settings.setSelectedLine(fallback)
    }

    /**
     * **手动**给图片域名测速，测完**切到最快的那条**。
     *
     * 和 [refresh] 一样，只由用户点 ↻ 触发，没有任何自动调用点 ——
     * 图片域名和接口线路是两套独立的设置，但模型完全一致：
     * 平时固定用一条，想换就手动测一次。
     */
    suspend fun probeImgDomains(): Map<String, Long> {
        // 冷却 / 计时和接口那一轮**共用同一个时钟**：从服务端看就是同一个 IP、
        // 同一套限制，用户也不该刚测完线路就立刻再打一轮图片。
        val now = SystemClock.elapsedRealtime()
        if (now < _state.value.probeCooldownUntilMs) {
            Log.d(TAG, "测速冷却中，跳过图片这一轮")
            return emptyMap()
        }
        // 同时把 `imgRtt` 清空：这是一轮**重新测量**，留着上一轮的数字会让
        // 「已经测过、还在测」两种行看起来一样。清掉之后数字逐条落回来，进度一目了然。
        _state.update {
            it.copy(
                probingImg = true,
                imgRtt = emptyMap(),
                probeCooldownUntilMs = now + PROBE_COOLDOWN_MILLIS,
            )
        }
        try {
            val raw = imgProbe.sample()
            if (raw == null) {
                _state.update { it.copy(lastError = "拿不到图片样本，先随便浏览一下首页再试") }
                return emptyMap()
            }
            val rtt = imgProbe.probeAll(
                raw = raw,
                // ⚠️ 用 `orderedImgDomains`（选中的排第一）而不是 `imgDomains`（原始顺序）——
                // 前者才是**屏幕上从上到下的顺序**。用后者的话，串行的转圈会从中间某一行
                // 莫名其妙地开始跳。同 [refresh] 里那个「探测顺序 = 显示顺序」。
                domains = _state.value.orderedImgDomains,
                onStart = { domain -> _state.update { it.copy(probingImgDomain = domain) } },
                // 逐条写回。不在最后一次性覆盖整个 map —— 那样数字会同一帧全蹦出来。
                onResult = { domain, ms ->
                    if (ms != null) {
                        _state.update { it.copy(imgRtt = it.imgRtt + (domain to ms)) }
                    }
                },
            )
            // 测速结果直接生效：把最快的那个固定下来
            val fastest = rtt.minByOrNull { it.value }?.key
            _state.update { it.copy(pinnedImgDomain = fastest ?: it.pinnedImgDomain) }
            if (fastest != null) runCatching { settings.setPinnedImgDomain(fastest) }
            if (rtt.isEmpty()) {
                _state.update { it.copy(lastError = "所有图片域名都探测失败") }
            }
            return rtt
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "图片域名测速失败", e)
            _state.update { it.copy(lastError = e.message ?: "未知错误") }
            return emptyMap()
        } finally {
            _state.update { it.copy(probingImg = false, probingImgDomain = null) }
        }
    }

    /**
     * **单独**测一个图片域名的 TTFB，只更新这一个。
     *
     * 和整轮测速的关系，同 [probeOne] 与 [refresh]：只报数，**不动
     * [LinesUiState.pinnedImgDomain]** —— 换用哪个是用户的决定，单测一次不该把它改掉
     * （整轮测速才自动择优，那是"我要重新选一条"的明确意图）。
     *
     * 也不需要给 `ImageDomainProbe` 开新接口：`probeAll(raw, listOf(domain))` 本来就是
     * 单条测，回调和串行循环在那里是同一套。
     */
    suspend fun probeImgDomain(domain: String) {
        _state.update { it.copy(probingImgDomain = domain) }
        try {
            val raw = imgProbe.sample()
            if (raw == null) {
                _state.update { it.copy(lastError = "拿不到图片样本，先随便浏览一下首页再试") }
                return
            }
            val rtt = imgProbe.probeAll(raw = raw, domains = listOf(domain))
            rtt[domain]?.let { ms ->
                _state.update { it.copy(imgRtt = it.imgRtt + (domain to ms)) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "图片域名单条测速失败 $domain", e)
        } finally {
            _state.update { it.copy(probingImgDomain = null) }
        }
    }

    /** 手动固定一个图片域名。 */
    suspend fun selectImgDomain(domain: String) {
        _state.update { it.copy(pinnedImgDomain = domain) }
        settings.setPinnedImgDomain(domain)
    }

    /** 恢复默认的图片域名（`qy0.ru`）。 */
    suspend fun resetImgDomain() {
        val fallback = DEFAULT_IMG_DOMAINS.first()
        _state.update { it.copy(pinnedImgDomain = fallback) }
        settings.setPinnedImgDomain(fallback)
    }

    /**
     * 用**当前固定的那条线路**执行 [block]。失败就失败，不换别的线路重试。
     *
     * ## 为什么不做失败降级
     *
     * 1. **线路是用户定下的**，自动换等于绕过他的选择 —— 而且他无从知道换过
     * 2. 失败降级会把**一次请求放大成 N 次**。出口被限速时这是致命的：
     *    请求越多越出不来
     * 3. 结果是可预测的：连不上就报错，用户去设置页点一次 ↻ 就能重新定一条
     *
     * 换线路的唯一入口是设置页的「重新探测」。
     */
    suspend fun <T> withLine(block: suspend (base: String) -> T): T {
        val base = currentBase()
        return try {
            block(base)
        } catch (e: ApiException) {
            // 403 = 签名校验失败。token 提前失效时重签一次就能过；
            // 第二次还 403 就是真的被拒，原样抛给界面。
            if (e.code != SIGNATURE_REJECTED_CODE) throw e
            signer.invalidate(base)
            block(base)
        }
    }

    /** 当前线路。状态还没恢复出来时回落到种子第一条，保证任何时候都有得用。 */
    private fun currentBase(): String =
        _state.value.currentBase ?: SEED_LINES.first()

    private class ProbeResult(
        val line: Line,
        val payload: AppConfigPayload?,
        /** 这条探测拿到的是**限速**响应，结果作废。见 [probe]。 */
        val throttled: Boolean = false,
    )

    /**
     * 串行探一组线路。间隔、取消语义全在 [probeSequentially] 里 —— 和图片域名那套
     * **共用同一个实现**，改节奏只改那一处。
     */
    private suspend fun probeSerially(
        bases: List<String>,
        onStart: suspend (String) -> Unit = {},
        onResult: suspend (ProbeResult) -> Unit = {},
    ): List<ProbeResult> = probeSequentially(
        items = bases,
        // `probe()` 永远不返回 null（连不上也是一条 rtt=null 的 Line），
        // 所以这里的 `result != null` 判断是形式上的。
        action = { base -> probe(base) },
        onStart = onStart,
        onResult = { _, result -> result?.let { onResult(it) } },
    )

    private suspend fun probe(base: String): ProbeResult = withContext(Dispatchers.IO) {
        // 先握手再计时：token 的有效期是小时级，那一次额外往返不该算进线路 RTT
        signer.warmUp(base)
        val start = System.nanoTime()
        try {
            client.newCall(Request.Builder().url(apiUrl(base, "app_config")).build())
                .execute()
                .use { response ->
                    // ⚠️ 先取时间戳再读 body：`app_config` 的 payload 是嵌套 JSON 字符串，
                    // 服务端现拼，解析和传输耗时会把网络 RTT 淹掉。
                    val took = (System.nanoTime() - start) / 1_000_000
                    if (!response.isSuccessful) {
                        return@use ProbeResult(Line(base), null)
                    }
                    val body = response.body.string()

                    // ⚠️ **必须看 body 的 code，不能只看 HTTP 状态码。**
                    // 这个接口恒返回 HTTP 200、错误写在 body 里（见 `unwrap()` 的说明）。
                    // 被限速时 body 是 `code=429`，但那也是一个「成功」的 HTTP 响应 ——
                    // 不判它的话，限速回复会被当成探测成功，而且**限速回复通常比正常响应还快**
                    // （服务端直接拒掉、没走后面的逻辑），于是它会排到最前面被选成最快线路。
                    // 结果就是：被限速的机器上，所有线路都显示「很快」，但什么都拉不到。
                    val code = apiBodyCode(body)
                    if (code == RATE_LIMITED_CODE) {
                        Log.d(TAG, "探测 $base 被限速（code=$RATE_LIMITED_CODE），结果作废")
                        return@use ProbeResult(Line(base), null, throttled = true)
                    }
                    // 签名被拒 = 这条线路现在用不了，别报成一个「很快」的可用线路
                    if (code == SIGNATURE_REJECTED_CODE) {
                        Log.d(TAG, "探测 $base 签名被拒（code=$SIGNATURE_REJECTED_CODE），token 作废")
                        signer.invalidate(base)
                        return@use ProbeResult(Line(base), null)
                    }

                    ProbeResult(Line(base, took), parsePayload(body))
                }
        } catch (e: IOException) {
            Log.d(TAG, "探测 $base 失败：${e.message}")
            ProbeResult(Line(base), null)
        }
    }

    /** 已知 API 线路全部不可达时，尝试官方控制面域名兜底拉取 `app_config`。 */
    private suspend fun rescueConfigFromControlOrigins(): AppConfigPayload? {
        for (origin in CONTROL_ORIGINS) {
            val result = probe(origin)
            val payload = result.payload
            if (payload != null && filterActiveApiLines(payload.domains.api).isNotEmpty()) {
                Log.i(TAG, "通过控制面 $origin 恢复了最新线路池")
                return payload
            }
        }
        return null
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

        /** 接口自己的限速码。它写在 body 的 `code` 里，HTTP 状态码仍是 200。 */
        private const val RATE_LIMITED_CODE = 429

        /** 签名校验失败（`msg` = 簽名校驗失敗）。同样写在 body 的 `code` 里。 */
        private const val SIGNATURE_REJECTED_CODE = 403

        /**
         * 被限速时的提示。
         *
         * 特意说清「不是线路问题」—— 限速是**出口 IP** 的（校园网 / 公共 WiFi 的共用出口
         * 很容易撞上），换线路一点用都没有，换网络或等一会儿才对。
         *
         * ⚠️ 第二句是**行动指令**，别删：限速的正确反应是**停下来**，
         * 而一个正在看测速结果的用户最自然的反应恰恰是「再测一次看看」——
         * 那只会把限速拖得更久。
         */
        private const val THROTTLED_MESSAGE =
            "接口限速中（请求过于频繁）—— 不是线路问题。别继续测速了，换个网络或过一会儿再试"

        /**
         * 一轮测速之后的冷却（**接口和图片共用**）。
         *
         * 把「别反复测」从**建议**变成**机制** —— 页面顶上那条提醒谁都会划过去，
         * 但按钮点不动是真的点不动。冷却从**这一轮开始**就计时（不是结束后），
         * 所以"取消再立刻重来"也绕不过去。
         *
         * 两边共用一个时钟：从服务端看就是同一个 IP、同一套限制，
         * 用户也不该刚测完线路就立刻再打一轮图片。
         *
         * ⚠️ 只挡整轮。单条测速（每行的 ⊖）**不受冷却影响** —— 它只发 1 个请求，
         * 而且是排查某一条线路的工具，被冷却挡住就失去意义了。
         *
         * 两条探测之间的间隔不在这里，见 `ProbeSequence.kt` 的 `PROBE_GAP_MILLIS` ——
         * 那个由接口和图片**共用的那套串行探测**统一执行。
         */
        private const val PROBE_COOLDOWN_MILLIS = 60_000L

        /** 官方 1.2.5 OTA 确认已废弃的旧接口域名，加载与刷新时主动剔除。 */
        val DEPRECATED_API_LINES: Set<String> = setOf(
            "https://api.wnacgapp1.date",
            "https://api.wnacgapp2.date",
            "https://api.wnapi1.cfd",
            "https://api.wnapi2.cfd",
            "https://api.wnapi3.cfd",
            "https://api.wnapi4.cfd",
            "https://api.wnapi5.cfd",
            "https://api.wnfun1.buzz",
            "https://api.wnfun1.site",
        )

        /** 官方 1.2.5 OTA 控制面兜底域名（仅用于拉 `app_config`，不作为业务 API 线路）。 */
        val CONTROL_ORIGINS: List<String> = listOf(
            "https://beacon.flintmetric.com",
            "https://gateway.quarrynode.net",
        )

        private val CONTROL_ORIGIN_SET: Set<String> =
            CONTROL_ORIGINS.map(::normalizeApiBase).toSet()

        /** 本地种子（对齐官方 1.2.5 OTA）。首次启动时零请求直接使用第一条。 */
        val SEED_LINES = listOf(
            "https://api.wnfun2.buzz",
            "https://api.wnfun2.site",
            "https://api.wnfun3.buzz",
            "https://api.wnfun3.site",
        )

        /**
         * 默认线路：种子第一条。
         *
         * 首次安装直接定这一条（**零请求**，不等测速），设置页的「恢复默认线路」也回到它。
         */
        val DEFAULT_BASE: String = SEED_LINES.first()

        /**
         * 首次启动时的图片域名兜底（对齐官方 1.2.5 OTA prod 列表）。
         *
         * `qy0.ru` 排第一，`wnimg*.cfd` 为裸域名，需与原 subdomain 拼接后使用。
         */
        val DEFAULT_IMG_DOMAINS = listOf(
            "qy0.ru",
            "wnimg2.cfd",
            "wnimg1.cfd",
            "wnimg3.cfd",
            "wnimg4.cfd",
            "wnimg6.cfd",
        )

        /** 规范化接口 baseUrl（去首尾空白、去末尾斜杠、小写）。 */
        internal fun normalizeApiBase(raw: String): String =
            raw.trim().trimEnd('/').lowercase()

        /** 判断是否为有效业务 API 线路（排除已废弃旧域名与控制面域名）。 */
        internal fun isActiveApiLine(raw: String): Boolean {
            val norm = normalizeApiBase(raw)
            if (norm.isEmpty()) return false
            return norm !in DEPRECATED_API_LINES && norm !in CONTROL_ORIGIN_SET
        }

        /** 过滤废弃域名与控制面域名并去重保序。 */
        internal fun filterActiveApiLines(bases: List<String>): List<String> =
            bases.map(::normalizeApiBase)
                .filter(::isActiveApiLine)
                .distinct()

        /** 规范化图片裸域名（剥掉可能附带的 `https://` 前缀与末尾 `/`）。 */
        internal fun normalizeImgDomain(raw: String): String =
            raw.trim()
                .removePrefix("https://")
                .removePrefix("http://")
                .trimEnd('/')
                .lowercase()

        internal fun normalizeImgDomains(domains: List<String>): List<String> =
            domains.map(::normalizeImgDomain).filter { it.isNotBlank() }.distinct()
    }
}
