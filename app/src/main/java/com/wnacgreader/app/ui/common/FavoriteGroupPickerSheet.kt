package com.wnacgreader.app.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.wnacgreader.app.data.repo.FavoriteGroupItem

/**
 * 长按作品后的分组选择弹层：**多选**，一本书可以同时进多个分组。
 *
 * 书架、详情页、阅读器三处共用（同 `FavoriteToggle` 放在 `ui/common` 的理由 ——
 * 同一件事在不同页面表现成两样，用户就该怀疑它们是不是同一件事了）。
 *
 * ```
 * ┌────────────────────────────────────┐
 * │ 加入分组                            │
 * ├────────────────────────────────────┤
 * │ 「默认」= 全部收藏，这本已经在里面。  │
 * │ ╭────────────────────────────────╮ │
 * │ │ ☑ 本子                          │ │
 * │ │ ────────────────────────────── │ │
 * │ │ ☐ 同人志                        │ │
 * │ │ ────────────────────────────── │ │
 * │ │ ＋ 新建分组                     │ │
 * │ ╰────────────────────────────────╯ │
 * ├────────────────────────────────────┤
 * │      [ 取消 ]      [ 保存 ]         │
 * └────────────────────────────────────┘
 * ```
 *
 * ## 为什么是行，不是胶囊
 *
 * 这里要在 N 个分组里挑几个。胶囊视觉高只有 32dp、相邻又近，点歪一个就加错分组，
 * 而且**看不出来**（分组名往往只差一两个字）；长短不一的名字铺下来还会参差不齐。
 * 整行 52dp 高、通栏宽，两个问题一起消失。
 *
 * ## 「默认」只是一行说明，不是一个可勾的行
 *
 * 它是虚拟分组（= 全部收藏），勾不动也不该被勾。摆成勾选行会在一排可勾的选项里
 * 混一个点不下去的，而且它的「选中」含义和别的分组根本不同。所以拆成一句说明，
 * 卡片里就是纯粹的可选分组。
 *
 * 勾选非空时 `setGroups` 会顺手把这本一起收藏（不变式：在分组里 ⇒ 一定在收藏里），
 * 所以未收藏的作品勾一个分组再保存，等于同时完成收藏 —— 说明文字照实写。
 *
 * ## 保存才落库
 *
 * 「＋新建分组」建的是**待落库**的名字：新行立刻出现，点「保存」时才和勾选
 * **同一个事务**一起写（见 `LibraryDao.setGroups`）。所以点「取消」不会留下半个空分组。
 *
 * ## ⚠️ 这里不渲染任何作品标题
 *
 * 长按的那张卡片就在眼前，标题是冗余的。顺带也让 `WorkSafeGuardTest`
 * （源码扫描，禁止直接渲染 `*.title`）不会因为这个新文件变红。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavoriteGroupPickerSheet(
    groups: List<FavoriteGroupItem>,
    checked: Set<Long>,
    favorited: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (ids: Set<Long>, newNames: List<String>) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    // 「默认」那一行是合成的，不参与多选（见 KDoc）
    val userGroups = remember(groups) { groups.filter { it.id != null } }

    var checkedIds by remember(checked) { mutableStateOf(checked) }
    var pending by remember { mutableStateOf<List<String>>(emptyList()) }
    var draft by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var naming by remember { mutableStateOf(false) }

    val visible = if (query.isBlank()) {
        userGroups
    } else {
        userGroups.filter { it.name.contains(query.trim(), ignoreCase = true) }
    }

    // 查重按**全量**算，不是按筛出来的那批 —— 否则搜着「本子」建一个屏上看不见的重名分组。
    val existingNames = userGroups.map { it.name } + pending

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth()) {
            GroupSheetTitle("加入分组")
            GroupSheetDivider()

            GroupSheetBody {
                GroupSheetHint(
                    if (favorited) {
                        "「默认」= 全部收藏，这本已经在里面。"
                    } else {
                        "「默认」= 全部收藏。勾选任意分组后，这本会一并收藏。"
                    },
                )

                GroupSearchField(
                    query = query,
                    onQueryChange = { query = it },
                    show = userGroups.size >= GROUP_SEARCH_THRESHOLD,
                )

                GroupScroll {
                    GroupCard {
                        visible.forEach { item ->
                            GroupPickRow(
                                label = item.name,
                                checked = item.id in checkedIds,
                                onClick = {
                                    checkedIds = if (item.id in checkedIds) {
                                        checkedIds - item.id!!
                                    } else {
                                        checkedIds + item.id!!
                                    }
                                },
                                showDivider = true,
                            )
                        }

                        pending.forEach { name ->
                            GroupPickRow(
                                // 刚打的名字一律先勾上 —— 用户打了它就是想加进去
                                label = name,
                                checked = true,
                                onClick = { pending = pending - name },
                                showDivider = true,
                                trailing = {
                                    Text(
                                        text = "待新建",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                },
                            )
                        }

                        NewGroupRow(
                            draftName = query.takeIf { it.isNotBlank() },
                            showDivider = false,
                        ) {
                            draft = query.trim()
                            naming = true
                        }
                    }

                    if (query.isNotBlank() && visible.isEmpty() && pending.isEmpty()) {
                        GroupSheetEmpty("没有匹配的分组")
                    }
                }
            }

            GroupSheetDivider()
            GroupSheetActions(
                onCancel = onDismiss,
                onConfirm = { onConfirm(checkedIds, pending) },
            )
        }
    }

    if (naming) {
        GroupNameDialog(
            title = "新建分组",
            existing = existingNames,
            initial = draft,
            onConfirm = { name ->
                pending = pending + name
                naming = false
                draft = ""
                query = ""
            },
            onDismiss = { naming = false },
        )
    }
}
