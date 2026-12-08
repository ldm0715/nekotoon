package com.nekotoon.app.ui.theme

import androidx.compose.ui.unit.dp

/**
 * 尺寸令牌。**全 App 的固定尺寸只从这里取**，不得在页面内直接书写。
 *
 * ## 为什么单独开一个文件
 *
 * [Spacing] 管的是**间距**（元素之间留多少空），这里管的是**元素自身的尺寸**。
 * 两者混在一起时，`20.dp` 这种值会同时表示"弹层内边距"和"设置行图标大小"，
 * 改一个就会误伤另一个 —— 统一化之前全项目有 22 处 `20.dp`，就是这么来的。
 *
 * ## ⚠️ 命名不叫 `Size`
 *
 * `androidx.compose.ui.geometry.Size`（`drawRect` 的尺寸类型）已经在
 * [com.nekotoon.app.ui.common.RouteListItem] 里用了，同名的 `object Size`
 * 会在同时 import 两者的文件里产生歧义解析。叫 `Sizes` 既避开冲突，
 * 也和 [Spacing] / [AppShapes] 的复数命名一致。
 *
 * ## 图标尺寸只有四档
 *
 * 统一化之前图标散落在 14 / 16 / 18 / 20 / 22 / 24 / 32 七个值上，
 * 同一个"行首图标"在不同页面差 2dp，扫一眼就看得出不齐。收敛成四档：
 * 行内 16 / 行首 20 / 工具栏 24 / 封面占位 32。
 *
 * ⚠️ 空态的**图形**不在四档里，它走 [EmptyArtwork]（64dp）—— 四档管的是
 * 「控件上的图标」，而空态图形是那一屏唯一的内容，量级本来就不同。
 */
object Sizes {

    // ---------- 图标 ----------

    /** 14dp：与文字同一行的图标（元信息行、按钮内部、胶囊内部）。 */
    val IconInline = 14.dp

    /** 18dp：行首图标（设置行、区块标题、返回箭头、工具条小圆钮）。 */
    val IconRow = 18.dp

    /** 22dp：顶栏 / 底栏 / 浮起按钮上的操作图标。 */
    val IconBar = 22.dp

    /** 32dp：封面占位图标。 */
    val IconEmpty = 32.dp

    /** 56dp：空态图形边长（Material 档）。 */
    val EmptyArtwork = 56.dp

    /** 72dp：Editorial 档空态/错误态圆形徽章直径。 */
    val StateEmblem = 72.dp

    /** 280dp：空态/错误态文案区宽度上限，避免长句通栏铺满显得松散。 */
    val StateTextMaxWidth = 280.dp

    // ---------- 行高与触达 ----------

    /**
     * 48dp：最小触达区。
     *
     * 视觉尺寸小于它的可点元素（胶囊、图标按钮）都要把点击区域撑到 48dp ——
     * 这是 Material 的无障碍下限，低于它手指点不准。
     */
    val TouchTarget = 48.dp

    /** 40dp：紧凑图标键的横向占位槽宽（30dp 圆底相邻间距收为 10dp，纵向仍保持 TouchTarget 48dp）。 */
    val IconButtonSlot = 40.dp

    /** 42dp：工具条 / 搜索条的高度。 */
    val ToolbarHeight = 42.dp

    /** 30dp：胶囊的高度（筛选、标签、搜索历史、工具条图标键）。 */
    val ChipHeight = 30.dp

    /** 26dp：区块标题行右侧附件胶囊的高度。 */
    val ChipSmall = 26.dp

    /** 58dp：底栏浮动胶囊的高度（与右侧独立搜索圆钮等高）。 */
    val NavBarHeight = 58.dp

    /** 268dp：底栏浮动胶囊的宽度上限（4 格每格 67dp，右侧留出独立搜索圆钮空间）。 */
    val NavBarMaxWidth = 268.dp

    /** 10dp：底栏胶囊与右侧独立搜索圆钮之间的水平间距。 */
    val NavBarSearchGap = 10.dp

    /** 70dp：底栏胶囊压在页面内容之上的高度（NavBarHeight + Spacing.md）。 */
    val NavBarOverlap = NavBarHeight + Spacing.md

    /**
     * 阅读器底部那一摞浮起面压在页图之上的高度，由信息行与底栏高度派生。
     * 由 `AppNavHost` 经 `LocalBottomBarOverlap` 下发给提示条让位。
     */
    val ReaderChromeOverlap = IconRow + Spacing.sm * 2 + Spacing.sm + ToolbarHeight + Spacing.md

    /** 48dp：分组选择行的最小高度（弹层里的分组列表）。 */
    val ListRowMin = 48.dp

    // ---------- 浮起元素 ----------

    /**
     * 1dp：**描边**的宽度。
     *
     * 零阴影下，浮起面与它压住的内容之间只能靠这一圈线分界 —— 底栏胶囊、
     * 右下角那几枚圆钮都是 `cardContainer` 底 + 这圈 `outlineVariant`。
     */
    val Stroke = 1.dp

    // ---------- 设置页 ----------

    /** 52dp：设置页单行的最小高度（去副标题后紧凑但不低于 48dp 触达下限）。 */
    val SettingsRowMin = 52.dp

    /** 32dp：设置行行首淡色圆形图标底的直径。 */
    val SettingsBadge = 32.dp

    /** 18dp：圆形图标底内图标的边长，与 IconRow 同档。 */
    val SettingsBadgeGlyph = IconRow

    /** 50dp × 30dp：胶囊开关轨道尺寸与 24dp 滑块直径。 */
    val SwitchWidth = 50.dp
    val SwitchHeight = 30.dp
    val SwitchThumb = 24.dp
    val SwitchThumbPressedWidth = 28.dp

    /** 12dp：粗胶囊滑块轨道高度与 20dp 滑块直径。 */
    val SliderTrackHeight = 12.dp
    val SliderThumb = 20.dp
    val SliderTickDot = 4.dp

    /**
     * 120dp：设置行右侧**当前值**的宽度上限。
     *
     * ⚠️ 该上限是标题栏可以使用 `weight(1f)` 的前提。当前值是行内唯一会自由变长
     * 且不带权重的元素，不限制宽度时，较长的取值（如完整路径）会将标题压缩至零宽。
     */
    val SettingsValueMaxWidth = 120.dp

    /** 72dp：设置页顶部信息卡右侧插画的边长。 */
    val InfoCardArtwork = 72.dp

    /**
     * 56dp：投稿者页头部的头像直径。
     *
     * 介于设置行图标底（40）与空态主视觉（64）之间 —— 它是页面头部的身份图，
     * 不是控件图标，也不是整屏主视觉。
     */
    val Avatar = 56.dp

    /**
     * 360dp：**账号登录卡**的宽度上限。
     *
     * 参照官方 App 的登录卡：小屏上整页宽的卡片会把两个输入框拉得过长、显得空；
     * 宽屏上收在这个宽度并居中。360dp 在 411dp 手机上仍接近满宽，平板才看得到收窄。
     */
    val LoginCardWidth = 360.dp

    /** 420dp：更新弹窗的宽度上限，与 [AboutDescMaxWidth] 同档，兼顾手机满宽与宽屏阅读舒适度。 */
    val UpdateDialogWidth = 420.dp

    /** 4dp：Markdown 无序列表实心圆点直径。 */
    val BulletDot = 4.dp

    // ---------- 缩略图与封面 ----------

    /** 92dp：列表行左侧缩略图宽度（按 CoverAspect 3:4 得约 123dp 高），三处列表行共用。 */
    val ThumbRowTall = 92.dp

    /** 阅读器合集两端「拉一下切话」的最大拉伸量。过它的 65% 松手才切 */
    val ChapterPullMax = 120.dp

    /**
     * 240dp：阅读器左侧**亮度滑轨**的最大高度。
     *
     * 它是浮层，上下要给两条控制栏让位（见 `BrightnessRail`）；矮屏（横屏）会按实际
     * 可用高度收窄，不会压到栏上。
     */
    val BrightnessRailMaxHeight = 240.dp

    /** 4dp：亮度滑轨的轨道粗细 —— 已填充段与未填充段同宽。 */
    val BrightnessTrack = 4.dp

    /** 16dp：亮度滑轨的圆钮直径。取 M3 `Slider` 的默认旋钮那一档。 */
    val BrightnessThumb = 16.dp

    /** 8dp：阅读器 AI 翻译气泡的圆角半径（对齐官方 `MtrOverlay.box.borderRadius`）。 */
    val MtrBubbleRadius = 8.dp

    /** 7dp：阅读器 AI 入口图标右上角的状态圆点直径（对齐官方 7×7 徽标）。 */
    val AiStatusDot = 7.dp

    /**
     * 详情页章节卡的宽度（封面 3:4，约 85dp 高）。一屏能露出四五张，
     * 整行比预览九宫格的一行还矮 —— 卡片只是选话的入口，不该和预览抢位置。
     */
    val ChapterCardWidth = 64.dp

    /** 章节目录每一行的缩略图宽（3:4，96dp 高）。参考截图里缩略图约占行宽三成，竖图取这一档等高 */
    val ChapterThumbWidth = 72.dp

    /** 112dp：详情页封面的宽度。 */
    val CoverDetail = 112.dp

    /** 124dp：详情页横向推荐行单张卡片宽度，手机一屏露出约 2.5 张以提示可横滑。 */
    val CardRow = 124.dp

    /**
     * 封面宽高比（宽 / 高）。**3:4** —— 与官方 App 实测一致。
     *
     * ⚠️ **2:3 会把封面左右各裁掉一截**（盒子比原图窄，`ContentScale.Crop` 按高度缩放、
     * 宽度溢出），而封面靠近左右边缘常有书名小字。3:4 把裁切转到上下，量也小得多。
     *
     * **全 App 唯一一份**（封面类）：网格卡片、列表缩略图、详情页封面、下载行、缓存行都用它。
     * 页图**不用它**，见 [PageAspect]。
     */
    const val CoverAspect = 3f / 4f

    /**
     * 页图宽高比（宽 / 高）。**和 [CoverAspect] 是两个值，不是一个疏漏。**
     *
     * 只给详情页的**内容预览九宫格**（`PreviewGrid`）用 —— 那里装的是正文扫描页，
     * 比例跟着原图（≈0.72）走。预览格裁掉边缘的代价比封面大得多：
     * 封面裁掉的大多是留白，页图裁掉的可能正是这一页要看的画面。
     */
    const val PageAspect = 0.72f

    /**
     * 133dp：列表行右栏的高度预算 = [ThumbRowTall] / [CoverAspect]。
     * 缩略图出血贴死在卡片左上角并决定最小高度；右栏三段布局（上下边距 16 + 最多 3 行标题 60
     * + 间距 8 + 胶囊 20 + 间距 8 + 底栏 16 = 128dp）与下载队列行（120dp）均压在此预算内。
     */
    val ThumbRowHeight = ThumbRowTall / CoverAspect

    /**
     * 4dp：进度条的高度（M3 `LinearProgressIndicator` 的默认轨道高）。
     *
     * 两种落法：
     * - **网格卡**：预留槽高。网格项按内容定高，**有没有进度都必须占位**，
     *   否则同一行里两张卡的底边会差 4dp。
     * - **列表行**：横铺在**卡片底边**上的那条线。它**不在内容流里**
     *   （挂在卡片那一层的 `Box` 上，`align(BottomStart)` + `fillMaxWidth()`，
     *   两端由卡片的 `clip` 收口），所以有没有进度都不影响行高。
     */
    val ProgressSlot = 4.dp

    /** 30dp：列表行尾动作按钮的高度（覆盖 M3 ButtonDefaults.MinHeight）。 */
    val ButtonRow = 30.dp

    // ---------- 角标 ----------

    /** 20dp：网格卡片封面上的角标 / 选中标记。 */
    val BadgeGrid = 20.dp

    /** 16dp：列表行缩略图与紧凑三列卡片上的角标。 */
    val BadgeList = 16.dp

    // ---------- 胶囊 / 标签 ----------

    /**
     * 200dp：**普通胶囊**文字的宽度上限。
     *
     * 搜索历史与详情页标签共用。超过就省略 —— 不设上限时一个长标签会把
     * 整行挤成一条，`FlowRow` 的折行也就失去意义了。
     */
    val ChipMaxWidth = 200.dp

    /**
     * 240dp：**分组名**的宽度上限（分组弹层里每一行的名字）。
     *
     * ⚠️ **和 [ChipMaxWidth] 是两个值，不是一个疏漏。** 统一的冲动在这里是错的：
     * 分组名最长可以到 `GroupNameDialog.MAX_GROUP_NAME` = **12 个汉字**，
     * 按这个倒推需要 230dp 出头；而 200dp 会在第 11 个字上开始省略，
     * 用户起的名字当场被吃掉一个字 —— 那是个可见的功能回归。
     *
     * 普通胶囊装的是标签和搜索词，长度不可控、也不需要完整显示；
     * 分组名是用户自己起的、会很在意它显示全不全。两者的约束不同，所以值不同。
     */
    val GroupChipMaxWidth = 240.dp

    // ---------- 锁屏输入 ----------

    /**
     * 64dp：锁屏里的**圆盘** —— 数字键盘的键，以及那枚「重试生物识别」。
     *
     * ⚠️ 九宫格的点**不用它**，见 [PatternDot]：两者铺在不同的棋盘上，
     * 共用一个值会让其中一边必然过大或过小。
     */
    val LockDisc = 64.dp

    /**
     * 40dp：九宫格每个点的直径。
     *
     * 九点按 [LockContentWidth] 铺成 3×3，格子 100dp —— 用 [LockDisc] 时点与点之间
     * 只余 36dp，九个盘连起来像一张网；40dp 之后点之间余 60dp，连线才是主角。
     * ⚠️ 视觉尺寸与**命中区**在这里是两回事：盘小不代表难点中，命中判定按格心距离算
     * （`PatternLock.nearestDot`），与这个值无关。
     */
    val PatternDot = 40.dp

    /** 12dp：数字密码的**已输入标记**圆点。它是读数不是输入目标，比 [LockDisc] 小得多。 */
    val PinDot = 12.dp

    /** 4dp：九宫格连线的粗细。线压在圆盘**下面**，只在两点之间露出那一段。 */
    val PatternLine = 4.dp

    /**
     * 720dp：锁屏（锁屏页与「启动密码」设置页）**完整版式摆得下**的最小窗口高度。
     *
     * 完整版式自上而下约 670dp：图标 64 + 标题 24 + 分段控件 32 + 提示区 56 + 圆点 12 +
     * 各段间距 68 + 键盘 402（每格 (300−16)/3 ≈ 95dp 的正方形 × 4 行）。
     * 低于这个高度（横屏最常见）那一屏进**矮屏档**：图标收一档、各段间距收一档、
     * 键盘与九宫格按给到的空间收格子 —— 不收的话最后一行会落到系统栏底下点不到。
     */
    val LockRoomyMin = 720.dp

    /**
     * 600dp：锁屏进矮屏档的**宽度**阈值。
     *
     * 这一屏是「整屏居中一块内容」（同空态骨架），窗口一宽就摊开：平板竖屏 711dp 下，
     * 键盘最下一行离拇指太远、按着别扭。宽到能放下**两个** [LockContentWidth] 就收紧。
     * ⚠️ 手机竖屏（约 411dp）够不着这个阈值，逐像素不变。
     */
    val LockWideMin = 600.dp

    /**
     * ⚠️ **输入区的高度上限不在这里** —— 它是「窗口高度 − 上面那一摞 − 余量」算出来的，
     * 见 `ui/lock/LockMetrics.kt` 的 `lockInputMaxHeight`。**不要写成窗口高度的比例**：
     * 那一摞在锁屏与设置页之间差一整个「图标 + 分段控件」，按比例算会让空间多的一屏
     * 白白缩一截（设置二级页上就是这么错的）。
     */

    /**
     * 300dp：锁屏上三样东西**共用的宽度上限** —— 数字键盘 / 九宫格 / 生物识别与密码的分段控件。
     *
     * 一处定死、三处对齐：平板与折叠屏展开后它们不会各宽一截。
     * 手机上这一档几乎是整屏宽（363dp 的屏去掉左右 16dp 之后余 331dp），
     * 键盘一行三个键因此是**铺满**的，不是挤在中间的一小块。
     */
    val LockContentWidth = 300.dp

    /**
     * 280dp：矮屏档下三样东西**共用的宽度上限**（见 [LockRoomyMin] / [LockWideMin]）。
     *
     * 300dp 下数字键的格子是 (300−16)/3 ≈ 95dp、圆盘 64dp，圆盘之间空出约 39dp ——
     * 平板上按着像隔了一个格子。窄一档之后格子 ≈ 88dp、缝收到约 32dp。
     *
     * ⚠️ **只改宽度、不改 [LockDisc]**：圆盘 64dp 是触达下限之上的那个值，
     * 收它是另一件事（会连着那枚重试圆盘一起变）。
     * ⚠️ 再窄就**挤了**：试过 260dp（格子 81dp），整块像被捏在一起，退回来了。
     */
    val LockContentWidthTight = 280.dp

    /**
     * 56dp：锁屏与启动密码设置页**提示区的固定高度** = [Spacing.xxl] × 2。
     *
     * 有没有错误都一样高 —— 否则出错时下面那排圆盘会跟着上下跳。
     */
    val LockHintHeight = Spacing.xxl * 2

    // ---------- 主题设置页 ----------

    /** 36dp：色板预览圆点的直径。 */
    val Swatch = 36.dp

    /** 148dp：主题设置页顶部迷你手机模拟屏的宽度（约 9:16 竖屏比例）。 */
    val ThemePreviewWidth = 148.dp

    /** 264dp：主题设置页顶部迷你手机模拟屏的高度（约 9:16 竖屏比例）。 */
    val ThemePreviewHeight = 264.dp

    // ---------- 关于页 ----------

    /** 80dp：关于页顶部应用图标边长。 */
    val AboutLogo = 80.dp

    /**
     * 420dp：「关于」页那段居中说明的宽度上限（同样取自 `_AboutHero` 的
     * `ConstrainedBox(maxWidth: 420)`）。
     *
     * 不设上限的话，宽屏下这段说明会横铺满整个内容区（≤720dp），一行字太长读着累。
     */
    val AboutDescMaxWidth = 420.dp

    // ---------- 宽屏 ----------

    /**
     * 720dp：宽屏下**内容区**的宽度上限（`ui/common/ContentFrame.kt`）。超过就居中留白。
     *
     * 取 720 而不是贴着 840 那条档位线：10 寸横屏约 1280dp，扣掉左侧导航栏与页面边距后
     * 仍有 1100dp+，不限宽的话网格 4 列每列会被拉到 260dp、列表行一行铺满 1200dp ——
     * 缩略图和文字之间空出一大片。720dp 下 4 列每列约 166dp，与手机 2 列同档。
     *
     * ⚠️ 手机竖屏（约 363dp）下这个值大于屏宽，`widthIn` 无操作 —— 窄屏逐像素不变。
     */
    val ContentMaxWidth = 720.dp

    /**
     * 80dp：宽屏下**左侧导航栏**的宽度。
     *
     * 出处是 M3 Compose 版 `NavigationRailCollapsedTokens.NarrowContainerWidth`
     * （落成 `widthIn(min = 80.dp)`；Expressive 档是 96dp，本项目不用）。
     *
     * ⚠️ 它同时是内容区的让位量 —— 栏在 `Row` 里占位、内容靠 `weight(1f)` 让开，
     * **不需要**额外的 CompositionLocal。这与底栏胶囊相反：那个是浮层，让位量走
     * [NavBarOverlap] 下发。
     */
    val NavRailWidth = 80.dp

    /**
     * 80dp：导航栏里**一个条目**的高度。
     *
     * ⚠️ **不是 M3 的 64dp**（`NavigationRailBaselineItemTokens.ContainerHeight`）。
     * 条目在这条栏里是**竖的**（宽 < 高，见 [NavRailItemWidth]），这样选中胶囊才能
     * 既铺满整格又是竖长条 —— M3 那个 80×64 的横格子里两件事做不到一起。
     * ⚠️ 指示器的竖向位移按它算（`条目高 × 选中下标`）。
     */
    val NavRailItemHeight = 80.dp

    /**
     * 64dp：导航栏里**一个条目**的宽度。栏宽 [NavRailWidth] 80dp，所以左右各留 8dp。
     *
     * ⚠️ 选中胶囊与它**同尺寸**（铺满整格）—— 不再单独给指示器一个宽度。
     */
    val NavRailItemWidth = 64.dp

    /**
     * 155dp：**网格卡片的最小宽度** —— `GridCells.Adaptive` 的阈值。
     *
     * ⚠️ **这个值反过来就是「卡宽」**（列数 ≈ 可用宽 / 阈值），所以不能按
     * "设计上想要多宽的卡"拍，得由**最窄的目标机型**反推：360dp 手机上内容区
     * `360 − 页边距 32 = 328dp`，两列时卡宽 `(328 − 列距 8) / 2 = 160dp`。
     *
     * ⚠️ **但要再低一档，不能直接取那个卡宽。** `Adaptive` 是整数除法
     * （`maxOf((可用 + 列距) / (阈值 + 列距), 1)`，见 `LazyGridDsl.kt`），
     * 阈值贴着卡宽正中时，**窄 1dp 的机型就掉成单列**。
     * **踩过**：`5df9829` 取 165dp（比它自己的卡宽还高），360dp 手机整个变单列；
     * 取 160 在 361dp 的手机上也只余 0.3%（4px）。
     *
     * 宽了多排、窄了减列，卡片始终落在这一档附近：平板两个档的可用宽被
     * `contentFrame` 收在 679 / 688dp，都是 4 列、卡片约 164dp ——
     * 而不是像按档写死列数那样在 711dp 上把卡片拉到 340dp。
     *
     * ⚠️ **列数与导航分档是两件事**，别用 `LocalWindowWidth` 去决定列数 ——
     * 平板竖持走的是手机端导航（底部胶囊），但它的网格仍然该多排几列。
     */
    val GridCardMin = 155.dp

    /**
     * 128dp：首页分组两排网格的单卡目标宽度。
     * 手机保底 3 列（2x3 = 6 本），平板限宽后落到 5 列（2x5 = 10 本，刚好排满接口返回条数）。
     */
    val HomeGridCardMin = 128.dp

    /**
     * 340dp：**列表行的最小宽度** —— 列表视图分列的阈值。
     *
     * 手机单列时的行宽（内容区 363 − 页边距 32 约 331dp，留一点余量）。
     * 与 [GridCardMin] 同一个思路：按可用宽度分列，不跟导航分档。
     *
     * ⚠️ 名字里带 `Width` 是为了避开已有的 [ListRowMin]（那是分组选择行的**高度**）。
     */
    val ListRowMinWidth = 340.dp

    // ---------- 沉浸式视图 ----------

    /** 460dp：首页沉浸式精选轮播的竖屏高度（含状态栏出血区）。 */
    val ImmersiveHomeHeroHeight = 460.dp

    /** 380dp：首页沉浸式精选轮播的宽屏高度上限。 */
    val ImmersiveHomeHeroHeightWide = 380.dp

    /** 440dp：详情页沉浸式头图的竖屏高度（含状态栏出血区）。 */
    val ImmersiveDetailHeroHeight = 440.dp

    /** 360dp：详情页沉浸式头图的宽屏高度上限。 */
    val ImmersiveDetailHeroHeightWide = 360.dp

    /** 6dp：沉浸式轮播分页指示点直径。 */
    val HeroDotSize = 6.dp

    /** 18dp：沉浸式轮播当前页指示胶囊宽度。 */
    val HeroDotActiveWidth = 18.dp
}
