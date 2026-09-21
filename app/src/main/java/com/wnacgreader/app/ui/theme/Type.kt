package com.wnacgreader.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * 排版阶梯。**这是全 App 唯一的字号来源**，页面里不要再现写 `fontSize = 17.sp`。
 *
 * ## 为什么把 M3 的默认值抄成显式字面量
 *
 * 原来这里写的是 `Typography()` 的默认值 + 两处 `copy()`。那等于把字号阶梯
 * 交给 Material3 决定 —— 而我们刚把 material3 升到 `1.5.0-alpha`，
 * **alpha 线上的 Typography 默认值随时可能变**，一变整个 App 的字号就集体漂移，
 * 而且不会有任何编译错误提示。写成字面量之后，升级依赖不会动到排版。
 *
 * ## 阶梯（对齐 AVBox 的 24 / 18 / 16 / 14 / 12）
 *
 * | 槽位 | 字号 / 行高 / 字重 | 用在哪 |
 * |---|---|---|
 * | `headlineSmall` | 24 / 32 / **Bold** | **顶栏页面标题，全局唯一一档** |
 * | `titleLarge` | 18 / 26 / SemiBold | 二级页顶栏标题、卡片大标题 |
 * | `titleMedium` | 16 / 24 / SemiBold | 区块标题、弹层标题、设置行标题 |
 * | `titleSmall` | 14 / 20 / Medium | 小节标题 |
 * | `bodyLarge` | 16 / 24 | 正文主力（弹层选项、详情页正文） |
 * | `bodyMedium` | 14 / 20 | 列表项标题、卡片标题 |
 * | `bodySmall` | 12 / 16 | 说明文字、次要信息 |
 * | `labelLarge` | 14 / 20 / Medium | 按钮、胶囊文字 |
 * | `labelMedium` | 12 / 16 / Medium | 次要标签 |
 * | `labelSmall` | 11 / 16 / Medium | 角标、封面胶囊 |
 *
 * ⚠️ **`headlineSmall` 是唯一的"页面大标题"**。统一化之前 `titleLarge`(22sp) 也
 * 被当成页面标题用（设置 / 书架 / 下载 / 详情 / 顶栏共 5 处），于是同一个层级
 * 出现 22 和 24 两个字号 —— 这就是评审说的"文字大小不统一"的来源之一。
 * 现在 `titleLarge` 降到 18 专供顶栏与卡片，页面标题一律走 `headlineSmall`。
 *
 * ⚠️ 但**不是每个页面都有页面标题**：书架和下载这两个 tab 页已经把大标题删掉了 ——
 * 底部导航的胶囊就写着当前在哪一页，书架顶上还有一条 tab 行，再压一行 24sp 是重复。
 * 这一档字号现在只出现在 `AppTopBar`（设置主页与全部二级页）和锁屏数字键盘上。
 *
 * ## 1. 字距归零（保留）
 *
 * M3 默认的 `letterSpacing` 是**为拉丁文调的**（`bodyMedium` 0.25sp、
 * `bodyLarge` 0.5sp、`labelSmall` 0.5sp）。拉丁文靠字距拉开小写字母的辨识度，
 * 但汉字本身就是方块、笔画已经够密，再加正字距只会让整行显得松散、显旧。
 * 界面是纯中文的，所以全部归零。
 *
 * ## 2. 标题加重（保留）
 *
 * `titleLarge` / `titleMedium` 保持 SemiBold —— 区块标题要压得住正文。
 * （AVBox 那边 `titleMedium` 是 Medium；这里刻意保留更重的字重，
 * 理由见 `docs/changes/settings-ia-and-screen-polish.md` 里关于设置行的记录。）
 *
 * ## ⚠️ 刻意**不**指定 `fontFamily`（保留）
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
    // 页面大标题：全局唯一一档
    headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold),

    // 顶栏标题 / 卡片大标题（原为 M3 默认的 22sp，与上面的 24sp 撞车）
    titleLarge = TextStyle(fontSize = 18.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),

    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),

    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
)
