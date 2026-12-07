package com.nekotoon.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color

/**
 * 色彩常量。
 *
 * ## 这里有什么、没有什么
 *
 * 这个文件原本装着整套配色（强调色族 + 中性族）。**改造后不再需要** ——
 * 强调色族与中性族都由用户选定的种子色派生（见 `Palette.kt`），
 * 明暗两套、四十多个槽位全部算出来，改一个种子色就整体换肤。
 *
 * 留下来的只有一类：**测速三档语义色** —— 它们**不是**强调色，不进色板，理由见下。
 *
 * ## 设计原则（从原文件保留，仍然成立）
 *
 * 1. **靠明度差分层次，不用阴影。** 页面底与卡片靠明度差拉开，全项目零阴影。
 *    这条现在由 `Palette.kt` 里的固定明度档位保证（浅色 95 / 100 / 97，
 *    深色 6 / 12 / 17）—— **不要**改成直接取 M3 生成的 `surface` /
 *    `surfaceContainerLow`，那两个值只差 2 档，层次会消失。
 * 2. **深色底刻意不用纯黑。** OLED 上纯黑大面积拖动有拖影，而且纯黑会让卡片
 *    显得是「浮在黑上」而不是「分组的底」。深色页面底取 tone 6 而不是 0。
 * 3. **一套配色内部只有一个强调色。** 同一种「选中」语义（按钮、chip、
 *    底栏、设置行）在不同组件里必须是同一个颜色，多一个色相就散。
 *    可换的只是「这一个强调色是哪一种」—— 由种子色决定，见 `Palette.kt`。
 *
 * ## ⚠️ 窗口底色现在由运行时决定
 *
 * 改色板会改页面底色，所以窗口底色不再是一个常量：`MainActivity.onCreate` 会在
 * `setContent` **之前**按当前色板算出页面底色并 `setBackgroundDrawable` 覆盖掉。
 *
 * `res/values/colors.xml` 与 `res/values-night/colors.xml` 里的 `window_background`
 * 只剩一个作用 —— **进程刚起来、`onCreate` 还没跑**那几帧的兜底色。它们保持
 * 中性灰 / 近黑即可，不必跟任何具体色板对齐（明度刻意取得和所有色板的页面底一致，
 * 所以色相差异在那几帧里看不出来）。
 */

// ---------- 语义状态色：测速快慢 ----------
//
// ⚠️ 这一组**不是强调色**，不受上面第 3 条「每套色板只有一个强调色」的约束 ——
// 那条管的是**品牌 / 交互色**（按钮、选中态、chip、链接），它们必须统一，
// 多一个色相就散。状态色是另一类东西：它表达「好 / 一般 / 差」，
// 和品牌无关，本来就该有多个，就像 M3 自己的 error 是红色而不是主题色。
//
// 还有一条让它更安全的性质：**它永远和数字同时出现**（rtt 的 `xxx ms` 就在旁边），
// 不单独承载信息。红绿色盲用户读数字即可，颜色只是加速扫读 ——
// 所以这里不需要为无障碍再做一套「形状」编码。
//
// ⚠️ **不随色板变**：换个主题色不该改变「绿灯=快」的含义。
//
// 取值走 M3 的 800 档（浅色，白卡上够深）/ 300 档（深色，深卡上够亮）。

internal val SpeedFastLight = Color(0xFF2E7D32)
internal val SpeedMediumLight = Color(0xFFE65100)
internal val SpeedSlowLight = Color(0xFFC62828)

internal val SpeedFastDark = Color(0xFF81C784)
internal val SpeedMediumDark = Color(0xFFFFB74D)
internal val SpeedSlowDark = Color(0xFFE57373)

// ---------- 语义状态色：AI 翻译 / AI 上色 ----------
// 对齐官方客户端 1.2.5 OTA 的紫 / 玫粉语义色，不随种子色板变化。

val AiTranslateOverlay = Color(0xE07C3AED)
val AiColorOverlay = Color(0xE0EC4899)

internal val AiTranslateLight = Color(0xFF7C3AED)
internal val AiTranslateBgLight = Color(0x187C3AED)
internal val AiColorLight = Color(0xFFEC4899)
internal val AiColorBgLight = Color(0x18EC4899)

internal val AiTranslateDark = Color(0xFFC4B5FD)
internal val AiTranslateBgDark = Color(0x2E7C3AED)
internal val AiColorDark = Color(0xFFF9A8D4)
internal val AiColorBgDark = Color(0x2EEC4899)

// ---------- 设置卡片底色 ----------
//
// ⚠️ **对齐 AVBox**：AVBox 的 `SettingsCard` 取 `cardContainer`（= `surfaceBright`，
// 见 `AVBox/.../ui/theme/Color.kt`），而不是 `surfaceContainerLow`。
//
// `surfaceBright` **没有**被 `Palette.kt` 的 `remapNeutrals` 覆盖，因此保留 MaterialKolor
// 生成的原值 —— 深色下（≈tone 24）比页面底与其余卡片明显更亮、会「浮起」，浅色下（≈tone 98）
// 近乎纯白。这正是 AVBox 设置卡片的观感，也是本项目此前「背景与 TVBox 不一致」的修复点。
//
// ⚠️ 仅供设置卡片使用（`SettingsCard` / 选项抽屉）。App 其余表面仍走 `remapNeutrals` 定死的
// 两层中性色（`surface` / `surfaceContainerLow` 等），不受影响。
val ColorScheme.cardContainer: Color
    get() = surfaceBright
