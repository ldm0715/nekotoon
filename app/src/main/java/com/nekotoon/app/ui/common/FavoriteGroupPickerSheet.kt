package com.nekotoon.app.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import com.nekotoon.app.data.repo.FavoriteGroupItem
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Spacing

/**
 * 弹层这次是为什么开的。决定标题与说明句。
 */
sealed interface GroupPickerIntent {
    data class Single(val favorited: Boolean) : GroupPickerIntent
    data class BatchFavorite(val count: Int) : GroupPickerIntent
    data class BatchGroup(val count: Int) : GroupPickerIntent

    val title: String
        get() = when (this) {
            is Single, is BatchGroup -> "加入分组"
            is BatchFavorite -> "加入收藏"
        }

    val hint: String
        get() = when (this) {
            is Single -> if (favorited) "不勾即「未分组」" else "勾选分组将同时收藏"
            is BatchFavorite -> "为这 $count 本追加分组（可选）"
            is BatchGroup -> "为这 $count 本追加分组"
        }

    fun hintFor(singleChoice: Boolean): String = if (!singleChoice) hint else when (this) {
        is Single -> if (favorited) "官方书架每本仅归属一个分类，不选即未分组" else "选择一个分类并加入官方收藏"
        is BatchFavorite -> "将这 $count 本加入官方收藏并归入所选分类（可选）"
        is BatchGroup -> "将这 $count 本移动到所选分类（不选即移回未分组）"
    }
}

/**
 * 长按作品 / 书架多选后的分组选择居中弹窗（支持多选/单选、搜索与就地新建分组）。
 * 采用居中可滚弹窗代替底部抽屉，分组数量多时视野更大、上下定位更稳。
 */
@Composable
fun FavoriteGroupPickerSheet(
    groups: List<FavoriteGroupItem>,
    checked: Set<Long>,
    intent: GroupPickerIntent,
    singleChoice: Boolean = false,
    defaultGroupId: Long? = null,
    lastPickedGroupId: Long? = null,
    onDismiss: () -> Unit,
    onConfirm: (ids: Set<Long>, newNames: List<String>) -> Unit,
) {
    val validDefaultId = remember(groups, defaultGroupId) {
        defaultGroupId?.takeIf { id -> id > 0L && groups.any { it.id == id } }
    }
    val validLastId = remember(groups, lastPickedGroupId) {
        lastPickedGroupId?.takeIf { id -> id > 0L && groups.any { it.id == id } }
    }
    val preferredId = validLastId ?: validDefaultId
    val userGroups = remember(groups, validLastId, validDefaultId) {
        val list = groups.filter { it.id != null }
        if (validLastId == null && validDefaultId == null) {
            list
        } else {
            list.sortedBy {
                when (it.id) {
                    validLastId -> 0
                    validDefaultId -> 1
                    else -> 2
                }
            }
        }
    }

    val initialChecked = remember(checked, singleChoice, intent, preferredId) {
        val base = if (
            checked.isEmpty() &&
            preferredId != null &&
            intent is GroupPickerIntent.Single &&
            !intent.favorited
        ) {
            setOf(preferredId)
        } else {
            checked
        }
        if (singleChoice) base.take(1).toSet() else base
    }

    var checkedIds by remember(initialChecked) { mutableStateOf(initialChecked) }
    var pending by remember { mutableStateOf<List<String>>(emptyList()) }
    var draft by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var naming by remember { mutableStateOf(false) }

    val visible = if (query.isBlank()) {
        userGroups
    } else {
        userGroups.filter { it.name.contains(query.trim(), ignoreCase = true) }
    }

    val existingNames = userGroups.map { it.name } + pending
    val listMaxHeight = (LocalConfiguration.current.screenHeightDp * 0.44f).dp

    AppDialog(
        onDismissRequest = onDismiss,
        title = intent.title,
        confirmText = "保存",
        onConfirm = { onConfirm(checkedIds, pending) },
        dismissText = "取消",
        onDismiss = onDismiss,
    ) {
        ImmersiveDialogWindow()
        Text(
            text = intent.hintFor(singleChoice),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (userGroups.size >= GROUP_SEARCH_THRESHOLD) {
            Spacer(Modifier.height(Spacing.md))
            GroupSearchField(
                query = query,
                onQueryChange = { query = it },
                show = true,
            )
        }

        Spacer(Modifier.height(Spacing.md))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = AppShapes.Card,
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = listMaxHeight)
                    .verticalScroll(rememberScrollState()),
            ) {
                var hasRows = false
                visible.forEach { item ->
                    if (hasRows) GroupRowDivider()
                    hasRows = true
                    val isLast = validLastId != null && item.id == validLastId
                    val isDefault = validDefaultId != null && item.id == validDefaultId
                    val badgeText = when {
                        isLast && isDefault -> "上次 · 默认"
                        isLast -> "上次"
                        isDefault -> "默认"
                        else -> null
                    }
                    GroupPickRow(
                        label = item.name,
                        checked = item.id in checkedIds,
                        onClick = {
                            val id = item.id!!
                            if (singleChoice) {
                                pending = emptyList()
                                checkedIds = if (id in checkedIds) emptySet() else setOf(id)
                            } else {
                                checkedIds = if (id in checkedIds) {
                                    checkedIds - id
                                } else {
                                    checkedIds + id
                                }
                            }
                        },
                        trailing = badgeText?.let { tag ->
                            {
                                Text(
                                    text = tag,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        },
                    )
                }

                pending.forEach { name ->
                    if (hasRows) GroupRowDivider()
                    hasRows = true
                    GroupPickRow(
                        label = name,
                        checked = true,
                        onClick = { pending = pending - name },
                        trailing = {
                            Text(
                                text = "待新建",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                    )
                }

                if (hasRows) GroupRowDivider()
                NewGroupRow(
                    draftName = query.takeIf { it.isNotBlank() },
                ) {
                    draft = query.trim()
                    naming = true
                }
            }
        }

        if (query.isNotBlank() && visible.isEmpty() && pending.isEmpty()) {
            Text(
                text = "没有匹配的分组",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Spacing.sm),
            )
        }
    }

    if (naming) {
        GroupNameDialog(
            title = "新建分组",
            existing = existingNames,
            initial = draft,
            onConfirm = { name ->
                if (singleChoice) {
                    checkedIds = emptySet()
                    pending = listOf(name)
                } else {
                    pending = pending + name
                }
                naming = false
                draft = ""
                query = ""
            },
            onDismiss = { naming = false },
        )
    }
}
