package com.nekotoon.app.ui.detail

import com.nekotoon.app.data.api.ApiException
import com.nekotoon.app.data.api.dto.AlbumDetail
import com.nekotoon.app.data.api.dto.CorrectionResult
import com.nekotoon.app.data.repo.Correction
import com.nekotoon.app.data.repo.CorrectionApi
import com.nekotoon.app.ui.common.toUiError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class CorrectionController(
    private val scope: CoroutineScope,
    private val api: CorrectionApi,
    private val onTagsUpdated: (List<String>) -> Unit,
) {
    private val data = MutableStateFlow<CorrectionState?>(null)
    val state = data.asStateFlow()
    private var requestJob: Job? = null
    private var suggestionJob: Job? = null

    fun open(uid: Long, detail: AlbumDetail, mode: CorrectionMode) {
        if (data.value != null || mode == CorrectionMode.ADD && !detail.can_tag_edit) return
        val draft = CorrectionDraft(mode, title = detail.title)
        data.value = CorrectionState(uid, detail, draft)
        refreshStatus()
        if (mode == CorrectionMode.ADD) suggest("")
    }

    fun reset() {
        requestJob?.cancel()
        suggestionJob?.cancel()
        data.value = null
    }

    fun edit(draft: CorrectionDraft) {
        val current = data.value ?: return
        if (current.submitting) return
        data.value = current.copy(draft = draft, error = null, success = null)
        if (draft.mode == CorrectionMode.ADD && current.draft.keyword != draft.keyword) {
            suggest(draft.keyword)
        }
    }

    fun addTags(suggestion: String? = null) {
        val current = data.value ?: return
        if (current.submitting) return
        val draft = current.draft
        val input = if (suggestion == null) draft.input else draft.withSuggestion(suggestion)
        val tags = proposedTags(current.detail.tags, draft.selected, input)
        val error = current.tagLimitError(tags.size)
            ?: if (tags == draft.selected) "请添加尚未使用的标签" else null
        if (error != null) {
            data.value = current.copy(error = error, success = null)
            return
        }
        edit(draft.copy(selected = tags, input = ""))
    }

    private fun suggest(keyword: String) {
        suggestionJob?.cancel()
        data.value = data.value?.copy(suggestions = emptyList())
        suggestionJob = scope.launch {
            if (keyword.isNotEmpty()) delay(260)
            val names = try {
                api.suggest(keyword)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            ensureActive()
            data.value = data.value?.copy(suggestions = names)
        }
    }

    fun refreshStatus() {
        val current = data.value ?: return
        if (current.submitting) return
        requestJob?.cancel()
        data.value = current.copy(status = null, statusError = null)
        requestJob = scope.launch { loadStatus(current) }
    }

    private suspend fun CoroutineScope.loadStatus(current: CorrectionState) {
        try {
            val status = api.status(current.uid, current.detail.id)
            ensureActive()
            data.value = data.value?.copy(status = status)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ensureActive()
            data.value = data.value?.copy(statusError = e.feedbackMessage())
        }
    }

    fun submit() {
        val current = data.value ?: return
        val correction = current.request() ?: return
        data.value = current.copy(submitting = true, error = null, success = null)
        requestJob = scope.launch {
            val result = try {
                api.submit(current.uid, current.detail.id, correction)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                data.value = data.value?.copy(error = e.feedbackMessage())
                null
            }
            ensureActive()
            if (result != null) accept(correction, result)
            data.value = data.value?.copy(status = null, submitting = false)
            loadStatus(current)
        }
    }

    private fun accept(correction: Correction, result: CorrectionResult) {
        val current = data.value ?: return
        var detail = current.detail
        val draft = current.draft
        val next = when (correction) {
            is Correction.Add -> {
                if (result.immediate && result.tags != null) {
                    detail = detail.copy(tags = result.tags)
                    onTagsUpdated(result.tags)
                }
                if (draft.keyword.isNotEmpty()) suggest("")
                draft.copy(selected = emptyList(), input = "")
            }
            is Correction.Report -> draft.copy(reportTag = null, note = "")
            is Correction.Rename -> draft.copy(title = detail.title, reason = "")
        }
        val message = result.msg.ifBlank {
            when (correction) {
                is Correction.Add -> if (result.immediate) "标签已生效" else "已提交系统审核，通过后将自动显示"
                is Correction.Report -> "已收到举报，系统将尽快核查处理"
                is Correction.Rename -> "已提交重命名申请，将由管理员人工审核"
            }
        }
        data.value = data.value?.copy(detail = detail, draft = next, success = message)
    }
}

private fun Exception.feedbackMessage(): String =
    (this as? ApiException)?.serverMsg?.takeIf { it.isNotBlank() } ?: toUiError().message
