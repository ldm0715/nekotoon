package com.wnacgreader.app.ui.reader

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
