package com.nekotoon.app.ui.ai

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nekotoon.app.data.api.dto.AiCenterSummaryData
import com.nekotoon.app.data.api.dto.AiCrowdQuotaData
import com.nekotoon.app.data.api.dto.AiCrowdRow
import com.nekotoon.app.data.api.dto.AiHallRow
import com.nekotoon.app.data.api.dto.AiHallSummaryData
import com.nekotoon.app.data.api.dto.AiMyTaskRow
import com.nekotoon.app.data.api.dto.AiMyTasksCounts
import com.nekotoon.app.data.repo.AiRepo
import com.nekotoon.app.di.AppContainer
import com.nekotoon.app.ui.common.UiError
import com.nekotoon.app.ui.common.toUiError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AiMod(val api: String, val label: String) {
    MTR("mtr", "AI 翻译"),
    MCOLOR("mcolor", "AI 上色");

    val crowdTabLabel: String
        get() = if (this == MTR) "众筹翻译" else "众筹上色"

    companion object {
        fun fromApi(raw: String?): AiMod =
            if (raw.equals("mcolor", ignoreCase = true)) MCOLOR else MTR
    }
}

enum class AiCenterTab {
    MY_TASKS,
    HALL,
    CROWD,
}

enum class MyTaskFilter(val api: String, val label: String) {
    ALL("all", "全部"),
    ACTIVE("active", "进行中"),
    POOL("pool", "众筹中"),
    DONE("done", "已完成"),
    FAILED("failed", "失败/流产");

    fun countOf(counts: AiMyTasksCounts?): Int? = counts?.let {
        when (this) {
            ALL -> it.all
            ACTIVE -> it.active
            POOL -> it.pool
            DONE -> it.done
            FAILED -> it.failed
        }
    }
}

enum class HallView(val api: String, val label: String) {
    QUEUE("queue", "排队中"),
    DONE("done", "最近完成"),
}

enum class CrowdSort(val api: String, val label: String) {
    NEAR("near", "差额最少"),
    NEW("new", "最新发起"),
    EXPIRING("expiring", "即将到期"),
}

data class AiPagedList<T>(
    val items: List<T> = emptyList(),
    val page: Int = 1,
    val totalPages: Int = 1,
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val loadingMore: Boolean = false,
    val error: UiError? = null,
    val loadMoreError: String? = null,
    val loadedKey: String? = null,
    val entryBatch: Int = 0,
) {
    val hasMore: Boolean get() = page < totalPages
}

data class AiCenterUiState(
    val mod: AiMod = AiMod.MTR,
    val summary: AiCenterSummaryData? = null,
    val summaryLoading: Boolean = false,
    val myFilter: MyTaskFilter = MyTaskFilter.ALL,
    val myCounts: AiMyTasksCounts? = null,
    val myTasks: AiPagedList<AiMyTaskRow> = AiPagedList(),
    val hallView: HallView = HallView.QUEUE,
    val hallSummary: AiHallSummaryData? = null,
    val hall: AiPagedList<AiHallRow> = AiPagedList(),
    val watchingIds: Set<Long> = emptySet(),
    val crowdSort: CrowdSort = CrowdSort.NEAR,
    val crowdQuota: AiCrowdQuotaData? = null,
    val crowd: AiPagedList<AiCrowdRow> = AiPagedList(),
    val contributingAid: Long? = null,
) {
    val availQuota: Int
        get() = when (mod) {
            AiMod.MTR -> crowdQuota?.quota ?: summary?.mtr_quota?.quota ?: 0
            AiMod.MCOLOR -> crowdQuota?.total ?: summary?.color_quota?.total ?: 0
        }

    val maintActive: Boolean
        get() = when (mod) {
            AiMod.MTR -> (summary?.mtr_maint?.maint ?: 0) != 0
            AiMod.MCOLOR -> (summary?.color_maint?.maint ?: 0) != 0
        }

    val maintMsg: String
        get() = when (mod) {
            AiMod.MTR -> summary?.mtr_maint?.msg.orEmpty()
            AiMod.MCOLOR -> summary?.color_maint?.msg.orEmpty()
        }

    val effectiveHallSummary: AiHallSummaryData?
        get() = hallSummary ?: when (mod) {
            AiMod.MTR -> summary?.mtr_summary
            AiMod.MCOLOR -> summary?.color_summary
        }

    val quotaPillText: String?
        get() = when (mod) {
            AiMod.MTR -> summary?.mtr_quota?.let { q ->
                val cur = q.quota ?: return@let null
                val lim = q.limit
                val prefix = if ((q.vip ?: 0) > 0) "月卡" else "今日"
                if (lim != null && lim > 0) "$prefix $cur/$lim" else "$prefix $cur 页"
            }
            AiMod.MCOLOR -> summary?.color_quota?.total?.let { "可用 $it 页" }
        }
}

class AiCenterViewModel(
    private val aiRepo: AiRepo,
    initialMod: AiMod,
) : ViewModel() {

    private val _state = MutableStateFlow(AiCenterUiState(mod = initialMod))
    val state: StateFlow<AiCenterUiState> = _state.asStateFlow()

    private val _notice = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val notice: SharedFlow<String> = _notice.asSharedFlow()

    private var summaryJob: Job? = null
    private var myJob: Job? = null
    private var hallJob: Job? = null
    private var crowdJob: Job? = null

    fun onLoggedOut() {
        cancelAll()
        _state.update {
            AiCenterUiState(
                mod = it.mod,
                myFilter = it.myFilter,
                hallView = it.hallView,
                crowdSort = it.crowdSort,
            )
        }
    }

    fun selectMod(mod: AiMod, activeTab: AiCenterTab) {
        if (_state.value.mod == mod) return
        cancelAll()
        _state.update {
            it.copy(
                mod = mod,
                myCounts = null,
                myTasks = AiPagedList(),
                hallSummary = null,
                hall = AiPagedList(),
                crowdQuota = null,
                crowd = AiPagedList(),
            )
        }
        loadSummary()
        ensureTabLoaded(activeTab, force = true)
    }

    fun ensureSummaryLoaded() {
        val s = _state.value
        if (s.summary == null && !s.summaryLoading) {
            loadSummary()
        }
    }

    fun refreshAll(activeTab: AiCenterTab) {
        loadSummary()
        when (activeTab) {
            AiCenterTab.MY_TASKS -> loadMyTasks(page = 1, refresh = true)
            AiCenterTab.HALL -> loadHall(page = 1, refresh = true)
            AiCenterTab.CROWD -> loadCrowd(page = 1, refresh = true)
        }
    }

    fun ensureTabLoaded(tab: AiCenterTab, force: Boolean = false) {
        when (tab) {
            AiCenterTab.MY_TASKS -> {
                val key = myKey()
                if (force || _state.value.myTasks.loadedKey != key) {
                    loadMyTasks(page = 1, refresh = false)
                }
            }
            AiCenterTab.HALL -> {
                val key = hallKey()
                if (force || _state.value.hall.loadedKey != key) {
                    loadHall(page = 1, refresh = false)
                }
            }
            AiCenterTab.CROWD -> {
                val key = crowdKey()
                if (force || _state.value.crowd.loadedKey != key) {
                    loadCrowd(page = 1, refresh = false)
                }
            }
        }
    }

    fun selectMyFilter(filter: MyTaskFilter) {
        if (_state.value.myFilter == filter) return
        _state.update { it.copy(myFilter = filter) }
        loadMyTasks(page = 1, refresh = false)
    }

    fun refreshMyTasks() {
        loadSummary()
        loadMyTasks(page = 1, refresh = true)
    }

    fun loadMoreMyTasks() {
        val list = _state.value.myTasks
        if (list.loading || list.refreshing || list.loadingMore || !list.hasMore) return
        loadMyTasks(page = list.page + 1, refresh = false)
    }

    fun selectHallView(view: HallView) {
        if (_state.value.hallView == view) return
        _state.update { it.copy(hallView = view) }
        loadHall(page = 1, refresh = false)
    }

    fun refreshHall() {
        loadSummary()
        loadHall(page = 1, refresh = true)
    }

    fun loadMoreHall() {
        val s = _state.value
        if (s.hallView != HallView.DONE) return
        val list = s.hall
        if (list.loading || list.refreshing || list.loadingMore || !list.hasMore) return
        loadHall(page = list.page + 1, refresh = false)
    }

    fun watchHallItem(aid: Long) {
        val s = _state.value
        if (aid <= 0L || aid in s.watchingIds) return
        val target = s.hall.items.firstOrNull { it.aid == aid }
        if (target?.watching == true) return
        val mod = s.mod
        _state.update { it.copy(watchingIds = it.watchingIds + aid) }
        viewModelScope.launch {
            try {
                val env = aiRepo.aiHallWatch(mod.api, aid)
                if (env.code == 0) {
                    _state.update { cur ->
                        if (cur.mod != mod) cur
                        else cur.copy(
                            hall = cur.hall.copy(
                                items = cur.hall.items.map { row ->
                                    if (row.aid == aid) row.copy(watching = true) else row
                                },
                            ),
                        )
                    }
                    val msg = env.data?.msg?.takeIf { it.isNotBlank() } ?: "已加入完成提醒"
                    _notice.tryEmit(msg)
                } else {
                    _notice.tryEmit(env.msg ?: "订阅失败，请稍后再试")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _notice.tryEmit(e.toUiError().message)
            } finally {
                _state.update { it.copy(watchingIds = it.watchingIds - aid) }
            }
        }
    }

    fun selectCrowdSort(sort: CrowdSort) {
        if (_state.value.crowdSort == sort) return
        _state.update { it.copy(crowdSort = sort) }
        loadCrowd(page = 1, refresh = false)
    }

    fun refreshCrowd() {
        loadSummary()
        loadCrowd(page = 1, refresh = true)
    }

    fun loadMoreCrowd() {
        val list = _state.value.crowd
        if (list.loading || list.refreshing || list.loadingMore || !list.hasMore) return
        loadCrowd(page = list.page + 1, refresh = false)
    }

    fun submitCrowdContrib(
        aid: Long,
        pages: Int,
        onSuccess: () -> Unit,
    ) {
        if (_state.value.contributingAid != null) return
        val mod = _state.value.mod
        _state.update { it.copy(contributingAid = aid) }
        viewModelScope.launch {
            try {
                val env = aiRepo.aiCrowdContrib(mod.api, aid, pages)
                if (env.code == 0) {
                    val nextState = env.data?.status?.state.orEmpty()
                    val msg = if (nextState == "queued" || nextState == "running") {
                        "已集齐满额并自动进入处理队列"
                    } else {
                        "已投入 $pages 页，感谢支持"
                    }
                    _notice.tryEmit(msg)
                    onSuccess()
                    loadSummary()
                    loadCrowd(page = 1, refresh = true)
                    // 同步清掉「我的任务」缓存键，切回时刷新出刚参与的众筹
                    _state.update { it.copy(myTasks = it.myTasks.copy(loadedKey = null)) }
                } else {
                    _notice.tryEmit(env.msg ?: "投入失败，请稍后再试")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _notice.tryEmit(e.toUiError().message)
            } finally {
                _state.update { it.copy(contributingAid = null) }
            }
        }
    }

    private fun loadSummary() {
        val mod = _state.value.mod
        summaryJob?.cancel()
        _state.update { it.copy(summaryLoading = true) }
        summaryJob = viewModelScope.launch {
            try {
                val data = aiRepo.aiCenterSummary(mod.api)
                _state.update { it.copy(summary = data, summaryLoading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.update { it.copy(summaryLoading = false) }
            }
        }
    }

    private fun loadMyTasks(page: Int, refresh: Boolean) {
        val mod = _state.value.mod
        val filter = _state.value.myFilter
        val key = "${mod.api}:${filter.api}"
        myJob?.cancel()
        val isAppend = page > 1
        _state.update { s ->
            val cur = s.myTasks
            val resetItems = !isAppend && !refresh && cur.loadedKey != key
            s.copy(
                myTasks = cur.copy(
                    items = if (resetItems) emptyList() else cur.items,
                    loading = !isAppend && !refresh,
                    refreshing = refresh,
                    loadingMore = isAppend,
                    error = if (isAppend) cur.error else null,
                    loadMoreError = null,
                ),
            )
        }
        myJob = viewModelScope.launch {
            try {
                val data = aiRepo.aiMyTasks(mod.api, filter.api, page)
                _state.update { s ->
                    if (s.mod != mod || s.myFilter != filter) return@update s
                    val merged = if (isAppend) {
                        (s.myTasks.items + data.rows).distinctBy { "${it.aid}-${it.time_str}" }
                    } else {
                        data.rows
                    }
                    s.copy(
                        myCounts = data.counts ?: s.myCounts,
                        myTasks = s.myTasks.copy(
                            items = merged,
                            page = data.page.coerceAtLeast(page),
                            totalPages = data.pages.coerceAtLeast(1),
                            loading = false,
                            refreshing = false,
                            loadingMore = false,
                            error = null,
                            loadMoreError = null,
                            loadedKey = key,
                            entryBatch = if (isAppend) s.myTasks.entryBatch else s.myTasks.entryBatch + 1,
                        ),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val uiError = e.toUiError()
                _state.update { s ->
                    if (s.mod != mod || s.myFilter != filter) return@update s
                    s.copy(
                        myTasks = s.myTasks.copy(
                            loading = false,
                            refreshing = false,
                            loadingMore = false,
                            error = if (isAppend || s.myTasks.items.isNotEmpty()) null else uiError,
                            loadMoreError = if (isAppend) uiError.message else null,
                        ),
                    )
                }
                if (!isAppend && _state.value.myTasks.items.isNotEmpty()) {
                    _notice.tryEmit(uiError.message)
                }
            }
        }
    }

    private fun loadHall(page: Int, refresh: Boolean) {
        val mod = _state.value.mod
        val view = _state.value.hallView
        val key = "${mod.api}:${view.api}"
        hallJob?.cancel()
        val isAppend = page > 1 && view == HallView.DONE
        _state.update { s ->
            val cur = s.hall
            val resetItems = !isAppend && !refresh && cur.loadedKey != key
            s.copy(
                hall = cur.copy(
                    items = if (resetItems) emptyList() else cur.items,
                    loading = !isAppend && !refresh,
                    refreshing = refresh,
                    loadingMore = isAppend,
                    error = if (isAppend) cur.error else null,
                    loadMoreError = null,
                ),
            )
        }
        hallJob = viewModelScope.launch {
            try {
                val data = aiRepo.aiHall(mod.api, view.api, if (view == HallView.QUEUE) 1 else page)
                _state.update { s ->
                    if (s.mod != mod || s.hallView != view) return@update s
                    val merged = if (isAppend) {
                        (s.hall.items + data.rows).distinctBy { it.aid }
                    } else {
                        data.rows
                    }
                    s.copy(
                        hallSummary = data.summary ?: s.hallSummary,
                        hall = s.hall.copy(
                            items = merged,
                            page = data.page.coerceAtLeast(page),
                            totalPages = if (view == HallView.QUEUE) 1 else data.pages.coerceAtLeast(1),
                            loading = false,
                            refreshing = false,
                            loadingMore = false,
                            error = null,
                            loadMoreError = null,
                            loadedKey = key,
                            entryBatch = if (isAppend) s.hall.entryBatch else s.hall.entryBatch + 1,
                        ),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val uiError = e.toUiError()
                _state.update { s ->
                    if (s.mod != mod || s.hallView != view) return@update s
                    s.copy(
                        hall = s.hall.copy(
                            loading = false,
                            refreshing = false,
                            loadingMore = false,
                            error = if (isAppend || s.hall.items.isNotEmpty()) null else uiError,
                            loadMoreError = if (isAppend) uiError.message else null,
                        ),
                    )
                }
                if (!isAppend && _state.value.hall.items.isNotEmpty()) {
                    _notice.tryEmit(uiError.message)
                }
            }
        }
    }

    private fun loadCrowd(page: Int, refresh: Boolean) {
        val mod = _state.value.mod
        val sort = _state.value.crowdSort
        val key = "${mod.api}:${sort.api}"
        crowdJob?.cancel()
        val isAppend = page > 1
        _state.update { s ->
            val cur = s.crowd
            val resetItems = !isAppend && !refresh && cur.loadedKey != key
            s.copy(
                crowd = cur.copy(
                    items = if (resetItems) emptyList() else cur.items,
                    loading = !isAppend && !refresh,
                    refreshing = refresh,
                    loadingMore = isAppend,
                    error = if (isAppend) cur.error else null,
                    loadMoreError = null,
                ),
            )
        }
        crowdJob = viewModelScope.launch {
            try {
                val data = aiRepo.aiCrowd(mod.api, sort.api, page)
                _state.update { s ->
                    if (s.mod != mod || s.crowdSort != sort) return@update s
                    val merged = if (isAppend) {
                        (s.crowd.items + data.rows).distinctBy { it.aid }
                    } else {
                        data.rows
                    }
                    s.copy(
                        crowdQuota = data.quota ?: s.crowdQuota,
                        crowd = s.crowd.copy(
                            items = merged,
                            page = data.page.coerceAtLeast(page),
                            totalPages = data.pages.coerceAtLeast(1),
                            loading = false,
                            refreshing = false,
                            loadingMore = false,
                            error = null,
                            loadMoreError = null,
                            loadedKey = key,
                            entryBatch = if (isAppend) s.crowd.entryBatch else s.crowd.entryBatch + 1,
                        ),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val uiError = e.toUiError()
                _state.update { s ->
                    if (s.mod != mod || s.crowdSort != sort) return@update s
                    s.copy(
                        crowd = s.crowd.copy(
                            loading = false,
                            refreshing = false,
                            loadingMore = false,
                            error = if (isAppend || s.crowd.items.isNotEmpty()) null else uiError,
                            loadMoreError = if (isAppend) uiError.message else null,
                        ),
                    )
                }
                if (!isAppend && _state.value.crowd.items.isNotEmpty()) {
                    _notice.tryEmit(uiError.message)
                }
            }
        }
    }

    private fun myKey() = "${_state.value.mod.api}:${_state.value.myFilter.api}"
    private fun hallKey() = "${_state.value.mod.api}:${_state.value.hallView.api}"
    private fun crowdKey() = "${_state.value.mod.api}:${_state.value.crowdSort.api}"

    private fun cancelAll() {
        summaryJob?.cancel()
        myJob?.cancel()
        hallJob?.cancel()
        crowdJob?.cancel()
    }

    companion object {
        fun factory(container: AppContainer, initialMod: AiMod): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    AiCenterViewModel(container.aiRepo, initialMod) as T
            }
    }
}
