package com.nekotoon.app.ui.settings

import com.nekotoon.app.data.api.ApiException
import com.nekotoon.app.data.api.dto.ContentBlocks
import com.nekotoon.app.data.repo.AccountState
import com.nekotoon.app.data.repo.BlockEdit
import com.nekotoon.app.data.repo.applyConfirmed
import com.nekotoon.app.data.repo.uploaderNamed
import com.nekotoon.app.data.repo.validationError
import com.nekotoon.app.ui.common.UiError
import com.nekotoon.app.ui.common.toUiError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

internal data class ContentBlockState(
    val uid: Long? = null,
    val rules: ContentBlocks? = null,
    val busy: Boolean = false,
    val error: UiError? = null,
    val editError: String? = null,
    val saved: Int = 0,
    val completedBatches: Int = 0,
    val failedEdits: List<BlockEdit> = emptyList(),
    val processed: Int = 0,
    val total: Int = 0,
    val resolvingUids: Boolean = false,
)

/** 设置页和搜索筛选面板共享同一份名单。写入只在服务端确认后生效。 */
internal class ContentBlockController(
    private val scope: CoroutineScope,
    private val account: StateFlow<AccountState>,
    private val request: suspend (Long, BlockEdit?) -> ContentBlocks,
    private val postNotice: (String) -> Unit,
    private val onChanged: () -> Unit,
) {
    private val currentUid get() = (account.value as? AccountState.LoggedIn)?.user?.uid
    private val mutableState = MutableStateFlow(ContentBlockState(currentUid))
    val state = mutableState.asStateFlow()
    private var job: Job? = null
    private var uidJob: Job? = null

    init {
        scope.launch {
            account.map { (it as? AccountState.LoggedIn)?.user?.uid }
                .distinctUntilChanged()
                .collect { uid ->
                    if (uid != state.value.uid) {
                        job?.cancel()
                        uidJob?.cancel()
                        mutableState.value = ContentBlockState(uid)
                    }
                }
        }
    }

    fun loadIfNeeded() {
        if (state.value.rules == null) refresh()
    }

    fun refresh() {
        val uid = currentUid ?: return
        val previous = state.value
        if (previous.busy || previous.uid != uid) return
        mutableState.value = previous.copy(busy = true, error = null, editError = null)
        job = scope.launch {
            val rules = try {
                request(uid, null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                if (currentUid != uid) return@launch
                val error = e.blockError()
                mutableState.value = state.value.copy(busy = false, error = error.takeIf { previous.rules == null })
                if (previous.rules != null) postNotice("刷新屏蔽名单失败，${error.message}")
                return@launch
            }
            ensureActive()
            if (currentUid != uid) return@launch
            uidJob?.cancel()
            mutableState.value = state.value.copy(rules = rules, busy = false, resolvingUids = false)
            if (previous.rules != null && previous.rules != rules) onChanged()
        }
    }

    /** 仅缺少解除屏蔽所需的 UID 时补查，迟到的名单不能覆盖本地变更。 */
    fun resolveUploaderIds() {
        val uid = currentUid ?: return
        val snapshot = state.value
        val uploaders = snapshot.rules?.uploaders ?: return
        if (snapshot.uid != uid || snapshot.resolvingUids || uploaders.none { it.uid <= 0 }) return
        mutableState.value = snapshot.copy(resolvingUids = true)
        uidJob = scope.launch {
            val latest = try {
                request(uid, null)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            ensureActive()
            if (currentUid != uid) return@launch
            val current = mutableState.value
            val rules = current.rules ?: return@launch
            val users = rules.uploaders.map { user ->
                if (user.uid > 0) user else latest?.uploaderNamed(user.name) ?: user
            }
            mutableState.value = current.copy(rules = rules.copy(uploaders = users), resolvingUids = false)
        }
    }

    fun clearEditError() {
        mutableState.value = state.value.copy(editError = null, failedEdits = emptyList())
    }

    fun submit(edit: BlockEdit) = submitBatch(listOf(edit))

    /** 同一批只操作一类名单。每项确认后更新本地，整批结束只通知列表刷新一次。 */
    fun submitBatch(edits: List<BlockEdit>) {
        val uid = currentUid ?: return
        val previous = state.value
        if (previous.busy || previous.uid != uid || previous.rules == null || edits.isEmpty()) return
        val batch = edits.distinct()
        val first = batch.first()
        require(batch.all { it::class == first::class })
        mutableState.value = previous.copy(
            busy = true, error = null, editError = null, failedEdits = emptyList(),
            processed = 0, total = batch.size,
        )
        job = scope.launch {
            val failed = mutableListOf<BlockEdit>()
            var failure: String? = null
            for ((index, edit) in batch.withIndex()) {
                ensureActive()
                if (currentUid != uid) return@launch
                val validation = requireNotNull(state.value.rules).validationError(edit)
                if (validation != null) {
                    failed += edit
                    failure = failure ?: validation
                } else {
                    val response = try {
                        request(uid, edit)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        ensureActive()
                        if (currentUid != uid) return@launch
                        val message = e.blockError().message
                        // 仅单项参数错误或目标不存在时继续，其他错误保留未处理项。
                        if (e !is ApiException || (e.code != 1 && e.code != 404)) {
                            failure = message
                            failed += batch.drop(index)
                            break
                        }
                        failure = failure ?: message
                        failed += edit
                        null
                    }
                    ensureActive()
                    if (currentUid != uid) return@launch
                    if (response != null) {
                        val current = state.value
                        mutableState.value = current.copy(
                            rules = requireNotNull(current.rules).applyConfirmed(edit, response),
                            saved = current.saved + 1,
                        )
                    }
                }
                mutableState.value = state.value.copy(processed = index + 1)
            }
            val succeeded = batch.size - failed.size
            val error = if (failure != null && batch.size > 1) {
                "已完成 $succeeded 项，剩余 ${failed.size} 项。$failure"
            } else failure
            mutableState.value = state.value.copy(
                busy = false, processed = 0, total = 0, editError = error, failedEdits = failed,
                completedBatches = previous.completedBatches + 1,
            )
            if (succeeded > 0) onChanged()
            val adding = first is BlockEdit.AddUploader || first is BlockEdit.AddTag
            val notice = when {
                batch.size > 1 && error != null -> error
                error != null -> if (adding) "添加屏蔽失败，$error" else "解除屏蔽失败，$error"
                batch.size > 1 -> if (adding) "已屏蔽 $succeeded 项" else "已解除 $succeeded 项屏蔽"
                else -> previous.rules.successMessage(first)
            }
            postNotice(notice)
            if (first is BlockEdit.AddUploader && succeeded > 0) {
                uidJob?.cancel()
                mutableState.value = state.value.copy(resolvingUids = false)
                resolveUploaderIds()
            }
        }
    }
}

private fun Exception.blockError(): UiError =
    (this as? ApiException)?.serverMsg?.takeIf { it.isNotBlank() }?.let { UiError(it) } ?: toUiError()

private fun ContentBlocks.successMessage(edit: BlockEdit): String = when (edit) {
    is BlockEdit.AddUploader -> "已屏蔽投稿者「${edit.name.trim()}」"
    is BlockEdit.AddTag -> "已屏蔽标签「${edit.tag.trim()}」"
    is BlockEdit.RemoveUploader -> {
        val name = uploaders.firstOrNull { it.uid == edit.uid }?.displayName ?: "UID ${edit.uid}"
        "已解除对投稿者「$name」的屏蔽"
    }
    is BlockEdit.RemoveTag -> "已解除对标签「${edit.tag}」的屏蔽"
}
