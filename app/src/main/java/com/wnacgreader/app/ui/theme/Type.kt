package com.wnacgreader.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * 排版。基准是 Material3 默认的 [Typography]，只改两件事。
 *
 * ## 1. 字距归零
 *
 * M3 默认的 `letterSpacing` 是**为拉丁文调的**（`bodyMedium` 0.25sp、
 * `bodyLarge` 0.5sp、`labelSmall` 0.5sp）。拉丁文靠字距拉开小写字母的辨识度，
 * 但汉字本身就是方块、笔画已经够密，再加正字距只会让整行显得松散、显旧。
 * 界面是纯中文的，所以全部归零。
 *
 * ## 2. 标题加重
 *
 * `titleLarge` / `titleMedium` 提到 SemiBold —— 页面标题和区块标题要压得住正文。
 *
 * ## ⚠️ 刻意**不**指定 `fontFamily`
 *
 * 曾经这里钉过 `FontFamily.SansSerif`，想保证「任何机器上都是无衬线」。
 * 那是错的，已经去掉：
 *
 * 1. **钉不住。** OEM 的字体配置优先级更高 —— 实测某台 ColorOS 机器上，
 *    系统字体被设成衬线中文字体后，请求 `sans-serif` 拿到的仍然是衬线
 *    （连系统设置 App 自己都是衬线）。写这一行给的是虚假的安全感。
 * 2. **不该钉。** 系统字体是用户在系统设置里主动选的，App 没有理由覆盖它。
 *    想换字体的人去系统里换，那是他对自己整台机器的一致选择。
 *
 * 真要在任何设备上都强制无衬线，唯一的办法是**把字体文件打包进 APK**
 * （Noto Sans SC 完整版约 10MB，按常用字做子集约 3MB）。那是体积换一致性，
 * 不是一行 `FontFamily` 能解决的事。现在的决定是不付这个体积。
 */
private fun TextStyle.cjk() = copy(letterSpacing = 0.sp)

private val Base = Typography()

val AppTypography = Typography(
    displayLarge = Base.displayLarge.cjk(),
    displayMedium = Base.displayMedium.cjk(),
    displaySmall = Base.displaySmall.cjk(),

    headlineLarge = Base.headlineLarge.cjk(),
    headlineMedium = Base.headlineMedium.cjk(),
    headlineSmall = Base.headlineSmall.cjk(),

    // 页面标题与区块标题
    titleLarge = Base.titleLarge.cjk().copy(fontWeight = FontWeight.SemiBold),
    titleMedium = Base.titleMedium.cjk().copy(fontWeight = FontWeight.SemiBold),
    titleSmall = Base.titleSmall.cjk(),

    bodyLarge = Base.bodyLarge.cjk(),
    bodyMedium = Base.bodyMedium.cjk(),
    bodySmall = Base.bodySmall.cjk(),

    labelLarge = Base.labelLarge.cjk(),
    labelMedium = Base.labelMedium.cjk(),
    labelSmall = Base.labelSmall.cjk(),
)
