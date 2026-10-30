package com.nekotoon.app.ui.common

import android.view.View
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * 当前是否处在阅读器的沉浸环境里。由 `ReaderScreen` 提供，弹层自己读。
 *
 * 弹层是**独立 window**，CompositionLocal 会随 `CompositionContext` 传进去，
 * 所以一个布尔就够把「阅读器开的弹层」与「详情页 / 书架开的同一个弹层」分开。
 */
val LocalReaderImmersive = compositionLocalOf { false }

/**
 * 阅读器的系统栏沉浸：两条栏整段藏起来，边缘划一下才临时露出来。
 *
 * ## 为什么用进出计数
 *
 * 合集切话时新旧两个阅读器会**同时在场**（淡入淡出），旧的那个退场晚于新的进场 ——
 * 各自还原的话，旧的一走就把系统栏放出来了，而画面上早就是新那一话。
 * 所以只有第一个进场的人记原值、最后一个离场的人还原。
 *
 * ## 原值为什么读一次就够
 *
 * 进门前读到的明暗 / 行为就是 `MainActivity` 的 `enableEdgeToEdge` 配好的那一份，
 * 离场时原样放回去，不需要再判断当前主题深浅。
 *
 * ⚠️ 全部在主线程调用，不需要同步。
 */
object ReaderImmersive {
    private var depth = 0
    private var saved: Saved? = null

    private class Saved(
        val lightStatus: Boolean,
        val lightNav: Boolean,
        val behavior: Int,
    )

    fun enter(controller: WindowInsetsControllerCompat) {
        if (depth == 0) {
            saved = Saved(
                lightStatus = controller.isAppearanceLightStatusBars,
                lightNav = controller.isAppearanceLightNavigationBars,
                behavior = controller.systemBarsBehavior,
            )
        }
        depth++
        // 浅色主题下图标是深色的，压在黑底上直接看不见（临时唤出的那一瞬同样适用）。
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
        // 临时唤出：半透明浮在画面上、几秒后自己收回去，不改变内容布局。
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        hide(controller)
    }

    fun exit(controller: WindowInsetsControllerCompat) {
        if (depth > 0) depth--
        if (depth > 0) return
        val old = saved ?: return
        saved = null
        // ⚠️ 先把行为和图标明暗还原，**再** show。当前行为还是
        // `BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE` 时，show() 会按「临时唤出」那条
        // 动画走（慢、而且会自动再收回去）；只有还原成默认行为，系统栏才是正常常驻。
        controller.systemBarsBehavior = old.behavior
        controller.isAppearanceLightStatusBars = old.lightStatus
        controller.isAppearanceLightNavigationBars = old.lightNav
        controller.show(WindowInsetsCompat.Type.systemBars())
    }

    /**
     * 阅读器**开始退场**（`NavBackStackEntry` 进入 `PAUSED`）时先放出系统栏。
     *
     * 等 `onDispose` 的话，阅读器要等退出转场跑完才销毁 —— 通知栏会在人已经退出去
     * 很久之后才慢慢滑下来。⚠️ 不能改用 `BackHandler` 截返回：那会把系统的返回手势
     * 动画一起吃掉（右滑退出的转场就没了）。
     *
     * 只在 `depth == 1` 时动手：合集切话时新旧阅读器重叠，`depth > 1`，新那一话还要沉浸。
     * 不动 `depth` / `saved` —— 真正的还原仍由 [exit] 在 `onDispose` 做。
     */
    fun showForExit(controller: WindowInsetsControllerCompat) {
        if (depth != 1) return
        val old = saved ?: return
        controller.systemBarsBehavior = old.behavior
        controller.isAppearanceLightStatusBars = old.lightStatus
        controller.isAppearanceLightNavigationBars = old.lightNav
        controller.show(WindowInsetsCompat.Type.systemBars())
    }

    /** 窗口重新拿到焦点时藏回去 —— 弹层（独立 window）关掉之后系统栏会自己冒出来。 */
    fun hide(controller: WindowInsetsControllerCompat) {
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    /** 把明暗与显隐重新钉一遍（系统深浅色切换后 `enableEdgeToEdge` 会改回跟随主题）。 */
    fun reassert(window: Window, view: View) {
        WindowInsetsControllerCompat(window, view).let {
            it.isAppearanceLightStatusBars = false
            it.isAppearanceLightNavigationBars = false
            hide(it)
        }
    }
}

/**
 * 阅读器里开着的弹层也得躲开状态栏 —— 它是**独立 window**，不继承 Activity 那边藏起来的
 * 系统栏，弹层一出时钟和电量就压在页图顶上。
 *
 * 放在弹层自己的内容里调一次；[LocalReaderImmersive] 为 `false`（详情页 / 书架开同一个弹层）
 * 时什么也不做。
 *
 * ⚠️ 只藏状态栏，**不藏导航栏**：弹层内容按 `navigationBarsPadding()` 让了位，
 * 藏掉导航栏之后那些 inset 归零，最后一行会贴进屏幕底缘的手势区。
 */
@Composable
fun ImmersiveDialogWindow() {
    if (!LocalReaderImmersive.current) return
    val view = LocalView.current
    DisposableEffect(view) {
        val window = view.dialogWindow()
        val controller = window?.let { WindowInsetsControllerCompat(it, view) }
        controller?.let {
            // 弹层底下是纯黑页图，图标同样得钉成浅色。
            it.isAppearanceLightStatusBars = false
            it.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            it.hide(WindowInsetsCompat.Type.statusBars())
        }
        onDispose { controller?.show(WindowInsetsCompat.Type.statusBars()) }
    }
}

/**
 * 沿父链找承载弹层的 window。
 *
 * `LocalView` 取到的是那扇 window 里组合的根 View，不一定是 `DialogWindowProvider`
 * 本身（`AlertDialog` 的 `DialogLayout` 里还套着一层 `AndroidComposeView`），所以往上找。
 */
private fun View.dialogWindow(): Window? {
    var node: View? = this
    while (node != null) {
        if (node is DialogWindowProvider) return node.window
        node = node.parent as? View
    }
    return null
}
