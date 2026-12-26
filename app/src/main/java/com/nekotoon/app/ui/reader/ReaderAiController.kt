package com.nekotoon.app.ui.reader

import android.graphics.Typeface
import com.nekotoon.app.data.api.ApiException
import com.nekotoon.app.data.api.dto.AlbumDetail
import com.nekotoon.app.data.api.dto.McolorQuotaData
import com.nekotoon.app.data.api.dto.McolorStatusData
import com.nekotoon.app.data.api.dto.MtrResultData
import com.nekotoon.app.data.api.dto.MtrStatusData
import com.nekotoon.app.data.prefs.MtrBg
import com.nekotoon.app.data.prefs.MtrConfig
import com.nekotoon.app.data.prefs.MtrFont
import com.nekotoon.app.data.prefs.MtrLang
import com.nekotoon.app.data.prefs.SettingsStore
import com.nekotoon.app.data.repo.AccountRepo
import com.nekotoon.app.data.repo.AccountState
import com.nekotoon.app.data.repo.AiRepo
import com.nekotoon.app.data.repo.FontLoadState
import com.nekotoon.app.data.repo.aiPageKey
import com.nekotoon.app.data.repo.isRetryableAiError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val MTR_POLL_MS = 3_000L
private const val MCOLOR_POLL_RUNNING_MS = 3_500L
private const val MCOLOR_POLL_QUEUED_MS = 5_000L
private const val AI_RETRY_POLL_MS = 6_000L
private val MTR_RESULT_BACKOFF_MS = longArrayOf(2_000L, 5_000L, 10_000L)

/** 登录和切换账号时刷新，昵称、头像等资料变动不重启轮询。 */
internal suspend fun observeReaderAiAccount(
    accounts: Flow<AccountState>,
    state: MutableStateFlow<ReaderAiState>,
    onLogin: () -> Unit,
) {
    accounts.map { (it as? AccountState.LoggedIn)?.user?.uid }
        .distinctUntilChanged()
        .collect { uid ->
            state.update { it.copy(loggedIn = uid != null) }
            if (uid != null) onLogin()
        }
}

/**
 * 阅读器内 AI 翻译与 AI 上色的生命周期控制器。
 *
 * 独立于 [ReaderViewModel]，由其持有并绑定 `viewModelScope`：
 * 轮询、字体下载、增量上色结果拉取全部在退出阅读器时随作用域取消。
 */
internal class ReaderAiController(
    private val aid: Long,
    private val aiRepo: AiRepo,
    private val settings: SettingsStore,
    private val accountRepo: AccountRepo,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(ReaderAiState())
    val state: StateFlow<ReaderAiState> = _state.asStateFlow()

    /** 一次性提示文案（翻译完成 / 上色完成 / 提交反馈等），由页面经 `LocalNotifier` 展示。 */
    private val _notice = MutableSharedFlow<String>(
        extraBufferCapacity = 2,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val notice: SharedFlow<String> = _notice

    private var mtrPollJob: Job? = null
    private var mtrResultJob: Job? = null
    private var mcolorPollJob: Job? = null
    private var mcolorResultJob: Job? = null
    private var fontJob: Job? = null

    private var loadedFromCache = false
    private var lastLoadedColorDone = -1
    private var lastLoadedFontKey = ""
    private var supportMtr = false
    private var supportMcolor = false

    /** 进阅读器立即调用：订阅持久化配置与登录态，并先加载本地译文缓存。 */
    fun start() {
        scope.launch {
            settings.mtrConfig.collect { cfg ->
                _state.update { it.copy(mtr = it.mtr.copy(config = cfg)) }
                ensureFontIfNeeded(cfg)
            }
        }
        scope.launch {
            settings.mcolorConfig.collect { cfg ->
                _state.update { it.copy(mcolor = it.mcolor.copy(config = cfg)) }
            }
        }
        scope.launch {
            observeReaderAiAccount(accountRepo.state, _state, ::refreshAfterLogin)
        }
        scope.launch {
            val cached = aiRepo.readMtrCache(aid)
            if (cached != null && _state.value.mtr.byPath.isEmpty()) {
                loadedFromCache = true
                val index = indexPages(cached)
                _state.update { s ->
                    s.copy(
                        hasMtr = true,
                        mtr = s.mtr.copy(
                            state = "done",
                            result = cached,
                            byPath = index,
                        ),
                    )
                }
                ensureFontIfNeeded(_state.value.mtr.config)
            }
        }
    }

    /** 详情接口返回后调用：根据服务端 `mtr` / `mcolor` 标志开启对应的状态轮询。 */
    fun onDetailLoaded(detail: AlbumDetail) {
        supportMtr = detail.mtr || detail.has_mtr
        supportMcolor = detail.mcolor || detail.has_mcolor
        _state.update { s ->
            s.copy(
                hasMtr = supportMtr || s.mtr.isReady,
                hasMcolor = supportMcolor,
                mcolor = if (detail.mcolor_style.isNotBlank() && s.mcolor.style == "default") {
                    s.mcolor.copy(style = detail.mcolor_style)
                } else {
                    s.mcolor
                },
            )
        }
        refreshStatus()
    }

    private fun refreshAfterLogin() {
        // 登录可能早于详情返回。仅有本地译文时也不主动发起网络请求。
        if (!supportMtr && !supportMcolor) return
        mtrResultJob?.cancel()
        mcolorResultJob?.cancel()
        lastLoadedColorDone = -1
        _state.update { it.refreshingAfterLogin(supportMtr, supportMcolor) }
        refreshStatus()
    }

    private fun refreshStatus() {
        if (supportMtr) scheduleMtrPoll(delayMs = 0L, notifyOnDone = false)
        if (supportMcolor) scheduleMcolorPoll(delayMs = 0L, notifyOnDone = false)
    }

    // ---------- MTR 轮询与结果加载 ----------

    private fun scheduleMtrPoll(delayMs: Long, notifyOnDone: Boolean) {
        mtrPollJob?.cancel()
        mtrPollJob = scope.launch {
            if (delayMs > 0L) delay(delayMs)
            pollMtrOnce(notifyOnDone)
        }
    }

    private suspend fun pollMtrOnce(notifyOnDone: Boolean) {
        try {
            val data = aiRepo.mtrStatus(aid)
            applyMtrStatus(data, notifyOnDone)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (_state.value.mtr.isReady) {
                _state.update { it.copy(mtr = it.mtr.copy(state = "done", msg = "")) }
                return
            }
            if (e is ApiException) {
                val hint = e.serverMsg?.takeIf { it.isNotBlank() }
                    ?: if (e.code == 401) "请先登录官方账号" else ""
                _state.update { it.copy(mtr = it.mtr.copy(state = "unavailable", msg = hint)) }
                return
            }
            if (isRetryableAiError(e.message)) {
                scheduleMtrPoll(AI_RETRY_POLL_MS, notifyOnDone)
            } else {
                _state.update {
                    it.copy(mtr = it.mtr.copy(state = "unavailable", msg = ""))
                }
            }
        }
    }

    private fun applyMtrStatus(data: MtrStatusData, notify: Boolean) {
        val prevState = _state.value.mtr.state
        val newState = data.state.ifBlank { "none" }
        val effectiveState = if (newState == "unavailable" && _state.value.mtr.isReady) "done" else newState
        val effectiveMsg = if (newState == "unavailable" && _state.value.mtr.isReady) "" else data.msg

        _state.update { s ->
            val m = s.mtr
            s.copy(
                mtr = m.copy(
                    state = effectiveState,
                    maint = data.maint,
                    ahead = data.ahead,
                    eta = data.eta,
                    progress = data.progress,
                    msg = effectiveMsg,
                    need = data.need,
                    got = data.got,
                    days = data.days,
                    mine = data.mine,
                    quota = data.quota ?: m.quota,
                    limit = data.limit ?: m.limit,
                    refill = data.refill ?: m.refill,
                    pages = data.pages ?: m.pages,
                    vip = data.vip ?: m.vip,
                    vipUntil = data.vip_until ?: m.vipUntil,
                ),
            )
        }

        if (effectiveState == "done") {
            val needFetch = _state.value.mtr.byPath.isEmpty() || loadedFromCache
            if (needFetch) {
                val shouldNotify = notify && (prevState == "queued" || prevState == "running")
                loadMtrResult(shouldNotify)
            }
        } else if (effectiveState == "queued" || effectiveState == "running") {
            scheduleMtrPoll(MTR_POLL_MS, notifyOnDone = true)
        }
    }

    private fun loadMtrResult(notifyOnDone: Boolean) {
        mtrResultJob?.cancel()
        mtrResultJob = scope.launch {
            var attempt = 0
            while (attempt <= MTR_RESULT_BACKOFF_MS.size) {
                try {
                    val result = aiRepo.mtrResult(aid)
                    if (result != null && result.pages.isNotEmpty()) {
                        loadedFromCache = false
                        val indexed = indexPages(result)
                        _state.update { s ->
                            s.copy(mtr = s.mtr.copy(result = result, byPath = indexed, msg = ""))
                        }
                        aiRepo.saveMtrCache(aid, result)
                        ensureFontIfNeeded(_state.value.mtr.config)
                        if (notifyOnDone) _notice.tryEmit("AI 翻译完成")
                        return@launch
                    }
                    // 404 或空页视为尚未落盘，退避重试
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // 进入退避重试
                }
                if (attempt < MTR_RESULT_BACKOFF_MS.size) {
                    delay(MTR_RESULT_BACKOFF_MS[attempt])
                }
                attempt += 1
            }
            if (!_state.value.mtr.isReady) {
                _state.update { it.copy(mtr = it.mtr.copy(msg = "译文读取失败，请重新打开阅读器")) }
                if (notifyOnDone) _notice.tryEmit("译文读取失败，请重新打开")
            }
        }
    }

    // ---------- MCOLOR 轮询与增量结果加载 ----------

    private fun scheduleMcolorPoll(delayMs: Long, notifyOnDone: Boolean) {
        mcolorPollJob?.cancel()
        mcolorPollJob = scope.launch {
            if (delayMs > 0L) delay(delayMs)
            pollMcolorOnce(notifyOnDone)
        }
    }

    private suspend fun pollMcolorOnce(notifyOnDone: Boolean) {
        try {
            val data = aiRepo.mcolorStatus(aid)
            applyMcolorStatus(data, notifyOnDone)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e is ApiException) {
                val hint = e.serverMsg?.takeIf { it.isNotBlank() }
                    ?: if (e.code == 401) "请先登录官方账号" else ""
                _state.update { it.copy(mcolor = it.mcolor.copy(state = "unavailable", msg = hint)) }
                return
            }
            if (isRetryableAiError(e.message)) {
                scheduleMcolorPoll(AI_RETRY_POLL_MS, notifyOnDone)
            } else {
                _state.update {
                    it.copy(mcolor = it.mcolor.copy(state = "unavailable", msg = ""))
                }
            }
        }
    }

    private fun applyMcolorStatus(data: McolorStatusData, notify: Boolean) {
        val prevState = _state.value.mcolor.state
        val newState = data.state.ifBlank { "none" }
        val coloredPages = data.colored_pages ?: data.done_pages
        val message = data.msg.ifBlank { data.err_msg }

        _state.update { s ->
            val c = applyMcolorQuota(s.mcolor, data.toQuotaPatch())
            s.copy(
                mcolor = c.copy(
                    state = newState,
                    donePages = data.done_pages,
                    coloredPages = coloredPages,
                    skipPages = data.skip_pages,
                    pages = data.pages ?: c.pages,
                    needPages = data.need_pages ?: c.needPages,
                    ahead = data.ahead,
                    eta = data.eta,
                    prio = data.prio,
                    progress = data.progress,
                    msg = message,
                    maint = data.maint,
                    maintMsg = data.maint_msg,
                    need = data.need,
                    got = data.got,
                    days = data.days,
                    mine = data.mine,
                    hasPaid = data.has_paid,
                    style = data.style.ifBlank { c.style },
                    styles = data.styles ?: c.styles,
                    resultVer = if (data.result_ver > 0) data.result_ver else c.resultVer,
                    pagesMap = if (newState == "unavailable") emptyMap() else c.pagesMap,
                ),
            )
        }

        val shouldLoad = (newState == "done" && prevState != "done") ||
            (data.done_pages > lastLoadedColorDone && data.done_pages > 0)
        if (shouldLoad) {
            lastLoadedColorDone = data.done_pages
            val shouldNotify = notify && newState == "done" && (prevState == "queued" || prevState == "running")
            loadMcolorResult(shouldNotify)
        }

        when (newState) {
            "running" -> scheduleMcolorPoll(MCOLOR_POLL_RUNNING_MS, notifyOnDone = true)
            "queued" -> scheduleMcolorPoll(MCOLOR_POLL_QUEUED_MS, notifyOnDone = true)
        }
    }

    private fun loadMcolorResult(notifyOnDone: Boolean) {
        mcolorResultJob?.cancel()
        mcolorResultJob = scope.launch {
            try {
                val res = aiRepo.mcolorResult(aid)
                val map = buildMap<String, String>(res.pages.size) {
                    res.pages.forEach { (rawKey, entry) ->
                        val normKey = aiPageKey(rawKey).ifEmpty { rawKey }
                        if (entry.url.isNotBlank()) put(normKey, entry.url)
                    }
                }
                _state.update { s ->
                    val c = s.mcolor
                    s.copy(
                        mcolor = c.copy(
                            pagesMap = map,
                            donePages = res.done_pages ?: map.size.coerceAtLeast(c.donePages),
                            coloredPages = res.colored_pages ?: map.size.coerceAtLeast(c.coloredPages),
                            skipPages = if (res.skip_pages > 0) res.skip_pages else c.skipPages,
                            style = res.style.ifBlank { c.style },
                            resultVer = if (res.ver > 0) res.ver else c.resultVer,
                        ),
                    )
                }
                if (notifyOnDone) _notice.tryEmit("AI 上色完成")
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // 静默，等待下次轮询或用户重进
            }
        }
    }

    // ---------- 用户操作：MTR ----------

    fun setMtrOn(on: Boolean) = updateMtrConfig { it.copy(on = on) }

    fun setMtrLang(lang: MtrLang) = updateMtrConfig { it.copy(lang = lang) }

    fun setMtrFont(font: MtrFont) = updateMtrConfig { it.copy(font = font) }

    fun setMtrBg(bg: MtrBg) = updateMtrConfig { it.copy(bg = bg) }

    fun stepMtrScaleDown() = updateMtrConfig {
        it.copy(scale = MtrConfig.stepScale(it.scale, -1))
    }

    fun resetMtrScale() = updateMtrConfig { it.copy(scale = MtrConfig.DEFAULT_SCALE) }

    fun stepMtrScaleUp() = updateMtrConfig {
        it.copy(scale = MtrConfig.stepScale(it.scale, +1))
    }

    fun retryFontDownload() {
        lastLoadedFontKey = ""
        ensureFontIfNeeded(_state.value.mtr.config, force = true)
    }

    private fun updateMtrConfig(transform: (MtrConfig) -> MtrConfig) {
        val next = transform(_state.value.mtr.config).clamped()
        _state.update { it.copy(mtr = it.mtr.copy(config = next)) }
        scope.launch { settings.setMtrConfig(next) }
        ensureFontIfNeeded(next)
    }

    fun requestMtr() {
        val m = _state.value.mtr
        if (m.busy) return
        val pool = if (m.needPool) 1 else 0
        _state.update { it.copy(mtr = it.mtr.copy(busy = true, actionError = "")) }
        scope.launch {
            try {
                val env = aiRepo.mtrRequest(aid, pool)
                if (env.code == 0) {
                    applyMtrStatus(env.data ?: MtrStatusData(), notify = true)
                } else {
                    _state.update {
                        it.copy(mtr = it.mtr.copy(actionError = env.msg ?: "提交失败"))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.update { it.copy(mtr = it.mtr.copy(actionError = "网络错误，请稍后再试")) }
            } finally {
                _state.update { it.copy(mtr = it.mtr.copy(busy = false)) }
            }
        }
    }

    // ---------- 用户操作：MCOLOR ----------

    fun setMcolorOn(on: Boolean) {
        _state.update { it.copy(mcolor = it.mcolor.copy(config = it.mcolor.config.copy(on = on))) }
        scope.launch { settings.setMcolorOn(on) }
    }

    /** 切换上色档位（仅单本会话内存态，不落盘，对齐官方 `mcolorSetStyle`）。 */
    fun setMcolorStyle(style: String) {
        if (_state.value.mcolor.busy) return
        _state.update { it.copy(mcolor = it.mcolor.copy(style = style)) }
    }

    fun requestMcolor(contrib: Int = 0) {
        val c = _state.value.mcolor
        if (c.busy) return
        val pool = if (c.needPool) 1 else 0
        _state.update { it.copy(mcolor = it.mcolor.copy(busy = true, actionError = "")) }
        scope.launch {
            try {
                val env = aiRepo.mcolorRequest(aid, pool, contrib, c.style)
                if (env.code == 0) {
                    val data = env.data ?: McolorStatusData()
                    if (data.state.isNotBlank() && data.state != "pool") {
                        setMcolorOn(true)
                    }
                    applyMcolorStatus(data, notify = true)
                    val tip = when {
                        data.state == "pool" -> "已投入众筹上色额度"
                        data.finished -> "已凑满额度，加入 AI 上色队列"
                        else -> "已加入 AI 上色队列"
                    }
                    _notice.tryEmit(tip)
                } else {
                    _state.update {
                        it.copy(mcolor = it.mcolor.copy(actionError = env.msg ?: "提交失败"))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.update { it.copy(mcolor = it.mcolor.copy(actionError = "网络错误，请稍后再试")) }
            } finally {
                _state.update { it.copy(mcolor = it.mcolor.copy(busy = false)) }
            }
        }
    }

    fun exchangeMcolor(days: Int) {
        if (_state.value.mcolor.exchanging) return
        _state.update { it.copy(mcolor = it.mcolor.copy(exchanging = true, actionError = "")) }
        scope.launch {
            try {
                val env = aiRepo.mcolorExchange(days)
                if (env.code == 0) {
                    val quota = env.data?.quota
                    if (quota != null) {
                        _state.update { s -> s.copy(mcolor = applyMcolorQuota(s.mcolor, quota)) }
                    }
                    val msg = env.data?.msg?.takeIf { it.isNotBlank() } ?: "兑换成功"
                    _notice.tryEmit(msg)
                } else {
                    _state.update {
                        it.copy(mcolor = it.mcolor.copy(actionError = env.msg ?: "兑换失败"))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.update { it.copy(mcolor = it.mcolor.copy(actionError = "网络错误，请稍后再试")) }
            } finally {
                _state.update { it.copy(mcolor = it.mcolor.copy(exchanging = false)) }
            }
        }
    }

    // ---------- 字体按需加载 ----------

    private fun ensureFontIfNeeded(config: MtrConfig, force: Boolean = false) {
        val key = config.fontKey()
        if (key.isEmpty()) {
            fontJob?.cancel()
            lastLoadedFontKey = ""
            _state.update { it.copy(mtr = it.mtr.copy(fontState = FontLoadState.IDLE, typeface = null)) }
            return
        }
        if (!force && key == lastLoadedFontKey && _state.value.mtr.fontState == FontLoadState.READY) {
            return
        }
        // 已落盘直接解码
        val cached = aiRepo.cachedFontFile(key)
        if (cached != null) {
            fontJob?.cancel()
            fontJob = scope.launch {
                val tf = decodeTypeface(cached)
                if (tf != null) {
                    lastLoadedFontKey = key
                    _state.update {
                        it.copy(mtr = it.mtr.copy(fontState = FontLoadState.READY, typeface = tf))
                    }
                } else {
                    cached.delete()
                    downloadFont(key)
                }
            }
            return
        }
        downloadFont(key)
    }

    private fun downloadFont(key: String) {
        fontJob?.cancel()
        _state.update { it.copy(mtr = it.mtr.copy(fontState = FontLoadState.LOADING)) }
        fontJob = scope.launch {
            val file = aiRepo.ensureFont(key)
            val tf = file?.let { decodeTypeface(it) }
            if (tf != null) {
                lastLoadedFontKey = key
                _state.update {
                    it.copy(mtr = it.mtr.copy(fontState = FontLoadState.READY, typeface = tf))
                }
            } else {
                _state.update { it.copy(mtr = it.mtr.copy(fontState = FontLoadState.FAILED)) }
            }
        }
    }

    private suspend fun decodeTypeface(file: File): Typeface? = withContext(Dispatchers.IO) {
        runCatching { Typeface.createFromFile(file) }.getOrNull()
    }

    private fun indexPages(result: MtrResultData) = buildMap {
        result.pages.forEach { page ->
            val key = aiPageKey(page.path)
            if (key.isNotEmpty()) put(key, page)
        }
    }

    private fun applyMcolorQuota(cur: McolorUiState, q: McolorQuotaData): McolorUiState = cur.copy(
        free = q.free ?: cur.free,
        paid = q.paid ?: cur.paid,
        total = q.total ?: cur.total,
        eligible = q.eligible ?: cur.eligible,
        newAccountWait = q.new_account_wait ?: cur.newAccountWait,
        dailyGift = q.daily_gift?.takeIf { it > 0 } ?: cur.dailyGift,
        vipActive = q.vip_active ?: cur.vipActive,
        vipDays = q.vip_days ?: cur.vipDays,
        vipUntil = q.vip_until ?: cur.vipUntil,
        vipDayRate = q.vip_day_rate?.takeIf { it > 0 } ?: cur.vipDayRate,
        paidExpire = q.paid_expire ?: cur.paidExpire,
        paidExpireDate = q.paid_expire_date ?: cur.paidExpireDate,
        paidDaysLeft = q.paid_days_left ?: cur.paidDaysLeft,
        exchangeValidDays = q.exchange_valid_days?.takeIf { it > 0 } ?: cur.exchangeValidDays,
        poolDays = q.pool_days?.takeIf { it > 0 } ?: cur.poolDays,
    )
}
