package com.nekotoon.app.ui.reader

import com.nekotoon.app.data.api.ApiException
import com.nekotoon.app.data.api.dto.RepairCheck
import com.nekotoon.app.data.api.dto.RepairTask
import com.nekotoon.app.data.repo.REPAIR_PAGE_SIZE
import com.nekotoon.app.data.repo.RepairApi
import com.nekotoon.app.data.repo.RepairOptions
import com.nekotoon.app.data.repo.RepairTarget
import com.nekotoon.app.ui.common.toUiError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 单页上色修复尚未上线，保留入口和实现，暂停发起线上请求。 */
internal const val PAGE_REPAIR_AVAILABLE = false

internal data class RepairState(
    val target: RepairTarget,
    val styleName: String,
    val check: RepairCheck? = null,
    val id: Long? = null,
    val task: RepairTask? = null,
    val history: List<RepairTask> = emptyList(),
    val historyPage: Int = 0,
    val moreHistory: Boolean = true,
    val showingHistory: Boolean = false,
    val currentPageTask: Long? = null,
    val loading: Boolean = false,
    val writing: Boolean = false,
    val error: String? = null,
    val message: String? = null,
) {
    val fromHistory get() = id != null && id != currentPageTask
    val page get() = task?.page_num?.takeIf { it > 0 } ?: target.page
    val style get() = task?.style_label?.takeIf { it.isNotBlank() } ?:
        if (fromHistory) task?.style?.takeIf { it.isNotBlank() } ?: "上色" else styleName
    val cost get() = task?.cost_pages ?: check?.cost_pages ?: -1
    val count get() = (task?.batch_total ?: check?.batch_size ?: 3).takeIf { it > 0 } ?: 3
    val canCreate get() = !writing && !loading && error == null && !showingHistory && cost >= 0 &&
        if (id == null) check?.can_repair == true else task?.canRegenerate == true
}

/** 长按锁定真实页号，后续轮询和写入都不再读取阅读进度。 */
internal class RepairController(
    private val scope: CoroutineScope,
    private val api: RepairApi,
    private val accountId: () -> Long?,
    private val onApplied: (RepairTarget, Long, Int, String) -> Unit,
    private val onCreated: () -> Unit,
) {
    private val data = MutableStateFlow<RepairState?>(null)
    val state = data.asStateFlow()
    private var job: Job? = null
    private var owner: Long? = null
    private var active = true

    fun open(target: RepairTarget, styleName: String) {
        if (data.value?.writing == true) return
        job?.cancel()
        owner = accountId()
        data.value = RepairState(target, styleName)
        checkPage()
    }

    fun close() {
        if (data.value?.writing == true) return
        clear()
    }

    private fun clear() {
        job?.cancel()
        data.value = null
        owner = null
    }

    fun accountChanged() {
        if (owner != accountId()) clear()
    }

    fun setActive(value: Boolean) {
        if (active == value) return
        active = value
        val current = data.value ?: return
        if (!current.writing && current.task?.generating == true && !current.showingHistory) {
            if (active) detail(requireNotNull(current.id)) else job?.cancel()
        }
    }

    private fun run(start: RepairState, write: Boolean = false, block: suspend CoroutineScope.() -> Unit) {
        if (data.value?.writing == true || !validAccount()) return
        job?.cancel()
        data.value = start.copy(loading = !write, writing = write, error = null, message = null)
        job = scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                if (!validAccount()) return@launch
                val current = data.value ?: return@launch
                val error = when {
                    e is ApiException && !e.serverMsg.isNullOrBlank() -> e.serverMsg
                    e is IllegalArgumentException -> "任务与当前页不匹配，请重新检查"
                    current.writing -> "未能确认操作结果，请先刷新任务状态，避免重复提交"
                    else -> e.toUiError().message
                }
                data.value = current.copy(loading = false, writing = false, error = error)
            }
        }
    }

    private fun validAccount(): Boolean {
        if (owner != accountId()) {
            clear()
            return false
        }
        if (owner != null) return true
        data.value = data.value?.copy(error = "请先登录官方账号")
        return false
    }

    fun checkPage() {
        val current = data.value ?: return
        val start = RepairState(current.target, current.styleName)
        run(start) {
            val info = api.check(start.target)
            ensureActive()
            if (!validAccount()) return@run
            val id = info.repair_id.takeIf { it > 0 }
            data.value = start.copy(check = info, id = id, currentPageTask = id, loading = id != null)
            if (id != null) readDetail(id)
        }
    }

    fun history(next: Boolean = false) {
        val current = data.value ?: return
        if (next && (!current.moreHistory || current.loading)) return
        val page = if (next) current.historyPage + 1 else 1
        val start = current.copy(showingHistory = true, task = null, id = null, check = null)
        run(start) {
            val rows = api.history(page)
            ensureActive()
            if (!validAccount()) return@run
            val all = if (next) start.history + rows else rows
            data.value = start.copy(
                history = all.filter { it.id > 0 }.distinctBy { it.id },
                historyPage = page,
                moreHistory = rows.size >= REPAIR_PAGE_SIZE,
                loading = false,
                error = null,
                message = null,
            )
        }
    }

    fun detail(id: Long) {
        val current = data.value ?: return
        if (id <= 0 || (id != current.id && current.history.none { it.id == id })) return
        run(current.copy(id = id, showingHistory = false, task = current.task?.takeIf { it.id == id })) {
            readDetail(id)
        }
    }

    private suspend fun CoroutineScope.readDetail(id: Long) {
        while (true) {
            val task = api.detail(id)
            ensureActive()
            if (!validAccount()) return
            val current = data.value ?: return
            require(task.id == id && task.page_num > 0)
            if (id == current.currentPageTask) {
                require(task.page_num == current.target.page)
                require(task.aid == 0L || task.aid == current.target.aid)
                require(task.style.isBlank() || task.style == current.target.style)
            }
            // 替换后的详情可能短暂返回旧版本，保留已确认的选择。
            val display = current.task?.takeIf {
                it.appliedVersion != null && current.message != null && task.appliedVersion != it.appliedVersion
            } ?: task
            data.value = current.copy(task = display, loading = false, writing = false, error = null)
            if (!display.generating || !active) return
            delay(3_000L)
        }
    }

    fun retry() {
        val current = data.value ?: return
        when {
            current.showingHistory -> history()
            current.id != null -> detail(current.id)
            else -> checkPage()
        }
    }

    fun generate(confirmed: RepairState, options: RepairOptions) {
        if (confirmed != data.value || !confirmed.canCreate) return
        run(confirmed, write = true) {
            val id = api.create(confirmed.target.takeIf { confirmed.id == null }, confirmed.id, options)
            ensureActive()
            if (!validAccount()) return@run
            require(id > 0)
            data.value = confirmed.copy(
                id = id,
                currentPageTask = if (confirmed.fromHistory) confirmed.currentPageTask else id,
                loading = true,
                task = null,
                message = "已提交修复，可稍后从修复记录查看",
            )
            onCreated()
            readDetail(id)
        }
    }

    fun apply(confirmed: RepairState, version: Int) {
        val task = confirmed.task ?: return
        if (confirmed != data.value || confirmed.loading || confirmed.error != null || !task.canApply(version)) return
        val candidate = task.versions.first { it.ver == version }
        run(confirmed, write = true) {
            api.apply(task.id, version)
            ensureActive()
            if (!validAccount()) return@run
            val updated = task.copy(
                status = 3,
                applied_ver = version,
                current_url = candidate.url,
                versions = task.versions.map { it.copy(applied = it.ver == version) },
            )
            data.value = confirmed.copy(task = updated, message = "已替换第 ${task.page_num} 页，版本 v$version", loading = true)
            if (!confirmed.fromHistory || (task.aid == confirmed.target.aid && task.style == confirmed.target.style)) {
                onApplied(confirmed.target.copy(page = task.page_num), task.id, version, candidate.url)
            }
            readDetail(task.id)
        }
    }
}
