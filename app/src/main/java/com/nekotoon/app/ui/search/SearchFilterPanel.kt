package com.nekotoon.app.ui.search

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekotoon.app.data.api.dto.AiMod
import com.nekotoon.app.data.api.dto.CategoryNode
import com.nekotoon.app.data.api.dto.ContentBlocks
import com.nekotoon.app.data.api.dto.SearchSort
import com.nekotoon.app.data.repo.SearchTerms
import com.nekotoon.app.ui.common.AppTextButton
import com.nekotoon.app.ui.common.CapsuleSegmentedButton
import com.nekotoon.app.ui.common.FilterChipButton
import com.nekotoon.app.ui.common.FilterPicker
import com.nekotoon.app.ui.common.GroupSheetActions
import com.nekotoon.app.ui.common.GroupSheetHint
import com.nekotoon.app.ui.common.SegmentOption
import com.nekotoon.app.ui.settings.ContentBlockState
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.supportsTwoPanes

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SearchFilterPanel(
    applied: SearchCriteria,
    tree: List<CategoryNode>,
    loading: Boolean,
    counts: Map<String, Int>?,
    total: Int?,
    onRetry: () -> Unit,
    onApply: (SearchCriteria) -> Unit,
    onDismiss: () -> Unit,
    accountBlocks: ContentBlockState?,
    onManageBlocks: () -> Unit,
) {
    var showTerms by rememberSaveable { mutableStateOf(false) }
    var sort by rememberSaveable { mutableStateOf(applied.sort) }
    var type by rememberSaveable { mutableStateOf(applied.category.type) }
    var variant by rememberSaveable { mutableStateOf(applied.category.variant) }
    var ai by rememberSaveable { mutableStateOf(ArrayList(applied.ai)) }
    var uploaders by rememberSaveable { mutableStateOf(applied.terms.uploaders.joinToString("，")) }
    var tags by rememberSaveable { mutableStateOf(applied.terms.tags.joinToString("，")) }
    var excludedUploaders by rememberSaveable { mutableStateOf(ArrayList(applied.terms.excludedUploaders)) }
    var excludedTags by rememberSaveable { mutableStateOf(ArrayList(applied.terms.excludedTags)) }
    var uploaderInput by rememberSaveable { mutableStateOf("") }
    var tagInput by rememberSaveable { mutableStateOf("") }

    val rules = accountBlocks?.rules ?: ContentBlocks()
    val added = SearchTerms(
        uploaders = splitSearchTerms(uploaders),
        tags = splitSearchTerms(tags),
        excludedUploaders = excludedUploaders,
        excludedTags = excludedTags,
    ).withoutAccountBlocks(rules)
    // 点击应用时也接收输入框里还没按加号的最后一项。
    val terms = added.appendExclusions(uploaderInput, tagInput, rules)
    val draft = SearchCriteria(sort, SearchFilter(type, variant), ai.toSet(), terms)
    val conflict = terms.conflictMessage(rules)

    fun reset() {
        sort = SearchSort.NEW
        type = null
        variant = null
        ai = arrayListOf()
        uploaders = ""
        tags = ""
        excludedUploaders = arrayListOf()
        excludedTags = arrayListOf()
        uploaderInput = ""
        tagInput = ""
    }

    val wide = supportsTwoPanes
    FilterPicker(
        onDismissRequest = onDismiss,
        dialogWidth = if (wide) Sizes.ContentMaxWidth else Sizes.FilterDialogWidth,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        val focus = LocalFocusManager.current
        val generalContent: @Composable () -> Unit = {
            ChoiceGroup("排序") {
                SearchSort.entries.forEach { option ->
                    Choice(option.filterLabel, sort == option) { sort = option }
                }
            }
            ChoiceGroup("AI 版本（可多选）") {
                Choice("不限", ai.isEmpty()) { ai = arrayListOf() }
                AiMod.entries.forEach { mod ->
                    Choice(mod.label, mod in ai) {
                        ai = ArrayList(if (mod in ai) ai - mod else ai + mod)
                    }
                }
            }
            if (tree.isEmpty()) {
                if (loading) {
                    GroupSheetHint("正在加载类型和语言…")
                } else {
                    AppTextButton(onClick = onRetry) { Text("类型和语言加载失败，点击重试") }
                }
            } else {
                val validCounts = counts.takeIf { draft.sameFacetScope(applied) }
                val facets = serverSearchFacets(tree, validCounts, draft.category, total)
                FacetChoices("类型", facets.types, type) {
                    type = it
                    variant = coerceFilterForTree(tree, draft.category.copy(type = it), FacetKind.TYPE).variant
                }
                FacetChoices("语言", facets.variants, variant) {
                    variant = it
                    type = coerceFilterForTree(tree, draft.category.copy(variant = it), FacetKind.VARIANT).type
                }
            }
        }
        val termContent: @Composable () -> Unit = {
            GroupSheetHint("多项用逗号分隔。新增屏蔽仅限本次搜索，带锁的来自账号设置。")
            if (accountBlocks != null && accountBlocks.rules == null) {
                GroupSheetHint(if (accountBlocks.error == null) "正在读取账号屏蔽名单…" else "账号屏蔽名单读取失败")
            }
            TermGroup(
                title = "投稿者",
                includeHint = "完整昵称或用户 ID",
                excludeHint = "完整昵称或用户 ID",
                include = uploaders,
                onInclude = { uploaders = it },
                locked = rules.uploaders.map { it.displayName },
                temporary = added.excludedUploaders,
                onRemove = { excludedUploaders = ArrayList(excludedUploaders - it) },
                input = uploaderInput,
                onInput = { uploaderInput = it },
                onAdd = {
                    excludedUploaders = ArrayList(terms.excludedUploaders)
                    uploaderInput = ""
                },
            )
            TermGroup(
                title = "标签",
                includeHint = "同时包含这些完整标签",
                excludeHint = "完整标签名",
                include = tags,
                onInclude = { tags = it },
                locked = rules.tags,
                temporary = added.excludedTags,
                onRemove = { excludedTags = ArrayList(excludedTags - it) },
                input = tagInput,
                onInput = { tagInput = it },
                onAdd = {
                    excludedTags = ArrayList(terms.excludedTags)
                    tagInput = ""
                },
            )
            if (accountBlocks != null) {
                AppTextButton(onClick = onManageBlocks) {
                    Text("管理账号屏蔽", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        Column(
            Modifier.fillMaxWidth().heightIn(max = LocalConfiguration.current.screenHeightDp.dp * 0.85f),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("搜索筛选", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                AppTextButton(onClick = { reset() }) { Text("重置筛选") }
            }
            if (wide) {
                Row(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                    FilterColumn(Modifier.weight(1f), generalContent)
                    FilterColumn(Modifier.weight(1f), termContent)
                }
            } else {
                CapsuleSegmentedButton(
                    options = listOf(
                        SegmentOption(sectionLabel("常规", draft.generalCount), false),
                        SegmentOption(sectionLabel("投稿者与标签", draft.termCount), true),
                    ),
                    selectedValue = showTerms,
                    onOptionSelected = {
                        focus.clearFocus()
                        showTerms = it
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.xs),
                )
                key(showTerms) {
                    FilterColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                        content = if (showTerms) termContent else generalContent,
                    )
                }
            }
            if (conflict != null) {
                Text(
                    text = conflict,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = Spacing.lg),
                )
            }
            GroupSheetActions(
                onCancel = onDismiss,
                onConfirm = { onApply(draft) },
                confirmText = "应用",
                confirmEnabled = conflict == null,
            )
        }
    }
}

@Composable
private fun FilterColumn(modifier: Modifier, content: @Composable () -> Unit) {
    Column(
        modifier = modifier.verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) { content() }
}

private fun sectionLabel(label: String, count: Int) = if (count == 0) label else "$label ($count)"

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TermGroup(
    title: String,
    includeHint: String,
    excludeHint: String,
    include: String,
    onInclude: (String) -> Unit,
    locked: List<String>,
    temporary: List<String>,
    onRemove: (String) -> Unit,
    input: String,
    onInput: (String) -> Unit,
    onAdd: () -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        FilterSectionTitle(title)
        TermInput(
            title = title,
            value = include,
            onValueChange = onInclude,
            hint = includeHint,
        )
        if (locked.isNotEmpty() || temporary.isNotEmpty()) {
            Text(
                "已屏蔽",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Spacing.xs),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                locked.forEach { name ->
                    FilterChipButton(
                        label = name,
                        selected = false,
                        enabled = false,
                        onClick = {},
                        trailingIcon = {
                            Icon(
                                Icons.Outlined.Lock,
                                "账号屏蔽",
                                Modifier.size(Sizes.IconInline),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                    )
                }
                temporary.forEach { name ->
                    FilterChipButton(
                        label = name,
                        selected = true,
                        onClick = { onRemove(name) },
                        trailingIcon = { Icon(Icons.Filled.Close, "移除本次屏蔽", Modifier.size(Sizes.IconInline)) },
                    )
                }
            }
        }
        TermInput(
            title = title,
            value = input,
            onValueChange = onInput,
            hint = excludeHint,
            onAdd = onAdd,
        )
    }
}

/** 使用标准描边与浮动标签，缩小内边距并允许系统大字体撑高输入框。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TermInput(
    title: String,
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    onAdd: (() -> Unit)? = null,
) {
    val label = if (onAdd == null) "只看$title" else "临时屏蔽$title"
    val interaction = remember { MutableInteractionSource() }
    val typography = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    val addButton: (@Composable () -> Unit)? = onAdd?.let { add ->
        {
            IconButton(onClick = add, enabled = value.isNotBlank()) {
                Icon(Icons.Filled.Add, "添加屏蔽的$title", Modifier.size(Sizes.IconRow))
            }
        }
    }
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth().padding(top = Spacing.sm).heightIn(min = Sizes.TouchTarget),
        interactionSource = interaction,
        textStyle = typography.bodyMedium.copy(color = colors.onSurface),
        cursorBrush = SolidColor(colors.primary),
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = if (onAdd == null) ImeAction.Next else ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onAdd?.invoke() }),
        decorationBox = { editor ->
            OutlinedTextFieldDefaults.DecorationBox(
                value = value,
                innerTextField = editor,
                enabled = true,
                singleLine = true,
                visualTransformation = VisualTransformation.None,
                interactionSource = interaction,
                label = { Text(label, style = typography.bodySmall) },
                placeholder = { Text(hint, style = typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                trailingIcon = addButton,
                contentPadding = PaddingValues(horizontal = Spacing.md, vertical = Spacing.sm),
            )
        },
    )
}

@Composable
private fun FilterSectionTitle(title: String) {
    Text(title, style = MaterialTheme.typography.titleSmall)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChoiceGroup(title: String, choices: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        FilterSectionTitle(title)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) { choices() }
    }
}

@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChipButton(label = label, selected = selected, onClick = onClick, arrow = null)
}

@Composable
private fun FacetChoices(title: String, group: FacetGroup, selected: String?, onSelect: (String?) -> Unit) {
    ChoiceGroup(title) {
        Choice(sectionLabel("全部", group.total ?: 0), selected == null) { onSelect(null) }
        group.options.forEach { option ->
            val label = option.count?.let { "${option.label} ($it)" } ?: option.label
            Choice(label, option.label == selected) { onSelect(option.label) }
        }
    }
}
