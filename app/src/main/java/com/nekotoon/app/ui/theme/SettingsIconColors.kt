package com.nekotoon.app.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * 设置行图标的低饱和画册装饰色（Editorial Glass 档），不跟种子色走。
 * 浅色下明度适中不刺眼，深色下提亮以保对比度。
 */
private val SettingsIconColorsLight = listOf(
    Color(0xFF3D6CB9), // 靛青
    Color(0xFFC85A53), // 砖红
    Color(0xFFD17A2F), // 琥珀
    Color(0xFF2E856E), // 松绿
    Color(0xFF7B5EA7), // 紫藤
    Color(0xFFBC547D), // 绯梅
    Color(0xFF4F8A5B), // 竹青
    Color(0xFF4A7CA5), // 霁蓝
)

private val SettingsIconColorsDark = listOf(
    Color(0xFF7AA7F0),
    Color(0xFFE6857E),
    Color(0xFFE8A464),
    Color(0xFF63B8A2),
    Color(0xFFA98FD4),
    Color(0xFFE084A8),
    Color(0xFF7EB88A),
    Color(0xFF7FAFD4),
)

/** 按图标名稳定取色：同一个图标每次进设置页都是同一块颜色。 */
internal fun settingsIconColor(iconName: String, dark: Boolean = false): Color {
    val palette = if (dark) SettingsIconColorsDark else SettingsIconColorsLight
    return palette[(iconName.hashCode() and 0x7fffffff) % palette.size]
}
