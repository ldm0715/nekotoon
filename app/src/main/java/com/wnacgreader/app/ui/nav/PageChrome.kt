package com.wnacgreader.app.ui.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput

/**
 * 二级页的外壳：**不透明底 + 系统栏内边距**。
 *
 * ## 为什么必须铺底
 *
 * 二级页不再坐在 `Scaffold` 的内容区里（tab 层才是），于是**页面底色没人给了**。
 * 不铺的话详情页会直接透出下面的列表 —— 而这是最难自查的一类问题，
 * 因为内容一多就看不出来，只有加载中的空档才露馅。
 *
 * ## 背景必须在 insets 之前
 *
 * `background` 写在 `windowInsetsPadding` **前面**，背景才会出血到状态栏底下。
 * 反过来写会在状态栏那一块留出一条页面底色以外的缝。
 *
 * ## 阅读器不挂这个
 *
 * 它自己铺纯黑（`ReaderScreen` 的 `Box(…background(Color.Black))`），
 * 并自己用 `statusBarsPadding()` / `navigationBarsPadding()` 处理系统栏。
 * 挂了反而会在黑底外面套一层主题色。
 */
@Composable
fun Modifier.pageChrome(): Modifier = this
    .background(MaterialTheme.colorScheme.background)
    .windowInsetsPadding(WindowInsets.systemBars)

/**
 * 把这一层变成**触摸屏障**：所有按下 / 移动 / 抬起都在这里被消费掉。
 *
 * ## 为什么需要
 *
 * 二级页的顶栏（`AppTopBar`）是个普通 `Row`，**本身不是 pointer input 节点** ——
 * 只有它里面那几个图标按钮是。于是点顶栏的空白处时，命中测试在这一层的子树里
 * 找不到任何节点，会继续往后找，**落到下面 pager 的列表上** ——
 * 在那个位置恰好压着的卡片会被点开。详情页的滚动区、搜索页的列表也有同类缝隙。
 *
 * ## ⚠️ 必须是「条件性地加修饰符」，不能是「条件性地生效」
 *
 * ```kotlin
 * // ✗ 错的：挂在 tab 层时这个节点**依然在命中路径上**，pager 会彻底划不动
 * fun Modifier.blockTouches(enabled: Boolean) =
 *     pointerInput(enabled) { if (!enabled) return@pointerInput; awaitEachGesture { … } }
 * ```
 *
 * 一个「永远挂起、什么也不做」的 pointer input 节点**依旧是命中测试的候选**。
 * 这是 Compose 命中测试里很反直觉的一点，只能靠调用方决定加不加这个修饰符来绕开
 * （见 `AppNavHost` 里 `Modifier.then(if (atTabLevel) Modifier else Modifier.blockTouches())`）。
 *
 * ## 不会挡住页面自己的控件
 *
 * 主通道的事件派发是**从最里层往根走**的，子节点先拿到事件。
 * 这里在根上 `consume()` 挡住的是**后面的兄弟节点**（下面那层 pager），
 * 不影响详情页自己的滚动和按钮。
 */
fun Modifier.blockTouches(): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false).consume()
        do {
            val event = awaitPointerEvent()
            event.changes.forEach { it.consume() }
        } while (event.changes.any { it.pressed })
    }
}
