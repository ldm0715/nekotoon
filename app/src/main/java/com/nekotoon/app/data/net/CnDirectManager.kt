package com.nekotoon.app.data.net

import android.os.SystemClock
import android.util.Log
import com.nekotoon.app.data.api.ApiException
import com.nekotoon.app.data.api.WnacgService
import com.nekotoon.app.data.api.apiUrl
import com.nekotoon.app.data.api.dto.CnDirectGeoData
import com.nekotoon.app.data.api.dto.CnDirectStatusData
import com.nekotoon.app.data.api.unwrap
import com.nekotoon.app.data.prefs.SettingsStore
import com.nekotoon.app.data.repo.AccountRepo
import com.nekotoon.app.data.repo.AccountState
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 中国直连加速（VIP 图片通道）管理器，逻辑对齐官方 1.2.5 OTA 的 `cnDirect`。
 *
 * - 仅在已登录、拥有有效直连月包/额度、且 `/geo` 实测为中国大陆直连环境时接管图片与下载请求。
 * - 连续失败 3 次自动冷却 30 秒退回普通线路，并后台重新同步状态。
 * - `vt` 临近过期（< 300s）时后台静默续签；过期前 15s 自动退回普通线路。
 */
class CnDirectManager(
    private val service: WnacgService,
    private val lines: LineManager,
    private val accountRepo: AccountRepo,
    private val settings: SettingsStore,
    private val probeClient: OkHttpClient,
    private val json: Json,
    private val appScope: CoroutineScope,
) {

    private val _state = MutableStateFlow(CnDirectState())
    val state: StateFlow<CnDirectState> = _state.asStateFlow()

    private val _prefs = MutableStateFlow(CnDirectPrefs())
    val prefs: StateFlow<CnDirectPrefs> = _prefs.asStateFlow()

    private val syncing = AtomicBoolean(false)
    private val consecutiveFails = AtomicInteger(0)

    @Volatile
    private var lastSyncMs: Long = 0L

    @Volatile
    private var cooldownUntilMs: Long = 0L

    init {
        appScope.launch {
            settings.cnDirectPrefs.collect { _prefs.value = it }
        }
    }

    /** 更新用户直连开关偏好并落盘。 */
    suspend fun updatePrefs(transform: (CnDirectPrefs) -> CnDirectPrefs) {
        val next = transform(_prefs.value)
        _prefs.value = next
        runCatching { settings.setCnDirectPrefs(next) }
    }

    /** 退出登录时清空内存与本地缓存的直连状态。 */
    fun clear() {
        lastSyncMs = 0L
        cooldownUntilMs = 0L
        consecutiveFails.set(0)
        _state.value = CnDirectState()
        appScope.launch { runCatching { settings.setCnDirectSnapshot(null) } }
    }

    /**
     * 先恢复本地快照，再按上次结果决定是否自动发起网络同步。
     *
     * 未开通或已过期的账号在首次确认后不再自动发请求，直到用户手动刷新或切换账号。
     */
    suspend fun restoreAndSyncIfNeeded(uid: Long) {
        if (uid <= 0L || accountRepo.state.value !is AccountState.LoggedIn) return
        val prefs = runCatching { settings.cnDirectPrefs.first() }.getOrDefault(_prefs.value)
        _prefs.value = prefs
        val snapshot = runCatching { settings.cnDirectSnapshot.first() }.getOrNull()
        val nowSec = System.currentTimeMillis() / 1000L

        if (snapshot != null && snapshot.uid == uid && !_state.value.loaded) {
            val expiredByTime = snapshot.expireAt > 0L && nowSec >= snapshot.expireAt
            _state.value = CnDirectState(
                loaded = true,
                serviceOn = snapshot.serviceOn,
                loggedIn = true,
                hasPkg = snapshot.hasPkg && !expiredByTime,
                expired = snapshot.expired || expiredByTime,
                expireAt = snapshot.expireAt,
                expireDate = snapshot.expireDate,
                quotaBytes = snapshot.quotaBytes,
                usedBytes = snapshot.usedBytes,
                remainBytes = snapshot.remainBytes,
                exhausted = snapshot.exhausted,
            )
        }

        if (shouldAutoSyncCnDirect(snapshot, uid, prefs, nowSec)) {
            sync(force = false)
        }
    }

    /**
     * 同步直连状态与流量额度，并在具备直连条件时做一次 `/geo` 确认。
     *
     * @param force `false` 时 30 秒内不重复请求。
     */
    suspend fun sync(force: Boolean = false) {
        val loggedInUser = (accountRepo.state.value as? AccountState.LoggedIn)?.user
        if (loggedInUser == null) {
            clear()
            return
        }
        val now = System.currentTimeMillis()
        if (!force && _state.value.loaded && now - lastSyncMs < SYNC_MIN_INTERVAL_MS) return
        if (!syncing.compareAndSet(false, true)) return

        _state.update { it.copy(loading = true, error = null) }
        try {
            val data = fetchStatusWithRelogin()
            val hasPkg = data.has_pkg ?: data.claimed
            val remain = data.remain_bytes.coerceAtLeast(0L)
            val exhausted = hasPkg && (data.exhausted || remain <= 0L)
            val host = normalizeDirectHost(data.host)
            val probeHost = normalizeDirectHost(data.probe_host.ifBlank { data.host })
            val loggedIn = data.logged_in ?: true
            val canProbeGeo = data.on && hasPkg && !exhausted && remain > 0L &&
                probeHost.isNotEmpty() && data.vt.isNotBlank()

            val geoResult = if (canProbeGeo) probeGeoDetail(probeHost) else null
            val routeDirect = canProbeGeo && host.isNotEmpty() && geoResult?.cn == true
            val regionOk = data.on && (hasPkg || data.expired || data.region_ok)
            val keepCreds = data.on && hasPkg && !exhausted

            lastSyncMs = System.currentTimeMillis()
            if (routeDirect) {
                consecutiveFails.set(0)
                cooldownUntilMs = 0L
            }

            val nextState = CnDirectState(
                loaded = true,
                loading = false,
                probing = false,
                error = null,
                serviceOn = data.on,
                loggedIn = loggedIn,
                regionOk = regionOk,
                routeDirect = routeDirect,
                hasPkg = hasPkg,
                expired = data.expired,
                expireAt = data.expire_at,
                expireDate = data.expire_date,
                quotaBytes = data.quota_bytes.coerceAtLeast(0L),
                usedBytes = data.used_bytes.coerceAtLeast(0L),
                remainBytes = remain,
                exhausted = exhausted,
                host = if (keepCreds) host else "",
                probeHost = probeHost,
                vt = if (keepCreds) data.vt else "",
                vtExp = if (keepCreds) data.vt_exp else 0L,
                probeRttMs = geoResult?.let { if (it.cn) it.ms else -1L } ?: _state.value.probeRttMs,
            )
            _state.value = nextState

            runCatching {
                settings.setCnDirectSnapshot(
                    CnDirectSnapshot(
                        uid = loggedInUser.uid,
                        serviceOn = nextState.serviceOn,
                        hasPkg = nextState.hasPkg,
                        expired = nextState.expired,
                        expireAt = nextState.expireAt,
                        expireDate = nextState.expireDate,
                        quotaBytes = nextState.quotaBytes,
                        usedBytes = nextState.usedBytes,
                        remainBytes = nextState.remainBytes,
                        exhausted = nextState.exhausted,
                    ),
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "同步直连加速状态失败：${e.message}")
            _state.update { it.copy(loading = false, error = e) }
        } finally {
            syncing.set(false)
        }
    }

    /** 手动测试当前网络到直连节点的连通性与延迟。 */
    suspend fun probeNode(): ProbeOutcome {
        val current = _state.value
        val target = normalizeDirectHost(current.probeHost.ifBlank { current.host })
        if (target.isEmpty()) return ProbeOutcome(cn = false, ms = -1L)

        _state.update { it.copy(probing = true) }
        return try {
            val res = probeGeoDetail(target)
            _state.update { s ->
                s.copy(
                    probing = false,
                    routeDirect = res.cn && s.serviceOn && s.hasPkg && !s.exhausted &&
                        s.remainBytes > 0L && s.host.isNotBlank() && s.vt.isNotBlank(),
                    probeRttMs = if (res.cn) res.ms else -1L,
                )
            }
            res
        } finally {
            _state.update { it.copy(probing = false) }
        }
    }

    /**
     * 供 OkHttp 拦截器同步调用：返回改写后的直连加速 URL，不满足条件时返回 `null`。
     */
    fun resolveForRequest(url: String, offline: Boolean): String? {
        val s = _state.value
        val p = _prefs.value
        if (!p.enabled || !s.canAccelerate) return null

        val nowMs = System.currentTimeMillis()
        if (cooldownUntilMs > nowMs) return null

        val nowSec = nowMs / 1000L
        if (s.vtExp > 0L && s.vtExp - nowSec < VT_REFRESH_LEAD_SEC && nowMs - lastSyncMs > VT_REFRESH_MIN_GAP_MS) {
            appScope.launch { sync(force = true) }
        }
        if (s.vtExp > 0L && nowSec >= s.vtExp - VT_EXPIRE_MARGIN_SEC) {
            return null
        }

        return rewriteDirectImageUrl(
            url = url,
            host = s.host,
            vt = s.vt,
            prefs = p,
            offline = offline,
        )
    }

    /** 拦截器直连成功回调：重置连续失败计数。 */
    fun noteDirectOk() {
        consecutiveFails.set(0)
    }

    /** 拦截器直连失败回调：连续失败 3 次触发 30 秒冷却并后台重同步。 */
    fun noteDirectFail() {
        if (consecutiveFails.incrementAndGet() >= FAIL_THRESHOLD) {
            cooldownUntilMs = System.currentTimeMillis() + FAIL_COOLDOWN_MS
            consecutiveFails.set(0)
            Log.w(TAG, "直连加速连续失败 $FAIL_THRESHOLD 次，暂停 30s 并退回普通线路")
            appScope.launch { sync(force = true) }
        }
    }

    private suspend fun fetchStatusWithRelogin(): CnDirectStatusData {
        return try {
            lines.withLine { base ->
                service.cnDirectStatus(apiUrl(base, "cn_direct_status")).unwrap()
            }
        } catch (e: ApiException) {
            if (e.code != UNAUTHORIZED || !accountRepo.reloginOnce()) throw e
            lines.withLine { base ->
                service.cnDirectStatus(apiUrl(base, "cn_direct_status")).unwrap()
            }
        }
    }

    private suspend fun probeGeoDetail(probeHost: String): ProbeOutcome = withContext(Dispatchers.IO) {
        val url = cnDirectGeoUrl(probeHost, System.currentTimeMillis())
        if (url.isEmpty()) return@withContext ProbeOutcome(cn = false, ms = -1L)
        val start = SystemClock.elapsedRealtime()
        runCatching {
            val req = Request.Builder()
                .url(url)
                .header("Cache-Control", "no-store")
                .build()
            probeClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use ProbeOutcome(cn = false, ms = -1L)
                val body = resp.body.string()
                val cn = parseCnDirectGeo(json, body)
                val elapsed = (SystemClock.elapsedRealtime() - start).coerceAtLeast(1L)
                ProbeOutcome(cn = cn, ms = if (cn) elapsed else -1L)
            }
        }.getOrDefault(ProbeOutcome(cn = false, ms = -1L))
    }

    data class ProbeOutcome(val cn: Boolean, val ms: Long)

    companion object {
        private const val TAG = "CnDirectManager"
        private const val UNAUTHORIZED = 401
        private const val SYNC_MIN_INTERVAL_MS = 30_000L
        private const val VT_REFRESH_LEAD_SEC = 300L
        private const val VT_REFRESH_MIN_GAP_MS = 45_000L
        private const val VT_EXPIRE_MARGIN_SEC = 15L
        private const val FAIL_THRESHOLD = 3
        private const val FAIL_COOLDOWN_MS = 30_000L
    }
}

/** 解析 `{probeHost}/geo` 响应体，`cn == 1` 返回 `true`。 */
internal fun parseCnDirectGeo(json: Json, body: String): Boolean = runCatching {
    json.decodeFromString<CnDirectGeoData>(body).cn == 1
}.getOrDefault(false)
