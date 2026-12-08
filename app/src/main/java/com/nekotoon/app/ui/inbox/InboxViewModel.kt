package com.nekotoon.app.ui.inbox

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nekotoon.app.data.api.dto.SixinMessageDto
import com.nekotoon.app.data.api.dto.SixinThreadDto
import com.nekotoon.app.data.repo.InboxRepo
import com.nekotoon.app.di.AppContainer
import com.nekotoon.app.ui.common.UiError
import com.nekotoon.app.ui.common.toUiError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class InboxUiState(
    val threads: List<SixinThreadDto> = emptyList(),
    val selectedRepid: Long? = null,
    val messages: List<SixinMessageDto> = emptyList(),
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val loadingMessages: Boolean = false,
    val loadedOnce: Boolean = false,
    val error: UiError? = null,
    val entryBatch: Int = 0,
) {
    val selectedThread: SixinThreadDto?
        get() = threads.firstOrNull { it.repid == selectedRepid } ?: threads.firstOrNull()
}

class InboxViewModel(
    private val inboxRepo: InboxRepo,
) : ViewModel() {

    private val _state = MutableStateFlow(InboxUiState())
    val state: StateFlow<InboxUiState> = _state.asStateFlow()

    private var loadJob: Job? = null
    private var dialogJob: Job? = null

    fun onLoggedOut() {
        loadJob?.cancel()
        dialogJob?.cancel()
        inboxRepo.reset()
        _state.value = InboxUiState()
    }

    fun ensureLoaded() {
        val s = _state.value
        if (!s.loadedOnce && !s.loading) {
            load(refresh = false)
        }
    }

    fun refresh() = load(refresh = true)

    fun selectThread(repid: Long) {
        if (_state.value.selectedRepid == repid) return
        _state.update { it.copy(selectedRepid = repid, messages = emptyList(), error = null) }
        loadDialog(repid)
    }

    private fun load(refresh: Boolean) {
        loadJob?.cancel()
        dialogJob?.cancel()
        _state.update { s ->
            s.copy(
                loading = !refresh && !s.loadedOnce,
                refreshing = refresh,
                error = null,
            )
        }
        loadJob = viewModelScope.launch {
            try {
                val threads = inboxRepo.listSystemThreads(page = 1)
                val target = threads.firstOrNull { it.repid == _state.value.selectedRepid }
                    ?: threads.firstOrNull { it.unread > 0 }
                    ?: threads.firstOrNull()

                if (target == null) {
                    _state.update {
                        it.copy(
                            threads = emptyList(),
                            selectedRepid = null,
                            messages = emptyList(),
                            loading = false,
                            refreshing = false,
                            loadingMessages = false,
                            loadedOnce = true,
                            error = null,
                        )
                    }
                    return@launch
                }

                _state.update {
                    it.copy(
                        threads = threads,
                        selectedRepid = target.repid,
                        loadingMessages = true,
                    )
                }

                val rawMessages = inboxRepo.dialogMessages(target.repid)
                val ordered = orderNewestFirst(rawMessages)
                val updatedThreads = threads.map { t ->
                    if (t.repid == target.repid) t.copy(unread = 0) else t
                }
                inboxRepo.setLocalUnread(updatedThreads.sumOf { it.unread.coerceAtLeast(0) })

                _state.update { s ->
                    s.copy(
                        threads = updatedThreads,
                        selectedRepid = target.repid,
                        messages = ordered,
                        loading = false,
                        refreshing = false,
                        loadingMessages = false,
                        loadedOnce = true,
                        error = null,
                        entryBatch = s.entryBatch + 1,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        loading = false,
                        refreshing = false,
                        loadingMessages = false,
                        error = e.toUiError(),
                    )
                }
            }
        }
    }

    private fun loadDialog(repid: Long) {
        dialogJob?.cancel()
        _state.update { it.copy(loadingMessages = true, error = null) }
        dialogJob = viewModelScope.launch {
            try {
                val rawMessages = inboxRepo.dialogMessages(repid)
                val ordered = orderNewestFirst(rawMessages)
                val updatedThreads = _state.value.threads.map { t ->
                    if (t.repid == repid) t.copy(unread = 0) else t
                }
                inboxRepo.setLocalUnread(updatedThreads.sumOf { it.unread.coerceAtLeast(0) })
                _state.update { s ->
                    if (s.selectedRepid != repid) return@update s
                    s.copy(
                        threads = updatedThreads,
                        messages = ordered,
                        loadingMessages = false,
                        error = null,
                        entryBatch = s.entryBatch + 1,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { s ->
                    if (s.selectedRepid != repid) return@update s
                    s.copy(
                        loadingMessages = false,
                        error = e.toUiError(),
                    )
                }
            }
        }
    }

    /** 通知流最新在前：优先按 id 降序，id 相同或缺失时反转原始顺序。 */
    private fun orderNewestFirst(raw: List<SixinMessageDto>): List<SixinMessageDto> {
        if (raw.size <= 1) return raw
        val hasDistinctIds = raw.map { it.id }.distinct().size == raw.size && raw.all { it.id > 0L }
        return if (hasDistinctIds) raw.sortedByDescending { it.id } else raw.asReversed()
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    InboxViewModel(container.inboxRepo) as T
            }
    }
}
