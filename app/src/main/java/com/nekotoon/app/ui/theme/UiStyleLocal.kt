package com.nekotoon.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.nekotoon.app.data.prefs.UiStyle

/**
 * 当前界面风格。由 [NekoToonTheme] 提供，页面里只读它来决定**不存在分支**的
 * 尺度参数（形状、按压反馈）；不要拿它写第二套布局。
 */
internal val LocalUiStyle = staticCompositionLocalOf { UiStyle.MATERIAL }

internal val UiStyle.isClean: Boolean get() = this == UiStyle.CLEAN

/**
 * 装饰性的强调色（区块标题的竖线 / 行首图标、「查看全部」那种入口）。
 *
 * Material 档用 `primary`；简洁档**不是选中态就不上强调色**，退回 `onSurfaceVariant`。
 * ⚠️ 只给装饰用，不要拿它给按钮 / 选中态上色。
 */
@Composable
@ReadOnlyComposable
internal fun decorationAccent(): Color =
    if (LocalUiStyle.current.isClean) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        MaterialTheme.colorScheme.primary
    }
