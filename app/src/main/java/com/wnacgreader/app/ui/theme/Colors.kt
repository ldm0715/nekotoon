package com.wnacgreader.app.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * 配色与形状取自 **OpenMinis**（https://github.com/OpenMinis/OpenMinis，GPL-3.0）
 * Android 端的主题设计 —— 一套 **iOS 系统分组卡片**风格。
 *
 * ⚠️ **许可提示**：OpenMinis 是 GPL-3.0。这里复用的是它的**设计取值**
 * （色值、圆角尺度）。如果你希望 wnacgReader 与 GPL 保持距离，
 * 要么只把本文当作风格参考自行取值，要么就把本项目也按 GPL-3.0 发布。
 *
 * ## 核心手法
 *
 * 1. **页面底色用 iOS 的 `systemGroupedBackground`**（浅 `#F2F2F7` / 深 `#000`），
 *    卡片用纯白 / `#1C1C1E`，靠**底色与卡片的明度差**分层，而不是靠阴影。
 * 2. **覆盖 Material3 的 `surfaceVariant` 为卡片色** —— 否则 Card 会带上
 *    primary 的色调，整片泛蓝，就不是这个味道了。
 * 3. **强调色是从 iOS 蓝降饱和来的**，不是直接用 `#007AFF`：
 *    原设计注释里写了原因 —— iOS 的饱和度（84%/73%）在 Android 更深的
 *    surface 上会刺眼；降饱和后深色模式对比度从 5.93 保持住，浅色模式
 *    白底文字对比度 3.62 不至于掉到 WCAG AA 的 4.5 以下。
 *    所以**不要**自作聪明把它「提亮」或「调回更饱和」。
 */

// ---------- 强调色（浅色）----------

internal val AccentPrimary = Color(0xFF528AD2)
internal val AccentOnPrimary = Color(0xFFFFFFFF)
internal val AccentPrimaryContainer = Color(0xFFB2DFDB)
internal val AccentOnPrimaryContainer = Color(0xFF00332F)
internal val AccentSecondary = Color(0xFF4A6360)
internal val AccentOnSecondary = Color(0xFFFFFFFF)
internal val AccentSecondaryContainer = Color(0xFFCCE8E4)
internal val AccentOnSecondaryContainer = Color(0xFF05201D)
internal val AccentTertiary = Color(0xFF46617A)
internal val AccentOnTertiary = Color(0xFFFFFFFF)
internal val AccentTertiaryContainer = Color(0xFFCDE5FF)
internal val AccentOnTertiaryContainer = Color(0xFF001D32)
internal val OnSurfaceLight = Color(0xFF171D1C)
internal val OnSurfaceVariantLight = Color(0xFF3F4947)

// ---------- 强调色（深色）----------

internal val AccentPrimaryDark = Color(0xFF6A94CE)
internal val AccentOnPrimaryDark = Color(0xFF003737)
internal val AccentPrimaryContainerDark = Color(0xFF1A6B6B)
internal val AccentOnPrimaryContainerDark = Color(0xFFB2DFDB)
internal val AccentSecondaryDark = Color(0xFFB1CCC8)
internal val AccentOnSecondaryDark = Color(0xFF1C3532)
internal val AccentSecondaryContainerDark = Color(0xFF334B48)
internal val AccentOnSecondaryContainerDark = Color(0xFFCCE8E4)
internal val OnSurfaceDark = Color(0xFFDEE4E2)
internal val OnSurfaceVariantDark = Color(0xFFBEC9C6)

// ---------- 中性色：分组卡片 ----------
//
// 浅色：页面 = #F2F2F7 灰，卡片 = 纯白
// 深色：页面 = 纯黑，卡片 = #1C1C1E

internal val GroupedBg = Color(0xFFF2F2F7)
internal val GroupedCard = Color(0xFFFFFFFF)
internal val GroupedCardElevated = Color(0xFFF7F7FA)
internal val NeutralOutlineLight = Color(0xFFD1D1D6)

internal val GroupedBgDark = Color(0xFF000000)
internal val GroupedCardDark = Color(0xFF1C1C1E)
internal val GroupedCardElevatedDark = Color(0xFF2C2C2E)
internal val NeutralOutlineDark = Color(0xFF38383A)
