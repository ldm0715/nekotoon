package com.wnacgreader.app.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * 中性分组底 + 单一蓝色强调的配色。
 *
 * ## 来历
 *
 * 底色与圆角尺度最初取自 **OpenMinis**（https://github.com/OpenMinis/OpenMinis，GPL-3.0）
 * 的 iOS 系统分组卡片风格。但那次移植留下了**两套强调色并存**的问题：
 * `primary` 是降饱和 iOS 蓝，而 `primaryContainer` / `secondaryContainer` 却是
 * Material 默认模板残留的**青绿**。结果是 FilterChip 选中态、NavigationBar 的
 * indicator、设置页的选中行全走青绿，只有按钮是蓝 —— 同一种「选中」语义在
 * 不同组件里颜色不一样。
 *
 * 现在统一到**蓝**：`primary` 保持不变，把 container 族从青绿改成蓝族。
 * 改完之后蓝色是全局唯一的强调色，青绿不再出现。
 *
 * ## 核心手法
 *
 * 1. **页面底色用分组底**（浅 `#F2F2F7` / 深 `#101112`），卡片用纯白 / `#1A1C1E`，
 *    靠**底色与卡片的明度差分层次**，而不是靠阴影。
 *    深色底**刻意不用纯黑** —— OLED 上纯黑大面积拖动会有拖影，
 *    而且纯黑会让卡片显得是「浮在黑上」而不是「分组的底」。
 * 2. **覆盖 Material3 的 `surfaceVariant` 为卡片色** —— 否则 Card 会带上
 *    primary 的色调，整片泛蓝，就不是这个味道了。
 * 3. **强调色是从 iOS 蓝降饱和来的**，不是直接用 `#007AFF`：
 *    iOS 的饱和度（84%/73%）在 Android 更深的 surface 上会刺眼。
 *    所以**不要**自作聪明把它「提亮」或「调回更饱和」。
 *
 * ⚠️ 改 `GroupedBg*` 时**必须同步**改这三处，否则冷启动第一帧会跳色：
 * `MainActivity.WINDOW_BG_*`、`res/values{,-night}/themes.xml`、
 * `res/values{,-night}/colors.xml` 的 `window_background`。
 */

// ---------- 强调色（浅色）----------

/** 全局唯一的强调色。降饱和蓝，见类注释第 3 条。 */
internal val AccentPrimary = Color(0xFF528AD2)
internal val AccentOnPrimary = Color(0xFFFFFFFF)

/** 选中态容器（设置页选中行等）。原为青绿 `#B2DFDB`，改成蓝族。 */
internal val AccentPrimaryContainer = Color(0xFFD6E3FF)
internal val AccentOnPrimaryContainer = Color(0xFF001B3F)

/** 次要强调。原为青绿 `#4A6360`，改成蓝灰。 */
internal val AccentSecondary = Color(0xFF455E75)
internal val AccentOnSecondary = Color(0xFFFFFFFF)

/**
 * ★ FilterChip 选中态与 NavigationBar indicator 取的就是这个。
 * 原为青绿 `#CCE8E4`，改成蓝族。
 */
internal val AccentSecondaryContainer = Color(0xFFD3E4F8)
internal val AccentOnSecondaryContainer = Color(0xFF071C2E)

/** 点缀色，本来就是蓝族，未改。 */
internal val AccentTertiary = Color(0xFF46617A)
internal val AccentOnTertiary = Color(0xFFFFFFFF)
internal val AccentTertiaryContainer = Color(0xFFCDE5FF)
internal val AccentOnTertiaryContainer = Color(0xFF001D32)

internal val OnSurfaceLight = Color(0xFF171D1C)
internal val OnSurfaceVariantLight = Color(0xFF3F4947)

// ---------- 强调色（深色）----------

internal val AccentPrimaryDark = Color(0xFF6A94CE)
/** 原为青绿 `#003737`，改成一个真正的深蓝。 */
internal val AccentOnPrimaryDark = Color(0xFF002F51)
/** 原为青绿 `#1A6B6B`。 */
internal val AccentPrimaryContainerDark = Color(0xFF22436E)
internal val AccentOnPrimaryContainerDark = Color(0xFFD6E3FF)
/** 原为青绿 `#B1CCC8`。 */
internal val AccentSecondaryDark = Color(0xFFB6C9DC)
internal val AccentOnSecondaryDark = Color(0xFF1C2E3F)
/** 原为青绿 `#334B48`。 */
internal val AccentSecondaryContainerDark = Color(0xFF2A3F55)
internal val AccentOnSecondaryContainerDark = Color(0xFFD3E4F8)

/**
 * ⚠️ 深色方案**原先整个漏掉了 tertiary 系列**。
 * `darkColorScheme()` 没给的值会回落到 M3 默认配色 —— 深色下是**紫色**。
 * 只要有任何组件用到 tertiary，深色模式就会冒出一块和整套配色无关的紫。
 * 这里补齐。
 */
internal val AccentTertiaryDark = Color(0xFFA8C8E8)
internal val AccentOnTertiaryDark = Color(0xFF0A3050)
internal val AccentTertiaryContainerDark = Color(0xFF2C4A66)
internal val AccentOnTertiaryContainerDark = Color(0xFFCDE5FF)

internal val OnSurfaceDark = Color(0xFFDEE4E2)
internal val OnSurfaceVariantDark = Color(0xFFBEC9C6)

// ---------- 中性色：分组底与卡片 ----------
//
// 浅色：页面 = #F2F2F7 灰，卡片 = 纯白
// 深色：页面 = #101112 近黑（**不是纯黑**），卡片 = #1A1C1E

internal val GroupedBg = Color(0xFFF2F2F7)
internal val GroupedCard = Color(0xFFFFFFFF)
internal val GroupedCardElevated = Color(0xFFF7F7FA)
internal val NeutralOutlineLight = Color(0xFFD1D1D6)

internal val GroupedBgDark = Color(0xFF101112)
internal val GroupedCardDark = Color(0xFF1A1C1E)
internal val GroupedCardElevatedDark = Color(0xFF2C2C2E)
internal val NeutralOutlineDark = Color(0xFF303236)

// ---------- 语义状态色：测速快慢 ----------
//
// ⚠️ 这一组**不是强调色**，不受上面第 3 条「全局唯一强调色」的约束 ——
// 那条管的是**品牌 / 交互色**（按钮、选中态、chip、链接），它们必须统一，
// 多一个色相就散。状态色是另一类东西：它表达「好 / 一般 / 差」，
// 和品牌无关，本来就该有多个，就像 M3 自己的 error 是红色而不是主题色。
//
// 还有一条让它更安全的性质：**它永远和数字同时出现**（rtt 的 `xxx ms` 就在旁边），
// 不单独承载信息。红绿色盲用户读数字即可，颜色只是加速扫读 ——
// 所以这里不需要为无障碍再做一套「形状」编码。
//
// 取值走 M3 的 800 档（浅色，白卡上够深）/ 300 档（深色，深卡上够亮）。

internal val SpeedFastLight = Color(0xFF2E7D32)
internal val SpeedMediumLight = Color(0xFFE65100)
internal val SpeedSlowLight = Color(0xFFC62828)

internal val SpeedFastDark = Color(0xFF81C784)
internal val SpeedMediumDark = Color(0xFFFFB74D)
internal val SpeedSlowDark = Color(0xFFE57373)
