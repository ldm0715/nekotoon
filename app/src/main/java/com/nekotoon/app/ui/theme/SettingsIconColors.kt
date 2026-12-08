package com.nekotoon.app.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * 设置行行首图标的鲜明系统级色板，不跟种子色走。
 * 搭配同色极淡圆底（浅色 12% / 深色 18%），保持现代清晰辨识度。
 */
private val SettingsIconColorsLight = listOf(
    Color(0xFF2563EB), // 湛蓝
    Color(0xFFE11D48), // 玫红
    Color(0xFFEA580C), // 橙琥珀
    Color(0xFF0D9488), // 青绿
    Color(0xFF7C3AED), // 亮紫
    Color(0xFFDB2777), // 桃粉
    Color(0xFF16A34A), // 翠绿
    Color(0xFF0284C7), // 天青
)

private val SettingsIconColorsDark = listOf(
    Color(0xFF60A5FA),
    Color(0xFFFB7185),
    Color(0xFFFB923C),
    Color(0xFF2DD4BF),
    Color(0xFFA78BFA),
    Color(0xFFF472B6),
    Color(0xFF4ADE80),
    Color(0xFF38BDF8),
)

/** 按图标名稳定取色：同一个图标每次进设置页都是同一块颜色。 */
internal fun settingsIconColor(iconName: String, dark: Boolean = false): Color {
    val palette = if (dark) SettingsIconColorsDark else SettingsIconColorsLight
    return palette[(iconName.hashCode() and 0x7fffffff) % palette.size]
}
