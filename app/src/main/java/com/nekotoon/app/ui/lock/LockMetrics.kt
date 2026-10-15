package com.nekotoon.app.ui.lock

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing

/**
 * 矮屏档下**输入区**（键盘 / 九宫格）能用的高度。
 *
 * = 窗口高度 − 上面那一摞 − 上下余量。**不是窗口高度的比例** —— 那一摞在锁屏与
 * 「启动密码」设置页之间差一整个「图标 + 分段控件」，按比例算会让空间多的那一屏白白缩
 * 一截（设置二级页上就是这么错的：明明有空间，整块却缩在偏下的位置）。
 *
 * [chrome] 由调用方按**自己那一摞子项**逐项加起来传进来 —— 它与下面的子项是一份账，
 * 改布局要跟着改。取不到空间时退回 [Sizes.TouchTarget]：宁可键盘小到刚够点，
 * 也不要算成 0 高。
 */
internal fun lockInputMaxHeight(available: Dp, chrome: Dp): Dp =
    (available - chrome - LOCK_EDGE_SLACK).coerceAtLeast(Sizes.TouchTarget)

/**
 * 上下的余量。内容在窗口里**居中**，余量对半分到两边 —— 底边那一半不能小于系统栏
 * （横屏 16dp），否则最后一行又落回「压在系统栏上、点不到」。
 */
private val LOCK_EDGE_SLACK = Spacing.xxl + Spacing.xl

/** 一行 `titleMedium` 的高度。矮屏档算「上面那一摞」要用，跟着系统字号一起长。 */
@Composable
internal fun rememberTitleLineHeight(): Dp =
    with(LocalDensity.current) { MaterialTheme.typography.titleMedium.lineHeight.toDp() }
