package com.nekotoon.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.nekotoon.app.R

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
 * ## ⚠️ `fontFamily` 统一取内置字体
 *
 * 曾经这里**刻意不指定** `fontFamily`，理由是「`FontFamily.SansSerif` 钉不住 ——
 * OEM 的字体配置优先级更高，实测某台 ColorOS 机器上系统字体被设成衬线后，
 * 请求 `sans-serif` 拿到的仍然是衬线」。那条只对**请求系统字体族**成立。
 *
 * 现实是手机上换一款自定义字体（拼音体那类），App 的字体就全跟着变、版面被搞乱。
 * 而**把字体文件打包进来是唯一的硬隔离手段**：字体族一旦解析到自带资源，
 * 系统的字体替换就完全够不着它（只有子集缺字回落那一种例外）。
 *
 * 代价是 17.77MB 的字体文件，由 `artwork/build_font.py` 从上游 Noto Serif SC 可变字体
 * 子集化产出 —— 子集范围为什么是这个宽度、为什么要改名、为什么要把垂直度量对齐到
 * 参照字体，都在那个脚本的头部。
 *
 * ⚠️ **用的是宋体，不是黑体。** 参照是 ColorOS 的 OPPO Serif SC（没有公开发布，
 * 不能内嵌）—— 宋体的横细竖粗是这套界面的观感基准，换黑体等于换一套设计语言。
 * 试过 Noto Sans SC，观感差太远。
 *
 * ⚠️ **但不去没收用户的选择权**：设置里的「应用内置字体」默认开，关掉即跟随系统。
 * 两套并列在这里，由 `Theme.kt` 按开关选。
 *
 * ⚠️ 页面里不得再指定任何其它 `fontFamily`。同字号一样，这里是唯一来源。
 * 另外：内置的只是**字形**，系统的字体缩放（sp）照常生效，无障碍不受影响。
 */
private fun TextStyle.cjk(family: FontFamily?) = copy(letterSpacing = 0.sp, fontFamily = family)

private val Base = Typography()

/**
 * 内置字体。四档字重取自**同一条 `wght` 轴**，不是四个文件。
 *
 * ⚠️ 轴值必须**显式**写出来，不能靠 `Font(weight = …)` 的默认映射 ——
 * 那条默认映射是 weight→wght 原值（400/500/600/700），而这条轴的下限是 **550**：
 * 上游的 400 渲染出来明显偏细（墨迹密度 0.229，参照字体 OPPO Serif 是 0.282）。
 * 四档 550/650/750/850 的间距与改造前一致，都是 100。
 * 轴区间、密度实测与理由见 `artwork/build_font.py` 头部。
 */
private fun wght(value: Int) = FontVariation.Settings(FontVariation.weight(value))

private val NekoToonSerif = FontFamily(
    Font(R.font.nekotoon_serif, FontWeight.Normal, variationSettings = wght(460)),
    Font(R.font.nekotoon_serif, FontWeight.Medium, variationSettings = wght(560)),
    Font(R.font.nekotoon_serif, FontWeight.SemiBold, variationSettings = wght(660)),
    Font(R.font.nekotoon_serif, FontWeight.Bold, variationSettings = wght(760)),
)

/**
 * 全局字号与行高令牌。全 App 所有排版阶梯统一从此对象取值，便于集中调整比例。
 */
object FontSizes {
    val DisplayTitle = 28.sp
    val DisplayTitleLine = 36.sp

    val PageTitle = 20.sp
    val PageTitleLine = 28.sp

    val CardTitle = 16.sp
    val CardTitleLine = 22.sp

    val SectionTitle = 15.sp
    val SectionTitleLine = 21.sp

    val TabLabel = 13.sp
    val TabLabelLine = 18.sp

    val BodyLarge = 15.sp
    val BodyLargeLine = 22.sp

    val BodyMedium = 13.5.sp
    val BodyMediumLine = 19.sp

    val BodySmall = 12.sp
    val BodySmallLine = 16.sp

    val ButtonLabel = 13.5.sp
    val ButtonLabelLine = 18.sp

    val PillLabel = 11.5.sp
    val PillLabelLine = 15.sp

    val BadgeLabel = 10.sp
    val BadgeLabelLine = 14.sp
}

/** `family` 传 `null` 即跟随系统字体。两套除字体族外完全一致，所以只有这一条产线。 */
private fun appTypography(family: FontFamily?) = Typography(
    displayLarge = Base.displayLarge.cjk(family),
    displayMedium = Base.displayMedium.cjk(family),
    displaySmall = Base.displaySmall.cjk(family),

    headlineLarge = Base.headlineLarge.cjk(family),
    headlineMedium = TextStyle(
        fontSize = FontSizes.DisplayTitle,
        lineHeight = FontSizes.DisplayTitleLine,
        fontWeight = FontWeight.Bold,
        fontFamily = family,
    ),
    headlineSmall = TextStyle(
        fontSize = FontSizes.PageTitle,
        lineHeight = FontSizes.PageTitleLine,
        fontWeight = FontWeight.SemiBold,
        fontFamily = family,
    ),

    titleLarge = TextStyle(
        fontSize = FontSizes.CardTitle,
        lineHeight = FontSizes.CardTitleLine,
        fontWeight = FontWeight.SemiBold,
        fontFamily = family,
    ),
    titleMedium = TextStyle(
        fontSize = FontSizes.SectionTitle,
        lineHeight = FontSizes.SectionTitleLine,
        fontWeight = FontWeight.SemiBold,
        fontFamily = family,
    ),
    titleSmall = TextStyle(
        fontSize = FontSizes.TabLabel,
        lineHeight = FontSizes.TabLabelLine,
        fontWeight = FontWeight.Medium,
        fontFamily = family,
    ),

    bodyLarge = TextStyle(
        fontSize = FontSizes.BodyLarge,
        lineHeight = FontSizes.BodyLargeLine,
        fontFamily = family,
    ),
    bodyMedium = TextStyle(
        fontSize = FontSizes.BodyMedium,
        lineHeight = FontSizes.BodyMediumLine,
        fontFamily = family,
    ),
    bodySmall = TextStyle(
        fontSize = FontSizes.BodySmall,
        lineHeight = FontSizes.BodySmallLine,
        fontFamily = family,
    ),

    labelLarge = TextStyle(
        fontSize = FontSizes.ButtonLabel,
        lineHeight = FontSizes.ButtonLabelLine,
        fontWeight = FontWeight.Medium,
        fontFamily = family,
    ),
    labelMedium = TextStyle(
        fontSize = FontSizes.PillLabel,
        lineHeight = FontSizes.PillLabelLine,
        fontWeight = FontWeight.Medium,
        fontFamily = family,
    ),
    labelSmall = TextStyle(
        fontSize = FontSizes.BadgeLabel,
        lineHeight = FontSizes.BadgeLabelLine,
        fontWeight = FontWeight.Medium,
        fontFamily = family,
    ),
)

/** 内置字体那一套。默认用它，见文件头。 */
val AppTypography = appTypography(NekoToonSerif)

/** 跟随系统字体那一套。设置里关掉「应用内置字体」时用。 */
val SystemTypography = appTypography(null)
