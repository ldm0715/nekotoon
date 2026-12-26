package com.nekotoon.app.ui.detail

import com.nekotoon.app.data.api.dto.AlbumDetail
import com.nekotoon.app.data.api.dto.TagStatusData
import com.nekotoon.app.data.repo.Correction
import com.nekotoon.app.data.repo.ReportReason

internal const val REPORT_NOTE_LENGTH = 150
internal const val TITLE_LENGTH = 200
internal const val TITLE_REASON_LENGTH = 180

internal enum class CorrectionMode { ADD, REPORT, RENAME }

private val tagSeparator = Regex("""[,，\s　]+""")

internal fun proposedTags(existing: List<String>, selected: List<String>, input: String): List<String> {
    val seen = existing.mapTo(mutableSetOf()) { it.trim().lowercase() }
    return (selected + input.split(tagSeparator))
        .map { it.trim().trimStart('#', '＃') }
        .filter { it.isNotBlank() && seen.add(it.lowercase()) }
}

internal data class CorrectionDraft(
    val mode: CorrectionMode,
    val input: String = "",
    val selected: List<String> = emptyList(),
    val reportTag: String? = null,
    val reportReason: ReportReason = ReportReason.MISMATCH,
    val note: String = "",
    val title: String,
    val reason: String = "",
) {
    val keyword: String get() = input.split(tagSeparator).last().trimStart('#', '＃')

    /** 点击联想词只替换最后一个词，保留前面已经输入的标签。 */
    fun withSuggestion(tag: String): String = input.dropLast(keyword.length) + tag
}

internal data class CorrectionState(
    val uid: Long,
    val detail: AlbumDetail,
    val draft: CorrectionDraft,
    val status: TagStatusData? = null,
    val statusError: String? = null,
    val suggestions: List<String> = emptyList(),
    val submitting: Boolean = false,
    val error: String? = null,
    val success: String? = null,
) {
    val privileged get() = status?.is_priv ?: detail.is_tag_priv
    private val proposed = if (draft.mode == CorrectionMode.ADD) {
        proposedTags(detail.tags, draft.selected, draft.input)
    } else {
        emptyList()
    }
    val maxTags get() = status?.max_per_submit?.takeIf { it > 0 }

    fun tagLimitError(count: Int): String? {
        val max = maxTags
        val left = status?.tag_left
        return when {
            max != null && count > max -> "单次最多提交 $max 个标签，当前有 $count 个"
            !privileged && left != null && left <= 0 -> "近 24 小时的标签额度已用完"
            !privileged && left != null && count > left -> "剩余额度不足，最多还能提交 $left 个标签"
            else -> null
        }
    }

    val restriction: String? get() {
        val quota = status ?: return null
        if (!quota.can_submit) return quota.block_reason.ifBlank { "当前账号暂时无法提交" }
        return when (draft.mode) {
            CorrectionMode.ADD -> tagLimitError(proposed.size)
            CorrectionMode.REPORT -> if (quota.report_left == 0) "近 24 小时的举报次数已用完" else null
            CorrectionMode.RENAME -> when {
                !privileged && quota.title_left == 0 -> "近 24 小时的重命名申请次数已用完"
                !privileged && quota.title_pending_limit != null && quota.title_pending != null &&
                    quota.title_pending >= quota.title_pending_limit -> "待审申请已达上限，请等待审核"
                draft.title.length > TITLE_LENGTH -> "标题最多 $TITLE_LENGTH 个字符"
                else -> null
            }
        }
    }

    fun request(): Correction? {
        if (submitting || status == null || restriction != null) return null
        return when (draft.mode) {
            CorrectionMode.ADD -> proposed.takeIf { detail.can_tag_edit && it.isNotEmpty() }?.let { Correction.Add(it) }
            CorrectionMode.REPORT -> {
                val tag = draft.reportTag?.takeIf { it in detail.tags && it.isNotBlank() } ?: return null
                Correction.Report(tag, draft.reportReason, draft.note.trim().take(REPORT_NOTE_LENGTH))
            }
            CorrectionMode.RENAME -> {
                val title = draft.title.trim()
                if (title.isEmpty() || title == detail.title.trim()) return null
                Correction.Rename(title, draft.reason.trim().take(TITLE_REASON_LENGTH))
            }
        }
    }
}
