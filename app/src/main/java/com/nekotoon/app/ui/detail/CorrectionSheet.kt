package com.nekotoon.app.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nekotoon.app.data.repo.ReportReason
import com.nekotoon.app.ui.common.CapsuleSegmentedButton
import com.nekotoon.app.ui.common.GroupSheetHint
import com.nekotoon.app.ui.common.LocalWorkMode
import com.nekotoon.app.ui.common.PrimaryButton
import com.nekotoon.app.ui.common.SectionActionLink
import com.nekotoon.app.ui.common.SegmentOption
import com.nekotoon.app.ui.common.TonalButton
import com.nekotoon.app.ui.common.maskedTitle
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CorrectionSheet(controller: CorrectionController, allowRename: Boolean) {
    val current by controller.state.collectAsStateWithLifecycle()
    val state = current ?: return
    val draft = state.draft
    if (!allowRename && draft.mode == CorrectionMode.RENAME) {
        LaunchedEffect(state.submitting) { if (!state.submitting) controller.reset() }
        return
    }
    val sheet = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        confirmValueChange = { it != SheetValue.Hidden || controller.state.value?.submitting != true },
    )
    ModalBottomSheet(
        onDismissRequest = controller::reset,
        sheetState = sheet,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        val focus = LocalFocusManager.current
        Column(
            modifier = Modifier.fillMaxWidth().imePadding()
                .padding(horizontal = Spacing.lg).padding(bottom = Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (draft.mode == CorrectionMode.ADD) "添加标签" else "纠错与反馈",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = controller::reset, enabled = !state.submitting) {
                    Icon(Icons.Filled.Close, contentDescription = "关闭")
                }
            }
            if (draft.mode != CorrectionMode.ADD && allowRename && state.detail.tags.isNotEmpty()) {
                CapsuleSegmentedButton(
                    options = listOf(
                        SegmentOption("举报错误标签", CorrectionMode.REPORT),
                        SegmentOption("申请重命名", CorrectionMode.RENAME),
                    ),
                    selectedValue = draft.mode,
                    onOptionSelected = {
                        focus.clearFocus()
                        controller.edit(draft.copy(mode = it))
                    },
                    enabled = !state.submitting,
                )
            }
            key(draft.mode) {
                Column(
                    modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    CorrectionQuota(state, controller::refreshStatus)
                    when (draft.mode) {
                        CorrectionMode.ADD -> AddTagsForm(state, controller)
                        CorrectionMode.REPORT -> ReportTagForm(state, controller::edit)
                        CorrectionMode.RENAME -> RenameForm(state, controller::edit)
                    }
                }
            }
            state.success?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            }
            (state.error ?: state.restriction)?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }
            val report = draft.mode == CorrectionMode.REPORT
            PrimaryButton(
                onClick = {
                    focus.clearFocus()
                    controller.submit()
                },
                enabled = state.request() != null,
                modifier = Modifier.fillMaxWidth().heightIn(min = Sizes.TouchTarget),
                colors = if (report) ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ) else ButtonDefaults.buttonColors(),
            ) {
                Text(
                    when {
                        state.submitting -> "提交中…"
                        report -> "提交举报"
                        draft.mode == CorrectionMode.RENAME -> "提交重命名申请"
                        state.privileged -> "提交标签"
                        else -> "提交系统审核"
                    },
                )
            }
        }
    }
}

@Composable
private fun CorrectionQuota(state: CorrectionState, onRetry: () -> Unit) {
    val status = state.status
    if (state.statusError != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GroupSheetHint("额度加载失败，${state.statusError}", Modifier.weight(1f))
            SectionActionLink("重试", onClick = onRetry, emphasized = true)
        }
        return
    }
    if (status == null) {
        if (!state.submitting) GroupSheetHint("正在获取提交权限和额度…")
        return
    }
    fun count(label: String, value: Int?, limit: Int?) =
        value?.let { "$label $it" + (limit?.let { max -> "/$max" } ?: "") }
    val lines = when (state.draft.mode) {
        CorrectionMode.ADD -> if (state.privileged) {
            listOf("你有站务或投稿者权限，提交标签将直接生效")
        } else {
            listOfNotNull(
                count("近 24 小时剩余额度", status.tag_left, status.tag_limit),
                count("其中新标签剩余", status.new_tag_left, status.new_tag_limit),
            )
        }
        CorrectionMode.REPORT -> listOfNotNull(count("近 24 小时剩余举报次数", status.report_left, status.report_limit))
        CorrectionMode.RENAME -> listOfNotNull(
            count("近 24 小时剩余申请", status.title_left, status.title_limit),
            count("待审中", status.title_pending, status.title_pending_limit),
        )
    }
    if (lines.isNotEmpty()) GroupSheetHint(lines.joinToString("，"))
}

@Composable
private fun AddTagsForm(state: CorrectionState, controller: CorrectionController) {
    val draft = state.draft
    Row(
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = draft.input,
            onValueChange = { controller.edit(draft.copy(input = it)) },
            label = { Text("输入标签") },
            placeholder = { Text("用逗号或空格分隔") },
            modifier = Modifier.weight(1f),
            singleLine = true,
            enabled = !state.submitting,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { controller.addTags() }),
        )
        TonalButton(
            onClick = { controller.addTags() },
            enabled = draft.input.isNotBlank() && !state.submitting,
        ) { Text("加入") }
    }
    if (draft.selected.isNotEmpty()) {
        TagChoices(
            labels = draft.selected,
            enabled = !state.submitting,
            selected = { true },
            onClick = { controller.edit(draft.copy(selected = draft.selected - it)) },
            action = TagAction.REMOVE,
        )
    }
    val used = (state.detail.tags + draft.selected).mapTo(mutableSetOf()) { it.lowercase() }
    val suggestions = state.suggestions.filterNot { it.lowercase() in used }
    if (suggestions.isNotEmpty()) {
        GroupSheetHint(if (draft.keyword.isBlank()) "热门标签" else "相关标签")
        TagChoices(suggestions, !state.submitting, action = TagAction.ADD, onClick = controller::addTags)
    }
    val limit = state.maxTags?.let { "，单次最多 $it 个" }.orEmpty()
    val review = if (state.privileged) "" else "提交后将进入系统审核。"
    GroupSheetHint("支持中英文逗号或空格分隔多个标签$limit。${review}请勿填写评价或广告。")
}

@Composable
private fun ReportTagForm(state: CorrectionState, edit: (CorrectionDraft) -> Unit) {
    val draft = state.draft
    Text("选择不符的标签", style = MaterialTheme.typography.titleSmall)
    TagChoices(
        state.detail.tags, !state.submitting,
        selected = { draft.reportTag == it },
        onClick = { edit(draft.copy(reportTag = it)) },
    )
    Text("举报理由", style = MaterialTheme.typography.titleSmall)
    val reasons = mapOf(
        "与内容不符" to ReportReason.MISMATCH,
        "广告或垃圾标签" to ReportReason.AD,
        "恶意乱贴" to ReportReason.MALICIOUS,
    )
    TagChoices(
        reasons.keys.toList(), !state.submitting,
        selected = { draft.reportReason == reasons[it] },
        onClick = { edit(draft.copy(reportReason = reasons.getValue(it))) },
    )
    CorrectionField("补充说明（选填）", draft.note, REPORT_NOTE_LENGTH, !state.submitting) {
        edit(draft.copy(note = it))
    }
}

@Composable
private fun RenameForm(state: CorrectionState, edit: (CorrectionDraft) -> Unit) {
    val draft = state.draft
    GroupSheetHint("当前标题")
    Text(
        maskedTitle(state.detail.title, state.detail.id, LocalWorkMode.current),
        style = MaterialTheme.typography.bodyLarge,
    )
    CorrectionField("建议新标题", draft.title, TITLE_LENGTH, !state.submitting, minLines = 2) {
        edit(draft.copy(title = it))
    }
    CorrectionField(
        "申请理由（选填）", draft.reason, TITLE_REASON_LENGTH, !state.submitting,
        placeholder = "例如修正作者名、补充汉化组或移除乱码",
    ) {
        edit(draft.copy(reason = it))
    }
    GroupSheetHint("请填写修改后的完整标题。重命名申请将由管理员人工审核。")
}

@Composable
private fun CorrectionField(
    label: String,
    value: String,
    limit: Int,
    enabled: Boolean,
    minLines: Int = 1,
    placeholder: String? = null,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { if (it.length <= limit || it.length < value.length) onChange(it) },
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        supportingText = { Text("${value.length}/$limit") },
        enabled = enabled,
        minLines = minLines,
        maxLines = 5,
        modifier = Modifier.fillMaxWidth(),
    )
}

private enum class TagAction { ADD, REMOVE, SELECT }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagChoices(
    labels: List<String>,
    enabled: Boolean,
    selected: (String) -> Boolean = { false },
    action: TagAction = TagAction.SELECT,
    onClick: (String) -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        labels.forEach { label ->
            FilterChip(
                selected = selected(label),
                onClick = { onClick(label) },
                enabled = enabled,
                label = { Text(label) },
                leadingIcon = if (action == TagAction.ADD) {
                    { Icon(Icons.Filled.Add, "加入", Modifier.size(Sizes.IconInline)) }
                } else null,
                trailingIcon = if (action == TagAction.REMOVE) {
                    { Icon(Icons.Filled.Close, "移除", Modifier.size(Sizes.IconInline)) }
                } else null,
            )
        }
    }
}
