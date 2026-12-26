package com.nekotoon.app.ui.reader

import com.nekotoon.app.data.api.ApiException
import com.nekotoon.app.data.api.dto.McolorResultData
import com.nekotoon.app.data.api.dto.McolorStatusData
import com.nekotoon.app.data.prefs.McolorConfig
import com.nekotoon.app.data.repo.McolorOfflineStore
import com.nekotoon.app.data.repo.ReaderPage
import com.nekotoon.app.data.repo.RepairTarget
import com.nekotoon.app.data.repo.aiPageKey
import com.nekotoon.app.data.repo.isRetryableAiError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 状态请求按作品合并，结果请求只服务当前选中的风格。 */
internal class McolorController(
    private val aid: Long,
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<ReaderAiState>,
    private val status: suspend (Long, String) -> McolorStatusData,
    private val result: suspend (Long, String) -> McolorResultData,
    private val persistStyle: suspend (String) -> Unit,
    private val readOriginalKeys: suspend () -> List<String>,
    private val store: McolorOfflineStore,
    private val notice: (String) -> Unit,
) {
    private val styles = McolorStyles()
    private val current get() = state.value.mcolor
    private var supported = false
    private var configured = false
    private var poll: Job? = null
    private var fetch: Job? = null
    private var keyJob: Job? = null
    private var loadOffline: Job? = null
    private var offlineJob: Job? = null
    private var generation = 0L
    private var requestedKey = ""
    private var expectedVersion = 0

    private fun update(change: (McolorUiState) -> McolorUiState) {
        state.update { it.copy(mcolor = change(it.mcolor)) }
    }

    fun config(config: McolorConfig) {
        update {
            val next = it.copy(config = config)
            if (configured) next else styles.project(next)
        }
        if (!configured) {
            configured = true
            if (supported) schedule()
        }
    }

    fun detail(enabled: Boolean, hint: String, completed: List<String>) {
        supported = enabled
        styles.detail(hint, completed)
        state.update { it.copy(hasMcolor = supported || styles.offline.isNotEmpty()) }
        if (supported && configured) schedule()
    }

    fun reset() {
        poll?.cancel()
        cancelResult()
        styles.reset()
        update { styles.project(it.copy(resultFailed = false, actionError = "")) }
        if (supported && configured) schedule()
    }

    fun openDownload(style: String?) {
        if (style != null) {
            cancelResult()
            styles.select(style)
        }
        update {
            val config = it.config.copy(on = style != null, preferredStyle = style ?: it.config.preferredStyle)
            styles.project(it.copy(config = config))
        }
    }

    fun pagesLoaded(pages: List<ReaderPage>, downloaded: Boolean) {
        loadOffline?.cancel()
        keyJob?.cancel()
        update { it.copy(originalKeys = emptyList(), originalsSaved = downloaded) }
        loadOffline = scope.launch {
            val keys = withContext(Dispatchers.Default) {
                pages.map { it.pageKey.ifBlank { aiPageKey(it.url) } }
            }
            val saved = store.read(aid).filterValues { saved ->
                saved.keys.size == keys.size && keys.indices.all { keys[it].isEmpty() || keys[it] == saved.keys[it] }
            }
            if (saved.isNotEmpty() || styles.offline.isNotEmpty()) {
                styles.offline = saved
                val resolved = saved.values.firstOrNull()?.keys ?: keys
                state.update {
                    it.copy(
                        hasMcolor = supported || saved.isNotEmpty(),
                        mcolor = styles.project(it.mcolor.copy(originalKeys = resolved)),
                    )
                }
            } else update { it.copy(originalKeys = keys) }
            resolveKeysIfNeeded()
        }
    }

    /** 旧版已下载作品没有路径，按原始页列表补齐，不能按上色结果的顺序猜页号。 */
    private fun resolveKeysIfNeeded() {
        val c = current
        if (c.pagesMap.isEmpty() || c.originalKeys.none { it.isBlank() } || keyJob?.isActive == true) return
        keyJob = scope.launch {
            try {
                val keys = withContext(Dispatchers.IO) { readOriginalKeys() }
                if (keys.size != current.originalKeys.size || keys.any { it.isBlank() }) error("页数不匹配")
                update { it.copy(originalKeys = keys) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                update { it.copy(actionError = "无法匹配原图页码，请联网重试", resultFailed = true) }
            }
        }
    }

    fun originalDownloadChanged(complete: Boolean) {
        if (current.originalsSaved == complete) return
        if (!complete) {
            offlineJob?.cancel()
            styles.offline = emptyMap()
            state.update { it.copy(hasMcolor = supported, mcolor = styles.project(it.mcolor)) }
            if (supported) fetchIfNeeded()
        }
        update { it.copy(originalsSaved = complete) }
    }

    fun select(raw: String) {
        val key = raw.trim()
        if (current.busy || key.isEmpty() || key == styles.selected || current.styles.none { it.key == key }) return
        cancelResult()
        styles.select(key)
        update { styles.project(it.copy(actionError = "", resultFailed = false, config = it.config.copy(preferredStyle = key))) }
        scope.launch {
            try {
                persistStyle(key)
            } catch (e: java.io.IOException) {
                notice("未能保存上色偏好")
            }
        }
        if (supported && styles.selectedStatus == null && key !in styles.offline) {
            update { it.copy(state = "loading") }
            schedule()
        } else {
            fetchIfNeeded()
        }
    }

    fun retry() {
        update { it.copy(resultFailed = false, actionError = "") }
        resolveKeysIfNeeded()
        if (styles.needsResult()) fetchIfNeeded() else if (supported && keyJob?.isActive != true) schedule()
    }

    fun beginRequest() {
        poll?.cancel()
    }

    fun resumePolling() {
        if (styles.working) schedule(3_500L)
    }

    fun afterRequest(data: McolorStatusData?, key: String) {
        if (data != null) accept(data, key, notify = true)
        if (data == null || styles.selectedStatus?.state == "none") {
            update { it.copy(state = "loading") }
            schedule()
        }
    }

    fun repairApplied(target: RepairTarget, id: Long, version: Int, url: String) {
        if (target.aid != aid) return
        val index = target.page - 1
        val key = target.style
        val repaired = current.repairedPages[key].orEmpty() + (index to RepairedPage(url, id, version))
        update { it.copy(repairedPages = it.repairedPages + (key to repaired)) }
        if (key == styles.selected) {
            cancelResult()
            styles.invalidate(key)
            schedule(target = key)
        }
    }

    fun refresh() {
        if (supported) schedule()
    }

    private fun schedule(delayMs: Long = 0, target: String? = null) {
        poll?.cancel()
        poll = scope.launch {
            if (delayMs > 0) delay(delayMs)
            val key = target ?: if (delayMs > 0) styles.pollingStyle else styles.queryStyle
            try {
                val response = status(aid, key)
                ensureActive()
                accept(response, key, notify = delayMs > 0)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                val hint = (e as? ApiException)?.serverMsg?.takeIf { it.isNotBlank() }
                    ?: if (e is ApiException && e.code == 401) "请先登录官方账号" else "请检查网络后重试"
                if (!current.hasColoredData && (key.isBlank() || key == styles.selected)) {
                    update { it.copy(state = "unavailable", msg = hint, resultFailed = true) }
                }
                if (e !is ApiException && isRetryableAiError(e.message)) schedule(6_000L, key)
            }
        }
    }

    private fun accept(data: McolorStatusData, key: String, notify: Boolean) {
        val before = current
        styles.accept(data, key, before.config.preferredStyle)
        val wasWorking = before.isWorking && before.style == styles.selected
        update {
            val base = applyMcolorQuota(it, data.toQuotaPatch()).copy(
                pages = data.pages ?: it.pages,
                maint = data.maint,
                maintMsg = data.maint_msg,
                resultFailed = false,
                actionError = "",
            )
            styles.project(base)
        }
        if (styles.selectedStatus == null && styles.selected !in styles.offline) {
            if (key != styles.selected) {
                schedule(target = styles.selected)
                return
            }
            update { it.copy(state = "unavailable", msg = "暂时无法读取该风格状态", resultFailed = true) }
        }
        if (fetch?.isActive == true && (requestedKey != styles.selected || !styles.needsResult())) cancelResult()
        if (notify && wasWorking && current.state == "done") notice("AI 上色完成")
        fetchIfNeeded()
        if (styles.working) schedule(if (styles.running) 3_500L else 5_000L)
    }

    private fun cancelResult() {
        generation++
        fetch?.cancel()
        update { it.copy(resultLoading = false) }
    }

    private fun fetchIfNeeded() {
        if (!styles.needsResult()) return
        val key = styles.selected
        val snapshot = styles.selectedStatus ?: return
        if (fetch?.isActive == true && requestedKey == key && expectedVersion == snapshot.result_ver) return
        cancelResult()
        val token = generation
        requestedKey = key
        expectedVersion = snapshot.result_ver
        update { it.copy(resultLoading = true, resultFailed = false, actionError = "") }
        fetch = scope.launch {
            try {
                val data = result(aid, key)
                ensureActive()
                if (token != generation || key != styles.selected) return@launch
                if (!styles.result(key, snapshot, data)) error("上色结果与所选风格不符")
                update {
                    val projected = styles.project(it.copy(resultLoading = false))
                    val repaired = projected.repairedPages[key] ?: return@update projected
                    val latest = repaired.mapValues { (index, page) ->
                        val path = projected.originalKeys.getOrNull(index)
                        projected.pagesMap[path]?.let { url -> page.copy(url = url) } ?: page
                    }
                    projected.copy(repairedPages = projected.repairedPages + (key to latest))
                }
                resolveKeysIfNeeded()
                if (styles.needsResult() && snapshot != styles.selectedStatus) {
                    fetch = null
                    fetchIfNeeded()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ensureActive()
                if (token == generation) {
                    update { it.copy(resultLoading = false, resultFailed = true, actionError = "上色图读取失败，可重试") }
                }
            }
        }
    }

    fun changeOffline(key: String, remove: Boolean) {
        val c = current
        if (c.offlineBusy || key != c.style || (key in styles.offline) != remove) return
        if (!remove && (!c.originalsSaved || c.state != "done" || c.pagesMap.isEmpty())) return
        if (!remove && c.pagesMap.size < c.coloredPages) {
            notice("上色结果尚未完整，请稍后重试")
            return
        }
        update { it.copy(offlineBusy = true, offlineProgress = "准备中…") }
        offlineJob = scope.launch {
            try {
                if (remove) {
                    store.remove(aid, key)
                } else {
                    store.save(aid, key, c.resultVer, c.originalKeys, c.pagesMap) { done, total ->
                        update { it.copy(offlineProgress = "正在保存 $done / $total") }
                    }
                }
                styles.offline = store.read(aid)
                if (remove && !supported && styles.offline.isNotEmpty()) {
                    styles.select(styles.offline.keys.first())
                }
                state.update { it.copy(hasMcolor = supported || styles.offline.isNotEmpty(), mcolor = styles.project(it.mcolor)) }
                if (remove && supported) {
                    if (styles.selectedStatus == null && styles.selected !in styles.offline) schedule()
                    else fetchIfNeeded()
                }
                notice(if (remove) "已移除该风格的离线上色图" else "已保存该风格的离线上色图")
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                notice(if (remove) "移除离线上色图失败" else "保存上色图失败，请检查网络与存储空间")
            } finally {
                update { it.copy(offlineBusy = false, offlineProgress = "") }
            }
        }
    }

    fun cancelOffline() = offlineJob?.cancel()
}
