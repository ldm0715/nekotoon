package com.wnacgreader.app.ui.common

import androidx.compose.foundation.pager.PagerState
import com.wnacgreader.app.ui.theme.Motion
import kotlin.math.abs

/**
 * 切到 [page]。
 *
 * 唯一的目的是**把时长按跨过的页数算**（[Motion.tabSwitch]）：相邻 tab 240ms，
 * 跨 2 页以上 320ms 封顶。固定 240ms 跨 3 屏会让中间页糊成一片，看起来像在抖而不是在滑。
 *
 * ## 记录一条踩过的坑
 *
 * 曾经在这里按「目标页有没有组合好」分成横扫 / 淡入淡出两条路径 —— **那是错的**，
 * 而且建立在两个错误推断上：
 *
 * 1. 以为设备是 120Hz、帧预算 8.33ms，所以"常驻组合"的 9ms 中位帧会掉到 60fps。
 *    实测 `dumpsys display` 显示当前就是 **60Hz**，预算 16.67ms，9ms 完全在预算内。
 * 2. 于是推出了"跨页要少组合"的结论，绕了一大圈。
 *
 * 真正的瓶颈在别处（`High input latency` 占六七成，说明 UI 线程长时间是忙的），
 * **不要**再从这里找原因。
 *
 * ⚠️ 另外记一笔事实：`PagerStateKt.animateScrollToPage` 里有个
 * `MaxPagesForAnimateScroll = 3` —— 目标页离第一可见页 ≥ 3 时会先 `snapToItem`
 * 瞬移预跳再动画。我们四个 tab 的下标是 0..3，所以「首页 ↔ 设置」正好踩到它。
 * 页都预组合好时这一跳无代价，页没组合时它会把两三屏在同一帧里全组合出来。
 */
suspend fun PagerState.switchTo(page: Int) {
    animateScrollToPage(page, animationSpec = Motion.tabSwitch(abs(page - currentPage)))
}
