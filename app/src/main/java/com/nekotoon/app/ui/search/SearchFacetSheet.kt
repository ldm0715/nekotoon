package com.nekotoon.app.ui.search

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.nekotoon.app.ui.common.sheetAlign
import com.nekotoon.app.ui.common.GroupCard
import com.nekotoon.app.ui.common.GroupScroll
import com.nekotoon.app.ui.common.GroupSelectRow
import com.nekotoon.app.ui.common.GroupSheetBody
import com.nekotoon.app.ui.common.GroupSheetDivider
import com.nekotoon.app.ui.common.GroupSheetEmpty
import com.nekotoon.app.ui.common.GroupSheetHint
import com.nekotoon.app.ui.common.GroupSheetTitle

/** 搜索页的两个筛选维度。取值是站点原字符串（`同人誌` / `漢化`…），不在这里枚举。 */
enum class FacetKind(val title: String) {
    TYPE("类型"),
    VARIANT("语言"),
}

/**
 * 某一维的取值弹层 —— 点即生效并关闭，**没有保存键**。
 *
 * 长相与 `RankingBoardSheet` / `CategoryPickerSheet` 同一副（标题 + 分割线 +
 * 行尾对勾）。两个维度各开各的，所以这里一次只收一维的选项；
 * 另一维已选的值由调用方在算选项时就乘进去（见 `searchFacets`）。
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
    loaded: Int,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.sheetAlign(),
        sheetState = sheetState,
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
                    GroupSheetEmpty("已加载的结果里还没有可选的取值")
                }

                // 服务端不支持筛选，这里是客户端对**已加载结果**的过滤 ——
                // 口径必须写给用户看，不然会以为条数是全站的。
                GroupSheetHint("条数只统计已加载的 $loaded 条结果。")
            }
        }
    }
}
