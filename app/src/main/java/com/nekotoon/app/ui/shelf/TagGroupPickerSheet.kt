package com.nekotoon.app.ui.shelf

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.nekotoon.app.data.db.FavoriteTagGroupEntity
import com.nekotoon.app.data.repo.UNGROUPED_GROUP_NAME
import com.nekotoon.app.ui.common.GroupCard
import com.nekotoon.app.ui.common.GroupNameDialog
import com.nekotoon.app.ui.common.GroupScroll
import com.nekotoon.app.ui.common.GroupSelectRow
import com.nekotoon.app.ui.common.GroupSheetActions
import com.nekotoon.app.ui.common.GroupSheetBody
import com.nekotoon.app.ui.common.GroupSheetDivider
import com.nekotoon.app.ui.common.GroupSheetHint
import com.nekotoon.app.ui.common.GroupSheetTitle
import com.nekotoon.app.ui.common.ImmersiveDialogWindow
import com.nekotoon.app.ui.common.NewGroupRow

/**
 * 把标签移进分组，**单选** —— 标签只属于一个抽屉（多选会让同一个标签在多个抽屉里重复）。
 *
 * 书架长按单颗标签 / 详情页选择态确认后整批归组，两处共用这一个弹层。
 * 可以直接选「未分组」，也可以当场新建一个分组；新建的那一个在保存时与归属一起落库。
 *
 * @param initialGroupId 打开时预选的分组；批量归组时由调用方算「是否所有标签同组」
 * @param hint 副标题：单颗标签写名字，批量写「选中的 N 个标签会一起进这个分组」
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TagGroupPickerSheet(
    title: String,
    hint: String,
    initialGroupId: Long?,
    groups: List<FavoriteTagGroupEntity>,
    ungroupedCount: Int,
    countOf: (Long) -> Int,
    onDismiss: () -> Unit,
    onConfirm: (groupId: Long?, newGroupName: String?) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedId by remember(initialGroupId) { mutableStateOf(initialGroupId) }
    var pendingName by remember { mutableStateOf<String?>(null) }
    var naming by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        // 阅读器里开弹层时系统栏是藏着的，弹层有自己的 window，得再藏一次
        ImmersiveDialogWindow()
        Column(Modifier.fillMaxWidth()) {
            GroupSheetTitle(title)
            GroupSheetDivider()

            GroupSheetBody {
                GroupSheetHint(hint)

                GroupScroll {
                    GroupCard {
                        GroupSelectRow(
                            label = UNGROUPED_GROUP_NAME,
                            count = ungroupedCount,
                            selected = pendingName == null && selectedId == null,
                            onClick = {
                                selectedId = null
                                pendingName = null
                            },
                        )
                        groups.forEach { group ->
                            GroupSelectRow(
                                label = group.name,
                                count = countOf(group.id),
                                selected = pendingName == null && selectedId == group.id,
                                onClick = {
                                    selectedId = group.id
                                    pendingName = null
                                },
                            )
                        }
                        pendingName?.let { name ->
                            GroupSelectRow(
                                label = name,
                                count = 0,
                                selected = true,
                                onClick = {
                                    pendingName = null
                                    selectedId = null
                                },
                            )
                        }
                        NewGroupRow(draftName = null) { naming = true }
                    }
                }
            }

            GroupSheetDivider()
            GroupSheetActions(
                onCancel = onDismiss,
                onConfirm = {
                    onConfirm(
                        // 待新建时不传已有分组 id，让调用方先建组再归属
                        selectedId.takeIf { pendingName == null },
                        pendingName,
                    )
                },
            )
        }
    }

    if (naming) {
        GroupNameDialog(
            title = "新建分组",
            existing = groups.map { it.name } + listOfNotNull(pendingName),
            onConfirm = { name ->
                pendingName = name
                selectedId = null
                naming = false
            },
            onDismiss = { naming = false },
        )
    }
}
