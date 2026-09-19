package com.wnacgreader.app.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * 测速快慢的三档语义色。
 *
 * ## 为什么要单独一个 `CompositionLocal`
 *
 * M3 的 `ColorScheme` **没有**「好 / 警告 / 差」这类语义槽位（只有 `error` 一个），
 * 而这三档又必须跟着深浅色主题走。惯例做法就是自己挂一个 `CompositionLocal`，
 * 由 [WnacgReaderTheme] 提供 —— 同 M3 官方的「extended colors」写法。
 *
 * ⚠️ **不要把这三个色塞进 `ColorScheme` 的 `secondary` / `tertiary` 之类槽位**：
 * 那些槽位有既定的 M3 语义和一堆默认取用处，借来当状态色会让别处的东西跟着变色。
 *
 * 颜色的取值理由见 `Colors.kt` 里那一段的注释。
 */
data class SpeedColors(
    val fast: Color,
    val medium: Color,
    val slow: Color,
)

internal val LightSpeedColors = SpeedColors(
    fast = SpeedFastLight,
    medium = SpeedMediumLight,
    slow = SpeedSlowLight,
)

internal val DarkSpeedColors = SpeedColors(
    fast = SpeedFastDark,
    medium = SpeedMediumDark,
    slow = SpeedSlowDark,
)

/**
 * ⚠️ 默认值只**在 `WnacgReaderTheme` 之外**读到时才生效（`@Preview`、单测）。
 * 真机上永远由 [WnacgReaderTheme] 提供，别指望这个默认值能跟着系统深浅色走。
 */
val LocalSpeedColors = staticCompositionLocalOf { LightSpeedColors }
