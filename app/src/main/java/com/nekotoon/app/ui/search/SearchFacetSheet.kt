package com.nekotoon.app.ui.search

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.nekotoon.app.data.api.dto.SearchSort
import com.nekotoon.app.ui.common.GroupCard
import com.nekotoon.app.ui.common.GroupScroll
import com.nekotoon.app.ui.common.GroupSelectRow
import com.nekotoon.app.ui.common.GroupSheetBody
import com.nekotoon.app.ui.common.GroupSheetDivider
import com.nekotoon.app.ui.common.GroupSheetEmpty
import com.nekotoon.app.ui.common.GroupSheetHint
import com.nekotoon.app.ui.common.GroupSheetTitle

/**
 * 列表页（搜索 / 投稿者）的两个筛选维度。取值是站点原字符串（`同人誌` / `漢化`…），
 * 不在这里枚举。
 */
enum class FacetKind(val title: String) {
    TYPE("类型"),
    VARIANT("语言"),
}

/**
 * 某一维的取值弹层 —— 点即生效并关闭，**没有保存键**。
 *
 * 长相与 `RankingBoardSheet` / `CategoryPickerSheet` 同一副（标题 + 分割线 +
 * 行尾对勾）。两个维度各开各的，所以这里一次只收一维的选项；
 * 另一维已选的值由调用方在算选项时就乘进去（见 `searchFacets` / `serverSearchFacets`）。
 *
 * ⚠️ 选项区必须走 [GroupScroll]：本 App 的 `ModalBottomSheet` 给内容的是
 * **无限高约束**，直接摊一个 `LazyColumn` 或者不带 `heightIn` 的 `verticalScroll` 会崩。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchFacetSheet(
    kind: FacetKind,
    group: FacetGroup,
    selected: String?,
    loaded: Int? = null,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
    emptyHint: String = "已加载的结果里还没有可选的取值",
    hint: String? = loaded?.let { "条数只统计已加载的 $it 条结果。" },
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(Modifier.fillMaxWidth()) {
            GroupSheetTitle("选择${kind.title}")
            GroupSheetDivider()

            GroupSheetBody {
                GroupScroll {
                    GroupCard {
                        GroupSelectRow(
                            label = "全部",
                            count = group.total,
                            selected = selected == null,
                            onClick = { onSelect(null) },
                        )
                        group.options.forEach { option ->
                            GroupSelectRow(
                                label = option.label,
                                count = option.count,
                                selected = option.label == selected,
                                onClick = { onSelect(option.label) },
                            )
                        }
                    }
                }

                if (group.options.isEmpty()) {
                    GroupSheetEmpty(emptyHint)
                }

                if (hint != null) {
                    GroupSheetHint(hint)
                }
            }
        }
    }
}

/** 搜索时间范围选择弹层（对应服务端 `sort` 参数），点即生效并关闭。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchSortSheet(
    selected: SearchSort,
    onSelect: (SearchSort) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(Modifier.fillMaxWidth()) {
            GroupSheetTitle("选择时间")
            GroupSheetDivider()

            GroupSheetBody {
                GroupCard {
                    SearchSort.entries.forEach { sort ->
                        GroupSelectRow(
                            label = sort.label,
                            selected = sort == selected,
                            onClick = { onSelect(sort) },
                        )
                    }
                }

                GroupSheetHint("全部按最新排序；今日、本周、本月、今年按该时段热度排序。")
            }
        }
    }
}
