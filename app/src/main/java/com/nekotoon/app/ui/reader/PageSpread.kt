package com.nekotoon.app.ui.reader

import com.nekotoon.app.data.prefs.ReaderMode
import com.nekotoon.app.ui.theme.WindowWidth
import kotlin.math.roundToInt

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
 * 缺少配对页时仍保持半宽，平板居中，手机沿阅读方向贴边。
 */
fun secondPageOfSpread(spread: Int, pageCount: Int): Int? {
    if (spread <= 0) return null
    val right = 2 * spread
    return right.takeIf { it < pageCount }
}

/** 长按居中单页的左右留白时不打开页图操作菜单。 */
internal fun spreadPageAt(
    fraction: Float,
    first: Int,
    second: Int?,
    rtl: Boolean,
    centerSingle: Boolean,
): Int? = when {
    centerSingle -> first.takeIf { fraction in 0.25f..0.75f }
    fraction < 0.5f -> if (rtl) second else first
    else -> if (rtl) first else second
}

/** 控件按屏定位，阅读进度仍然记录真实页下标。 */
internal class ReaderPageSteps(private val total: Int, private val double: Boolean) {
    private val last = ((if (double) spreadCount(total) else total) - 1).coerceAtLeast(0)

    fun fractionOf(page: Int): Float {
        val step = if (double) spreadOf(page) else page
        return step.coerceIn(0, last).toFloat() / last.coerceAtLeast(1)
    }

    fun pageAt(fraction: Float): Int {
        val step = (fraction.coerceIn(0f, 1f) * last).roundToInt()
        return if (double) firstPageOfSpread(step) else step
    }

    fun label(page: Int): String {
        if (!double) return "${page + 1} / $total"
        val spread = spreadOf(page)
        val first = firstPageOfSpread(spread)
        val second = secondPageOfSpread(spread, total)
        val range = if (second == null) "${first + 1}" else "${first + 1}–${second + 1}"
        return "$range / $total"
    }

    /** 预留最后一组完整页码的宽度，防止拖动时滑轨跟着页码伸缩。 */
    fun labelSample(): String = label(if (double && total > 2 && total % 2 == 0) total - 2 else total - 1)
}

internal fun verticalPageWidthDp(widthDp: Int, heightDp: Int, tablet: Boolean): Int =
    if (tablet) minOf(widthDp, heightDp) else widthDp

/**
 * 本次阅读**实际**用哪种排版。
 *
 * 用户的 [ReaderMode] 是**意图**（落盘、设置弹层里显示、不因窗口变化而变）；
 * 这里是渲染层的派生值：
 * - 宽屏下自动对开，竖持或方形平板仍然显示一页；
 * - 其余档位原样返回 —— **窄屏逐像素不变**；
 * - [ReaderMode.VERTICAL] 永不参与，上下滚动没有左右之分。
 *
 * ⚠️ **派生值不进 `ReaderUiState`**：它只由「意图 + 窗口宽」决定，存进 VM 就有了第二份
 * 真相，窗口一变就要同步，迟早对不上。`ReaderViewModel` 也**不读**它 —— 翻页与进度
 * 全靠 `onPageChanged` 回报的**页下标**，三个 reader 共用同一套，与模式无关。
 *
 * 抽成纯函数是为了在 JVM 上钉边界（`PageSpreadTest`）。
 */
fun effectiveReaderMode(mode: ReaderMode, width: WindowWidth, tabletPortrait: Boolean = false): ReaderMode =
    when {
        mode == ReaderMode.FIXED_SINGLE -> ReaderMode.SINGLE
        mode == ReaderMode.SINGLE && width == WindowWidth.EXPANDED && !tabletPortrait -> ReaderMode.DOUBLE
        else -> mode
    }
