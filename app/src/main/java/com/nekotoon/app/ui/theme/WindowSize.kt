package com.nekotoon.app.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration

/** 竖屏平板使用固定导航，宽屏还可在内容区并排显示两个页面。 */
enum class WindowWidth {
    COMPACT, MEDIUM, EXPANDED,
}

private const val MIN_TABLET_HEIGHT = 480

/** 矮窗口保留原来的手机横屏分档。 */
fun windowWidthOf(widthDp: Int, heightDp: Int = Int.MAX_VALUE): WindowWidth = when {
    widthDp >= 840 -> WindowWidth.EXPANDED
    widthDp >= 600 && heightDp >= MIN_TABLET_HEIGHT -> WindowWidth.MEDIUM
    else -> WindowWidth.COMPACT
}

@Composable
fun rememberWindowWidth(): WindowWidth = with(LocalConfiguration.current) {
    windowWidthOf(screenWidthDp, screenHeightDp)
}

val LocalWindowWidth = compositionLocalOf { WindowWidth.COMPACT }

internal val tabletLayout: Boolean
    @Composable get() = LocalWindowWidth.current != WindowWidth.COMPACT &&
        LocalConfiguration.current.screenHeightDp >= MIN_TABLET_HEIGHT

internal val supportsTwoPanes: Boolean
    @Composable get() = LocalWindowWidth.current == WindowWidth.EXPANDED && tabletLayout
