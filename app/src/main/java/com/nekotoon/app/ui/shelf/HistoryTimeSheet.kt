package com.nekotoon.app.ui.shelf

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.nekotoon.app.data.db.ShelfRow
import com.nekotoon.app.ui.common.GroupCard
import com.nekotoon.app.ui.common.GroupScroll
import com.nekotoon.app.ui.common.GroupSelectRow
import com.nekotoon.app.ui.common.GroupSheetBody
import com.nekotoon.app.ui.common.GroupSheetDivider
import com.nekotoon.app.ui.common.GroupSheetHint
import com.nekotoon.app.ui.common.GroupSheetTitle
import java.time.ZoneId

/**
 * 「浏览记录」时间分档的选取弹层。
 *
 * 交互和「收藏分组」那个弹层**完全同构**（点一行 = 选中并关闭、行尾一枚对勾、
 * 点完就关没有保存键），零件也是同一套（`GroupSheetTitle` / `GroupCard` /
 * `GroupSelectRow`）。同一条工具条上并列的两枚取值 chip 点开之后必须是同一副长相 ——
 * 一个走卡片行、一个走设置页那种单选圈的话，用户会以为它们不是同一类控件。
 *
 * ## 每一档后面那个数字
 *
 * 它是这一档**会有多少条**，好让用户点之前就知道该往哪一档找。
 * `GroupSelectRow` 本来就带这个槽位（分组那边是作品数），这里不是硬凑。
 *
 * ⚠️ 数字**冻结在弹层打开那一刻**，不跟着组合每帧重算 —— 算它要把整个列表过五遍，
 * 而 `System.currentTimeMillis()` 每帧都在变，当 key 用就是每帧重算一次。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HistoryTimeSheet(
    /** **未经任何筛选的**浏览记录。传筛过的那份，数字和列表就对不上了。 */
    rows: List<ShelfRow>,
    selected: HistoryTimeFilter,
    onSelect: (HistoryTimeFilter) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    val counts = remember(rows) {
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        HistoryTimeFilter.entries.associateWith {
            filterHistoryByTime(rows, it, now, zone).size
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(Modifier.fillMaxWidth()) {
            GroupSheetTitle("时间范围")
            GroupSheetDivider()

            GroupSheetBody {
                // ⚠️ 说的是「最后一次读」而不是「第一次打开」—— 这一档筛的正是读过的，
                // 而「我上周看的那本」和「我上周打开过的那本」在用户那儿是两回事。
                GroupSheetHint("按「最后一次读」的时间算。")

                GroupScroll {
                    GroupCard {
                        HistoryTimeFilter.entries.forEach { time ->
                            GroupSelectRow(
                                label = time.label,
                                count = counts.getValue(time),
                                selected = time == selected,
                                onClick = {
                                    onSelect(time)
                                    onDismiss()
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
