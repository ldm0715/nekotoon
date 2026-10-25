package com.nekotoon.app.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * 简洁档设置行图标的底色。**固定的一组装饰色，不跟配色走**，也不属于「强调色」——
 * 它模仿的是 NeriPlayer 设置页那种彩色图标块（白字形压饱和色），底色与种子色无关。
 *
 * ⚠️ 只给 [com.nekotoon.app.ui.common.SettingsIconBadge] 用；Material 档仍走
 * `primaryContainer` / `onPrimaryContainer`。
 */
private val SettingsIconColors = listOf(
    Color(0xFF3F51B5), // 靛蓝
    Color(0xFFE53935), // 红
    Color(0xFFF57C00), // 橙
    Color(0xFF00897B), // 青
    Color(0xFF8E24AA), // 紫
    Color(0xFFD81B60), // 粉
    Color(0xFF43A047), // 绿
    Color(0xFF1E88E5), // 蓝
)

/** 按图标名稳定取色：同一个图标每次进设置页都是同一块颜色。 */
internal fun settingsIconColor(iconName: String): Color =
    SettingsIconColors[(iconName.hashCode() and 0x7fffffff) % SettingsIconColors.size]
