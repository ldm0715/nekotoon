package com.nekotoon.app.ui.reader

import com.nekotoon.app.data.prefs.ReaderMode
import com.nekotoon.app.ui.theme.WindowWidth

/**
 * 双页模式的「跨页」编号 ↔ 页下标换算。
 *
 * ## 配对规则：首屏独占
 *
 * ```
 * spread 0  →  [页 0]          第 1 页单独一屏（当封面用）
 * spread 1  →  [页 1, 页 2]
 * spread 2  →  [页 3, 页 4]
 * ...
 * ```
 *
 * 这是漫画阅读器的通行做法：绝大多数单行本的第 1 页是封面，和后面任何一页
 * 并排都是错的；从第 2 页起才两两成对，跨页图（内页的横向大图）也才对得上。
 *
 * ## 为什么页索引是唯一事实来源
 *
 * 三种模式共用同一个 `ReaderViewModel.pageIndex`（**页下标**，不是跨页号）。
 * 跨页号只是显示层的临时换算，翻页时一律用 [firstPageOfSpread] 回报左半页的页下标。
 * 这样从双页切到单页时落在左半页上，而不是跳到别的屏。
 *
 * 全是纯函数，边界在 `PageSpreadTest` 里钉着。
 */

/**
 * 一屏最多两页，且首屏独占，所以 n 页需要 `1 + n / 2` 屏。
 *
 * n=1→1、n=2→2（`[0] [1]`）、n=4→3（`[0] [1,2] [3]`）、n=5→3（`[0] [1,2] [3,4]`）。
 */
fun spreadCount(pageCount: Int): Int = if (pageCount <= 0) 0 else 1 + pageCount / 2

/** 页下标 → 它所在的跨页号。[firstPageOfSpread] 的逆。 */
fun spreadOf(pageIndex: Int): Int = if (pageIndex <= 0) 0 else (pageIndex + 1) / 2

/**
 * 跨页号 → 左半页的页下标。
 *
 * ⚠️ 这个值同时是「回报给 `pageIndex` 的当前页」—— 所以单页模式下
 * 从双页切过来时，落点就是用户刚才在看的左边那一页。
 */
fun firstPageOfSpread(spread: Int): Int = if (spread <= 0) 0 else 2 * spread - 1

/**
 * 跨页号 → 右半页的页下标；**首屏没有右半页**，页数不够时也返回 null。
 *
 * 返回 null 时调用方应放一个等宽 `Spacer`，让单页保持半宽左对齐 ——
 * 和左右成对的版面一致，翻页时图像不会突然变大变小。
 */
fun secondPageOfSpread(spread: Int, pageCount: Int): Int? {
    if (spread <= 0) return null
    val right = 2 * spread
    return right.takeIf { it < pageCount }
}

/**
 * 本次阅读**实际**用哪种排版。
 *
 * 用户的 [ReaderMode] 是**意图**（落盘、设置弹层里显示、不因窗口变化而变）；
 * 这里是渲染层的派生值：
 * - 宽屏（[WindowWidth.EXPANDED]）下「单页」自动变对开 —— 一屏一页在 840dp+ 上左右
 *   各留一大片黑，而对开后每页仍有 ≥420dp，正是纸书对开的比例；
 * - 其余档位原样返回 —— **窄屏逐像素不变**；
 * - [ReaderMode.VERTICAL] 永不参与，上下滚动没有左右之分。
 *
 * ⚠️ **派生值不进 `ReaderUiState`**：它只由「意图 + 窗口宽」决定，存进 VM 就有了第二份
 * 真相，窗口一变就要同步，迟早对不上。`ReaderViewModel` 也**不读**它 —— 翻页与进度
 * 全靠 `onPageChanged` 回报的**页下标**，三个 reader 共用同一套，与模式无关。
 *
 * 抽成纯函数是为了在 JVM 上钉边界（`PageSpreadTest`）。
 */
fun effectiveReaderMode(mode: ReaderMode, width: WindowWidth): ReaderMode =
    when {
        mode == ReaderMode.FIXED_SINGLE -> ReaderMode.SINGLE
        mode == ReaderMode.SINGLE && width == WindowWidth.EXPANDED -> ReaderMode.DOUBLE
        else -> mode
    }
