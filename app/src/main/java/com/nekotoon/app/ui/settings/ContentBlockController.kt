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
    val lastEdit: BlockEdit? = null,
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

    fun refresh() = submit(null)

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

    private fun editFailed(edit: BlockEdit, message: String) {
        val action = when (edit) {
            is BlockEdit.AddUploader, is BlockEdit.AddTag -> "添加屏蔽失败"
            is BlockEdit.RemoveUploader, is BlockEdit.RemoveTag -> "解除屏蔽失败"
        }
        mutableState.value = state.value.copy(busy = false, editError = message)
        postNotice("$action，$message")
    }

    fun clearEditError() {
        mutableState.value = state.value.copy(editError = null)
    }

    fun submit(edit: BlockEdit?) {
        val uid = currentUid ?: return
        val previous = state.value
        if (previous.busy || previous.uid != uid) return
        if (edit != null) {
            val rules = previous.rules ?: return
            val error = rules.validationError(edit)
            if (error != null) {
                editFailed(edit, error)
                return
            }
        }
        mutableState.value = previous.copy(busy = true, error = null, editError = null)
        job = scope.launch {
            val response = try {
                request(uid, edit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                if (currentUid != uid) return@launch
                val error = (e as? ApiException)?.serverMsg?.takeIf { it.isNotBlank() }
                    ?.let { UiError(it) } ?: e.toUiError()
                if (edit == null) {
                    mutableState.value = state.value.copy(busy = false, error = error.takeIf { previous.rules == null })
                    if (previous.rules != null) postNotice("刷新屏蔽名单失败，${error.message}")
                } else {
                    editFailed(edit, error.message)
                }
                return@launch
            }
            ensureActive()
            if (currentUid != uid) return@launch
            val rules = if (edit == null) response else requireNotNull(state.value.rules).applyConfirmed(edit, response)
            if (edit == null || (edit is BlockEdit.AddUploader && rules.uploaders.first().uid <= 0)) {
                uidJob?.cancel()
            }
            mutableState.value = ContentBlockState(
                uid = uid,
                rules = rules,
                saved = previous.saved + if (edit == null) 0 else 1,
                lastEdit = edit,
                resolvingUids = uidJob?.isActive == true,
            )
            if (edit != null || (previous.rules != null && previous.rules != rules)) onChanged()
            val notice = when (edit) {
                is BlockEdit.AddUploader -> "已屏蔽投稿者「${edit.name.trim()}」"
                is BlockEdit.AddTag -> "已屏蔽标签「${edit.tag.trim()}」"
                is BlockEdit.RemoveUploader -> {
                    val name = previous.rules?.uploaders?.find { it.uid == edit.uid }?.displayName ?: "UID ${edit.uid}"
                    "已解除对投稿者「$name」的屏蔽"
                }
                is BlockEdit.RemoveTag -> "已解除对标签「${edit.tag}」的屏蔽"
                null -> return@launch
            }
            postNotice(notice)
            if (edit is BlockEdit.AddUploader && rules.uploaders.first().uid <= 0) resolveUploaderIds()
        }
    }
}
