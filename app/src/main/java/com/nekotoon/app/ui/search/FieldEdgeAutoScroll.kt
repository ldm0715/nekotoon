package com.nekotoon.app.ui.search

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.text.TextLayoutResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** 输入框最后一次报给 VM 的值，用来区分「VM 的回声」与「外部改写」。 */
internal class TextEcho(var value: String)

/**
 * 单行输入框：拖光标手柄到可视区左右边缘时，内容跟着往那一侧滚。
 *
 * foundation 1.13.0-alpha01 拖手柄时会把光标钳在可视区内，但不会自己滚
 * （`SelectionContainer` 有 `isSelectionAutoScrollEnabled`，输入框没有）。
 *
 * 这里只负责滚，**不改光标**：滚开一截之后，库在下一次手指移动时按新的可视区
 * 重新钳位，光标就落到新露出来的字上，于是接着滚。手指一抬，库不再钳位，
 * 光标离开边缘，滚动自然停住 —— 不需要知道手柄有没有被按着（它在独立的 Popup 窗口里）。
 */
@Composable
internal fun FieldEdgeAutoScroll(
    state: TextFieldState,
    scroll: ScrollState,
    layout: () -> TextLayoutResult?,
) {
    LaunchedEffect(state, scroll) {
        snapshotFlow { state.selection }.collectLatest {
            while (true) {
                val sel = state.selection
                if (!sel.collapsed) return@collectLatest
                val result = layout() ?: return@collectLatest
                if (sel.start > result.layoutInput.text.length) return@collectLatest
                val dir = edgeDirection(
                    cursorX = result.getCursorRect(sel.start).left,
                    scrollX = scroll.value,
                    viewport = scroll.viewportSize,
                    maxScroll = scroll.maxValue,
                )
                if (dir == 0) return@collectLatest
                scroll.scrollBy(dir * EDGE_STEP_PX)
                delay(EDGE_FRAME_MS)
            }
        }
    }
}

/**
 * 光标在可视区哪一侧的边缘：1 = 右、-1 = 左、0 = 不在边缘或那一侧已经滚到头。
 * 打字时光标贴着右缘，但内容已在末尾（滚到头），所以返回 0，不会误滚。
 */
internal fun edgeDirection(cursorX: Float, scrollX: Int, viewport: Int, maxScroll: Int): Int {
    if (viewport <= 0 || maxScroll <= 0) return 0
    return when {
        cursorX >= scrollX + viewport - EDGE_ZONE_PX && scrollX < maxScroll -> 1
        cursorX <= scrollX + EDGE_ZONE_PX && scrollX > 0 -> -1
        else -> 0
    }
}

/** 边缘判定区宽度与每帧步长（像素）。判定区约一个字宽：库钳位后的光标落在最外侧那个字上。 */
private const val EDGE_ZONE_PX = 24f
private const val EDGE_STEP_PX = 12f
private const val EDGE_FRAME_MS = 16L

/** 输入框最近一次布局结果的取值入口（`onTextLayout` 给的那个 lambda）。 */
internal class FieldLayoutRef {
    var get: (() -> TextLayoutResult?)? = null
}
