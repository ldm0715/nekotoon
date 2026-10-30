# UI / UX 设计规范

本项目现行有效的视觉规则。**代码中的 token 定义是唯一事实来源**
（`ui/theme/` 下 `Palette` · `Colors` · `Shape` · `Sizes` · `Spacing` · `Type` · `Motion`）。
页面内不得书写 dp / sp 字面量，一律从 token 取。

样式参照实现是 `AVBox/`（Compose 版 TVBox）；**动效**的参照实现是 **FlClash 0.9.0**
（Flutter 写的代理客户端，`office/` 下那个 APK 就是它）。两者都**读源码，不目测截图**。
⚠️ FlClash 是 Flutter，它的实现**不能照搬**，只能把参数翻译成 Compose 原语 —— 见 §六。

---

## 一、基础尺度

### 间距 `Spacing`（全部 4 的倍数）

| 值 | 用途 |
|---|---|
| `hairline` 2dp | 同组内相邻卡片的缝隙（替代分割线） |
| `xs` 4dp | 图标与紧邻文字 |
| `sm` 8dp | 同一组内的元素间距 |
| `md` 12dp | 卡片内边距（紧凑） |
| `lg` 16dp | **页面左右边距** / 卡片内边距（常规） |
| `xl` 24dp | 区块之间 |
| `xxl` 28dp | 设置页分组之间 |

### 尺寸 `Sizes`

- **控件上的图标只有四档**：行内 16 / 行首 20 / 工具栏 24 / 封面占位 32。
  空态**图形**不在四档里 —— 它是那一屏的主视觉，走 `EmptyArtwork` 64dp，见第七节。
- 触达下限 `TouchTarget` 48dp；工具条 / 搜索条高 48dp；胶囊高 32dp（**标题行右侧那颗附件胶囊 28dp**）；
  列表行尾按钮高 32dp（胶囊）。
- 底栏胶囊 64dp；设置行最小高 64dp；分组选择行最小 52dp。
- 设置行圆形图标底 40dp / 内部图标 22dp；设置行右侧当前值限宽 120dp。
- 列表行缩略图宽 100dp（高 133dp）；详情页封面 126dp。
- **作品轮播卡**（`ui/common/AlbumCarousel.kt`，首页「推荐」与详情页「热门推荐」共用）：
  正中一张完整卡片，两侧各露邻卡一角。
  ⚠️ **这一行收在页面边距里**（`Spacing.lg`，**组件自己加**，调用方不要再留边）——
  与搜索框逐像素对齐。它**不通栏**：通栏是为了让窥视露到**屏幕**边缘，而宽屏下内容列被
  限宽居中、行缘根本不是屏幕边缘，通栏只会让它比同页其他块宽出两个页边距（真机报障过）。
  分档**按这一行的可用宽度**（`Sizes.CarouselWideMin`
  = 600dp，不是 `LocalWindowWidth` —— 同网格列数，卡片尺寸跟着可用宽度走）：
  - **窄屏**（行宽 < 600dp）：两侧各露**行宽 28.5%**，卡片宽 = 行宽 − 2 × 28.5%
    （行宽 331dp 时约 142dp）—— 与网格卡同档，**一屏 3 张**。
  - **宽屏**（行宽 ≥ 600dp）：**一屏 5 张**均分，卡片 = (行宽 − 4 × 卡间距) / 5
    （600dp 约 114dp、平板竖持 679dp 约 129dp、平板横屏 688dp 约 131dp）。
    ⚠️ 这一档**按张数算、不按比例** —— 卡间距是固定 8dp，纯比例会让最外侧那张压不进行宽，
    边上多出一条第 6 张的缝。
  侧卡压一层**页面底色**的遮罩（最大 55%，这是 §二「封面叠加物用固定黑白」那条的例外，
  理由见那里）；**窄屏再缩到 0.85，宽屏不缩**。
  ⚠️ 宽屏不缩的理由：缩放绕**内缘**收，收缩量（0.15 × 卡宽 ≈ 20dp）全落在卡片外侧 ——
  窄屏每侧只有一层邻卡，看不出来；宽屏摆 5 张时「邻卡 → 第二张」的缝变成 8 + 20dp，
  与「中央 → 邻卡」的 8dp 疏密不匀。
  ⚠️ 窄屏的窥视比例调**小**卡片会变**大**，两个方向是反的；改这个值先反推目标卡片宽度核对一遍。
  ⚠️ 侧卡**只有缩放与遮罩，没有 `rotationY`、没有透视** —— 别去补立体旋转，
  那会同时动到圆角裁剪与点击热区。
  ⚠️ 它比横向横行**高一截**（窄屏约 291 对 220dp），一屏能扫到的本数也少。详情页「热门推荐」用它
  是**拿扫视效率与页面长度换形态一致性**，不是排版上的更优解 —— 想把那一块收回去，
  改 `RecommendRow` 一处即可，别动轮播本身的比例。
- 角标：网格 22dp / 列表 16dp。胶囊文字限宽 200dp；分组名限宽 240dp。
- 色板圆点 40dp。
- 图标键（`ui/common/Buttons.kt` 的 `IconButtonSurface`）：**圆形**，工具条上 32dp 直径
  （取 `ChipHeight`）、浮起舱里 48dp（取 `TouchTarget`）；两者的底与描边同源，浮起面的描边 1dp。
  （圆形是 M3 对图标键的定义 —— `IconButtonDefaults.shape` 就是 `CircleShape`。）
- 锁屏的**圆盘**（`ui/lock` 的 `LockDisc`）：数字键与「重试圆盘」64dp；九宫格九点 40dp ——
  九点铺在 300dp 的盘上，同尺寸会让九个盘连成一张网、连线反而看不见。数字键盘**一格按屏宽
  平分**、圆盘在格心（格取正方形，横竖才用得上同一个间距）。
  ⚠️ 以上是**常规档**。下面是**矮屏档**（`ui/lock` 的两个屏共用一套，条件是
  `高度 < Sizes.LockRoomyMin`(720dp) **或** `宽度 ≥ Sizes.LockWideMin`(600dp)）——
  **只收两样**：
  - 三者共用的宽度上限收到 `LockContentWidthTight`(280dp)：格子 95 → 88dp、
    圆盘之间 39 → 32dp。
  - 键盘 / 九宫格再要一个**高度上限** = 窗口高度 − 上面那一摞 − 余量
    （`ui/lock/LockMetrics.kt` 的 `lockInputMaxHeight`；那一摞由调用方按自己的子项加起来）。
    格子边长取「列宽平分」与「高度平分成四行」里更紧的那个，圆盘再按格子边长封顶。
  ⚠️ **图标与各段间距不跟着收**（试过，整屏挤成一团，退回来了）；高度上限也**不能写成
  窗口高度的比例** —— 那一摞在锁屏与设置页之间差一整个「图标 + 分段控件」，按比例算会让
  空间多的那一屏白白缩一截。
  两个触发各有理由：**不够高**是塞不下（横屏下不收，这一屏约 670dp 高、比 666dp 的窗口
  还高，居中后最后一行压在系统栏上点不到），**够宽**是摊太开（平板竖屏 711dp，
  最下一行离拇指太远）。手机竖屏（约 411dp）两个都够不着，逐像素不变。
- 列表工具条：32dp 的控件在 48dp 的行里居中，**上下各留 16dp** —— 上面 8dp 在工具条自己
  （`ListToolbar` 的 `padding(top = sm)`），下面 8dp 在列表的顶部 `contentPadding` 里。
  ⚠️ 两边分着给，别把下面那 8dp 也挪进工具条：那样内容会被**永久**推下去 8dp，而不是
  留出一段可滚动的留白。
- 工具条左侧的取值 chip 是**一串**，多枚时**平分**这段宽度（每枚外面包一层
  `weight(1f, fill = false)`）。⚠️ `fill` 必须 `false` —— 写成 `true` 两枚会各撑成半根
  通栏柱子；`false` 才是「短的按内容收着、长的在自己的份额里省略号」。
  目前只有搜索页是两枚（类型 / 语言），同一排上它们**同档尺寸、同一种底**，没有主次。
- **封面宽高比 `CoverAspect` = 3:4**（与官方 App、`/data/t/` 缩略图一致），全 App 封面唯一一份。
  详情页内容预览九宫格用 `PageAspect` 0.72（正文扫描页，与封面是两个值）。

### 窗口宽度分档（宽屏适配）

分档只有一个来源：`ui/theme/WindowSize.kt`。`NekoToonTheme` 读一次窗口宽度、经
`LocalWindowWidth` 下发；**页面里不许写 `screenWidthDp` 比较**（`LayoutGuardTest` 扫源码守着）。

**只有两档。**

| 档 | 阈值 | 典型设备 | 内容宽度上限 |
|---|---|---|---|
| `COMPACT` | < 840dp | 手机竖屏、**平板竖持**（约 711dp）、手机横屏（约 740dp） | 720dp（窄屏下大于可用宽，无操作） |
| `EXPANDED` | ≥ 840dp | 平板横屏（约 1138dp） | 720dp |

⚠️ **阈值是 840，不是 600** —— 平板**竖持**刻意落回 `COMPACT`：竖着拿的平板就是一台大手机，
再给它单独一套（三列网格 + 侧栏）只是多一种形态要维护。代价是 6.7 寸手机横屏（约 914dp）
也会拿到左侧导航栏，那一档可接受。

- ⚠️ **分档只管「形态」，不管「尺寸」。** 跟着档走的只有三样：导航形态（底部胶囊 / 左侧栏）、
  阅读器对开、详情页两栏。**网格列数、列表分列、轮播张数一律按可用宽度自适应** ——
  `GridCells.Adaptive(Sizes.GridCardMin)` / `ListColumns`（`Sizes.ListRowMinWidth`）/
  `Sizes.CarouselWideMin`。那一类按档写死会在 711dp 的平板上把卡片拉到 340dp：
  平板竖持走的仍是手机端导航，但它早就该多排两列了。

  ⚠️ **`GridCardMin` 反过来就是「卡宽」，而且必须取在手机两列卡宽之下一档。**
  `Adaptive` 是整数除法（`maxOf((可用宽 + 列距) / (阈值 + 列距), 1)`），列数 ≈ 可用宽 / 阈值：
  阈值一旦高过最窄机型的卡宽，那个机型就**整个掉成单列**。
  360dp 手机两列时的卡宽只有 `(360 − 32 − 8) / 2 = 160dp`，阈值取到它附近时，
  再窄 1dp 的机型就翻过去了 —— `5df9829` 取 165dp 时 360dp 手机上**变单列**（真机报障）。
  **改这个值按「最窄机型的卡宽 − 一档」反推，别按"想要多宽的卡"拍。**
- **两种限宽，语义不同，别混用**：
  - `Modifier.contentFrame()`（`ui/common/ContentFrame.kt`）—— **内容**限宽、**居中于整屏**，
    节点仍满宽、底仍铺满。给 tab 层用（两侧是页面底色）。
    ⚠️ 居中基准是**整屏**，左侧导航栏（`LocalContentStartInset`）只是内容的**下限** ——
    导航栏是浮层，**不参与居中**。按「扣掉导航栏那一截」居中会让内容整体右偏半个栏宽
    （1138dp 上偏 52dp，而两侧本来就该留一样的白 —— 踩过）。
  - `pageChrome()`（`ui/nav/PageChrome.kt`）—— 同样走 `contentFrame`，**整页含底一起收窄**
    并居中。给二级页用：宽屏下二级页就是一块内容区，**两侧露出下面的 tab 层**。
    ⚠️ 别改成 `wrapContentWidth`：它只在入参 min 约束大于内容宽时才居中，而 `NavHost`
    给的是 `[0, max]`（min = 0），页面会贴左。
- 弹层（`ModalBottomSheet`）**不需要任何对齐修饰** —— 它是独立 window、本来居中于**整屏**，
  而内容现在也居中于整屏，两者天然对齐。
  ⚠️ 曾经有个 `Modifier.sheetAlign()` 补左侧内边距（那时内容区按「扣掉导航栏」居中），
  已经连同 13 个调用点删掉，别再加回来。
- **轮播卡跟着行宽缩放，没有绝对宽度上限。** 试过加绝对上限，结果窥视区反过来比卡片
  还宽 ——「两侧的空隙大过中间那本」。这个组件卖的就是「一张主视觉 + 两侧**可预期**的露出」，
  比例一破就不成立。⚠️ 宽屏那一档**不是靠上限收的，而是改张数**（3 → 5，见 §一）；
  按比例缩到 0.43 以下的卡片在宽屏上就是 290dp 起，一屏只扫得到两本半。
- 阅读器在 `EXPANDED` 下把「单页」自动升成对开（`effectiveReaderMode`，纯渲染层派生，
  **不进 `ReaderUiState`**）。`COMPACT` 不提升。
- ⚠️ **`COMPACT` 必须与加宽屏支持之前逐像素一致**（`WindowSizeTest` 钉着阈值边界）。
- ⚠️ 真机教训：**宽屏不要靠加列来「利用」空间。** 这套适配只做三件事 —— 换导航形态、
  内容限宽居中、阅读器对开。列数与卡片尺寸在任何档位下都不动。

### 动效 `Motion`

1. 位移 / 尺寸 / 缩放 → **spring**：`Spatial`(0.9/MediumLow 默认) · `Snappy`(1.0/Medium 小元素) ·
   `Settle`(0.82/Low 展开收起、底栏升起) · `Flight`(共享元素) · `Floor`(阅读器进出)。
   `Settle` 也管**容器高度跟着内容变**：`Modifier.animateContentSize(Motion.settleSize)`
   （阅读设置弹层切段就是这一例 —— 不补的话弹层顶边是瞬间跳过去的）。
2. 透明度 / 颜色 → **tween**：`fade()`。时长 `Instant` 80 / `Fast` 160 / `Medium` 240 / `Slow` 320。
3. 跟手拖拽 → **不用任何 spec**（pager 拖动、sheet 拖拽、pinch/pan）。松手吸附才用 spring。

不做动画的场景：阅读器纵向 seek、进度条拖动中的页码、**配色切换**（种子色 / 配色风格 /
界面风格）。⚠️ **深浅色切换有动画**：从主题页「主题模式」触点做圆形展开 / 收回
（`Motion.Duration.Reveal*` + `Easing.Reveal*`），机制见 §六「转场」最后一条 ——
那是**快照位图的圆形裁剪**，不是逐 token 的颜色过渡。

⚠️ **光"用了弹簧"不够 —— 档位才是关键 ★**

弹簧只有两个自由度，手感全由它们决定。调之前先认清说的是哪一个：

| 旋钮 | 管 | 往哪调 |
|---|---|---|
| `stiffness` 刚度 | **软 / 硬**（多快收住） | 越小越**软、越慢** |
| `dampingRatio` 阻尼 | **弹 / 不弹**（过冲量） | 越接近 1 越**不弹** |

2026-10-14 的教训（底栏那颗选中胶囊）：原本走 `Snappy`（阻尼 1.0，**过冲恒为 0**），
用户说「没有弹簧的感觉」；我把阻尼降到 0.6、**刚度却留在 `Medium`(1500)**，用户又说
「太硬太快」。**「弹」不等于「柔」** —— 最后定在 `dampingRatio = 0.75 + StiffnessLow`，
用户确认「这版对了」。

**改任何「整块东西移过去」的动效，从「低刚度 + 高阻尼」起步**（软、慢、收尾极轻回落）。
⚠️ `Spatial`(0.9 / MediumLow) 是**默认档，不是最优档**；`Medium` 及以上基本都偏硬。

### 按压反馈（简洁档）

- 唯一来源 `ui/theme/PressFeedback.kt` 的 `PressIndication`（`IndicationNodeFactory`）：
  draw 阶段把内容按短边最多缩 6%（每边 3dp 封顶）+ 7% `onSurface` 高光；
  按下 `Motion.pressIn`（1.0 / 1400），松手 `Motion.pressOut`（0.62 / 420）。
  参数取自 NeriPlayer 的 `CleanPressIndication`，全部在绘制期完成，不重组 / 不重新布局。
  ⚠️ **高光画在缩放之外、节点原尺寸**，形状由外层 `clip` 决定。画进缩放里会跟着缩小，
  方角落到圆角裁剪的内侧，表现为「比底色小一圈的方角色块」。
- 裸 `clickable` / `combinedClickable` 由 `LocalIndication` 自动接管。M3 的 `Button` /
  `FilterChip` / `ToggleButton` 内部**显式调 `ripple()`**，`LocalIndication` 够不着 ——
  它们只能由包装件自己接 `MutableInteractionSource` + `Modifier.pressScale`，并用
  `CleanRippleScope` / `cleanRippleConfiguration()` 把水波纹设成透明。
- ⚠️ 不要用 `pointerInput` 实现按压反馈：IndicationNode 只负责画，不参与命中。

页面转场用 `MaterialTheme.motionScheme`，页内小元素用 `Motion` 手写 spec — **两套并存，不要统一**。

---

## 二、全局颜色规范

- 整套配色由**种子色派生**（MaterialKolor），明暗各一套。来源二选一：
  `CUSTOM`（自选种子色 + 九种风格）/ `SYSTEM`（系统动态取色，Android 12 以下回落默认种子色）。
  默认 `CUSTOM` + `#528AD2` + `TonalSpot`。
- **Material 档的任何来源中性族都必须过 `remapNeutrals`**，彩度固定 6，明度固定档位：

| 语义 | 槽位 | 浅色 tone | 深色 tone |
|---|---|---|---|
| 页面底 | `background` · `surface` · `surfaceContainerLowest` | 95 | 6 |
| 卡片 | `surfaceVariant` · `surfaceContainerLow` · `surfaceContainer` | 100 | 12 |
| 抬升面 | `surfaceContainerHigh` · `surfaceContainerHighest` | 97 | 17 |
| 设置卡 | `surfaceBright`（扩展属性 `cardContainer`） | 100 | 24 |

- ⚠️ **简洁档不走 `remapNeutrals` 的「种子色相 + 彩度 6」**。整套中性族换成固定灰
  （NeriPlayer `CleanTheme.kt` 的值），只向 `primary` 偏 **1%（深色 1.6%）**。
  否则选一张暖色卡，页面底 / 卡片 / 胶囊会整屏泛米黄（真机报过）。
  页面底在任何预设色下都是中性，强调色只落在可交互元素上。见
  `ui/theme/CleanPalette.kt` 的 `forUiStyle`。
  浮起面（`surfaceBright` = `cardContainer`）取 `containerLow`：底栏、胶囊、图标键
  与内容卡同档，层次交给页面底与描边。
  ⚠️ **`surfaceTint` 必须置空**：玻璃的染层读它。留着强调色的话，搜索框、图标键、
  标签、顶栏按钮这些玻璃面全会被色卡点缀成暖色（「部分简洁、部分 Material」）。
  简洁档只有**选中**的前景与描边用强调色，未选中的控件一律中性。
  装饰性的强调色（区块标题竖线 `SectionHeader`、`SectionTitle` 的行首图标、
  「查看全部」入口）走 `decorationAccent()`：简洁档返回 `onSurfaceVariant`。

- **M3 组件的默认容器色不能直接抄。** `surfaceContainerHigh` / `surfaceContainerHighest`
  是 M3 给「带 elevation 的面」用的 —— 它靠 `tonalElevation` 在上面叠 `surfaceTint` 才抬得起来，
  而本项目零阴影，这一档既不抬升（浅色 97 对页面底 95，只差 2 档）也不跟配色（中性族被
  `remapNeutrals` 钉死）。浮起面 / 控件底一律 `cardContainer` + `outlineVariant` 描边。
- **全项目零阴影**：层次只靠明度差。禁止 `elevation` / `tonalElevation`
  （后者会把 `surfaceTint` = primary 染上来）。
  **唯一例外是液态玻璃**：`Modifier.appGlass`（`ui/theme/Glass.kt`）画的面自带一圈高光边
  与外阴影 + 内阴影，那是参照实现 AVBox 的 `glassSurface` 的形态。玻璃由主题页里
  一个**默认关**的开关控制，关着时全部退回本文档其余规则描述的样子。

### 液态玻璃

- **唯一入口 `Modifier.appGlass(shape, bodyColor, backdrop, minDimension)`**（`ui/theme/Glass.kt`）。
  任何页面都不得直接调 `drawBackdrop` / `blur` / `lens`。
- 三种落法：**有源层**（真模糊，玻璃底下必须压着会滚动的内容）／**空源层**（玻璃壳，
  浮在已处理过的内容上的小件走这条）／**开关关着或 Android 12 以下**（退回 `bodyColor`
  不透明那一档，也就是改造前的观感）。
- **锁屏那几个圆盘也走空源层**（数字键 / 九点 / 重试圆盘，`ui/lock` 的 `LockDisc`）：
  那一屏底下只有页面底色、没有可模糊的内容，玻璃的观感全来自体色 / 高光边 / 内外阴影 ——
  正是「玻璃壳」这一档的用途。九点因此从 `Canvas` 搬到了组合层（玻璃是修饰符，画不进
  `Canvas`），连线仍留在 `Canvas` 里当第一个孩子。⚠️ 密码那排 12dp 的小圆点**不上玻璃**：
  边饰缩放的下限是 0.5，那么小的面上会读成两个同心圆。
- ⚠️ **空源层只跑 `blur()`**：`vibrancy()` 会给 `blur()` 铺好一个已存在的 `renderEffect`，
  于是 `blur()` 走 `edgeTreatment != Clamp || renderEffect != null` 那一支，把 **`padding`
  撑成模糊半径**（默认 20dp）。而 `padding` 决定源层被放大到「节点 + 2×padding」再整体画出来 ——
  **凭空多出一圈绘制范围**（表现为面上多一圈贴着内容的矩形线）。`lens()` 同理（空源层没得可折射）。
  **但 `blur()` 必须留着**：换配色时玻璃能不能及时重绘就靠它每次生成的新 `RenderEffect`。
- ⚠️ **体色 / 染层颜色必须在绘制期按快照状态读**（`rememberUpdatedState(...).value`），
  不能只用闭包捕获。库里那四个节点只有 `DrawBackdropNode` 保留了 `shouldAutoInvalidate`
  默认的 true，**绘制期读状态是 Compose 保证的失效路径**（值一变只失效绘制、不重组）——
  这是玻璃跟着配色走的唯一可靠办法。只捕获值时的症状是「换了配色玻璃还是旧色，点一下才变」。
- **合成的四项参数照抄 AVBox，不自己调**：体色 `surfaceBright @45%`、外阴影 8dp 黑 8%/16%、
  内阴影 4dp 翻**下缘** `alpha 0.3`、高光 `-90°` 方向光。逐条的理由：
  - 内阴影的 `offset` 要**取负**（`GLASS_THICKNESS_DP`）：库里默认是 `+radius`，而节点是
    「填满形状 → `translate(offset)` → `BlendMode.Clear` 挖掉」，月牙落在平移的**反方向** ——
    默认值把暗带放在**上缘**，与那条向**下**投的外阴影方向相反。`alpha` 是乘在 `color`
    （默认仅 `Black@0.15`）之上的图层不透明度，原来的 0.1 实际只有 1.5% 黑、等于没画。
    ⚠️ **这一档不要再往上调**：AVBox 到 12% 黑时用户报「下半部分有很明显的偏色阴影」
    （黑压在带色的玻璃底上，把玻璃自身的色相压出来），本项目还多一层 `GLASS_TINT_ALPHA`
    染色，更容易带出底色。
  - **方向性高光默认只给有源层**：`Highlight.Ambient` + `HighlightStyle.Ambient(intensity, angle)`
    配 `GLASS_LIGHT_ANGLE = -90`（正上方受光 —— 亮上缘、下缘无暗线）。小件继续
    `Highlight.Default`：空源层的件普遍 32dp，环宽缩到约 1px、受光段只占环上约 1/4 周，
    那里读出来是「一个受光的球」而不是「一圈镶边」。判据与下面那条边饰缩放同源。
    ⚠️ 换 style 会一并换 `blendMode`（`Default` 是 `Plus`、`Ambient` 是 `SrcOver`），照搬 AVBox。
    设置页那个三档分段（`GlassHighlight`）改的就是这一条的范围。
  - **折射的两个参数不是一回事**：`lens(refractionHeight, refractionAmount, …)` 第一个是
    **衰减深度**、第二个才是**位移量**。传同值会让变形铺满整个控件（30dp 在 64dp 高的底栏上
    占 47%），只剩「整体糊」、读不出透镜环。现在取 `GLASS_REFRACTION_DEPTH_RATIO` = 0.4
    并开 `depthEffect`。
  上面四项都是**写死的常量**（AVBox 那边同样是 `const`）。设置页能动的有：「模糊 /
  扭曲 / 通透度」三根滑杆、「边缘色散」一个开关，以及「方向性高光」的两档。
  - **通透度**调的是**体色**的浓淡（`0.5` = 恒等点，有 `GlassConfigTest` 锁死，
    染色层跟体色一起缩）。
  - **色散** AVBox 默认开、本项目默认**关**（7 倍纹理采样 + 另一个 shader key，
    按「代价只应该由主动打开它的用户付」那条取反）。
  - **方向性高光**（`GlassHighlight`：对称 / 仅大面）调的是**作用范围**，
    强度与角度仍写死。默认「仅大面」= 只给有源层，理由见上。
    ⚠️ 两档的名字都要写出来，不要收成一个开关 —— 「关」等于什么，光看一个开关读不出来。
- **边饰按短边等比缩放**（`GlassEdgeReference` = `Sizes.TouchTarget` = 48dp）：
  高光边 / 外阴影 / 内阴影在参照实现里是绝对尺寸，只有 ≥ 48dp 的面才原样用；
  更小的面（32dp 的图标键）必须把 `size` 传进 `minDimension`，否则会读成两个同心圆。
  内阴影的 `offset` 也跟 `radius` 一起缩 —— 它决定月牙的最大厚度（绝对 4dp 在 32dp 面上
  占掉 1/8 高，会变成「上半部分整体发灰」而不是「下缘一条厚度感」）。
- ⚠️ **已知缺陷：滚动容器里的玻璃件，滑到顶 / 底继续滑时会丢边饰**（高光边、外阴影、内阴影一起消失，
  停下才回来）。**病因是过滚动，不是容器、也不是图层复用** —— Android 12+ 的下拉拉伸把滚动容器的
  内容录进一个 `RenderNode`，这次录制会丢掉玻璃里所有靠子图层画的部分。玻璃的**体**是直接画的，
  所以只剩一层平色。
  固定表头里的玻璃件（工具条 chip、搜索历史）没有过滚动，**永远不丢**；这解释了为什么它们看着正常。
  ⚠️ 已经试过且**无效**：换滚动容器、给玻璃叠图层（`appGlass` 里那句 `graphicsLayer()` 就是为此加的，
  保留只是常态开销）、把整块玻璃 `CompositingStrategy.Offscreen` 拍平（反而多一层糊底）。
  **不要再往「容器是哪个」和「图层复用」两个方向查。** 唯一没试过的是改 `libs/backdrop`
  让三个边饰节点不走子图层 —— 硬骨头是外阴影用 `BlendMode.Clear` 挖空内部，
  那个混合模式必须待在隔离图层里。在此之前接受它。详见 `ui/theme/Glass.kt` 的 `appGlass`。
- **体色带一点配色**（`surfaceTint` 淡淡叠在中性底上）。玻璃是全 App 唯一会大面积铺开的面，
  用中性族槽位的话换「配色风格」它纹丝不动 —— 同 `SettingsValueBadge` 那条注释记的坑。
  用 `surfaceTint`（= 强调色）而**不是** `secondaryContainer`：后者是底栏「选中 tab」指示器的
  颜色，撞上就分不出选中态了。
- API 门槛：模糊要 **31**、折射（AGSL）要 **33**。minSdk 26 —— 低于 31 整块退成实心。
- 底层是一个**本地 vendor 的库**（`libs/backdrop/`，fork 自 `io.github.kyant0:backdrop`）。
  它的版本约束与**六处对上游的偏离**见 `libs/backdrop/build.gradle.kts` 头部，**不要顺手升级**。
  ⚠️ 那份清单的编号只对它自己有效 —— AVBox 的清单编法与它不同（少我们的第 4 处），
  对上游时不要按编号对表。
- **给玻璃面让位**：`Surface` 的 `color` / `border` 要用 `glassSolidColor` / `glassSolidBorder`
  包一层，否则不透明底会画在玻璃之上（玻璃在修饰符链外侧）。
- ⚠️ **别把玻璃挂在 M3 的「可点击 `Surface`」上**：那些带 `onClick` / `selected` / `checked`
  的重载内部会插一个 `minimumInteractiveComponentSize()`（M3 `Surface.kt` 里**只有非点击的
  那个不插**），而它量的是 `max(内容, 48dp)` **并把这个撑大后的尺寸报给上层** ——
  玻璃在它之外量到 48dp、它自己的底色在它之内量到真实尺寸，短边小于 48dp 的面上就画出
  **两个同心圆**（`IconButtonSurface` 踩过，首页搜索胶囊缩到 32dp 时又踩过一次）。
  正解是「不带 `onClick` 的 `Surface` + 自己挂手势」，同第五节第 4 条。
  ⚠️ **面的尺寸会跨过 48dp 的尤其要查** —— 一直是 48dp 的面看不出问题，缩下去才现出来；
  而且 MIS 把它撑大的同时还会**把内容居中**，落点要补回那一圈，可见的边缘才落在页面竖线上。
  `FilterChip` 这种绕不开的（它自己就是那个 `Surface`），把它的 MIS 关掉
  （`LocalMinimumInteractiveComponentSize provides 0.dp`）—— ⚠️ **48dp 的槽位必须由
  provider *之外*的一个 MIS 提供**，写进里面会一起失效（按钮会挤成一排，踩过）。
- **玻璃面「选中 / 生效」不填色，改画一圈强调色的细边**（`primary` + `Sizes.Stroke`，见
  `ListToolbar.FilterChipButton`）。理由：体色一填色那块就不是玻璃了；而「填淡一点」在
  **浅色主题下做不到** —— 页面底是 tone 95 / 彩度 6（`remapNeutrals` 钉死的），
  半浓度的 `secondaryContainer` 压到 45% 透明后约 tone 95 / 彩度 7，与页面同色。
  颜色只能从「面」挪到「边」上。非玻璃档仍按本节的 `secondaryContainer` 实心走。
- **底栏是浮层**，页面让出的高度走 `LocalBottomBarOverlap`（`Sizes.NavBarOverlap` = 76dp）；
  二级页是 0，**阅读器是 `Sizes.ReaderChromeOverlap` = 104dp**（它底部压着「信息行 + 底栏」
  两条浮起面 —— 提示条也读这个值，只按底栏让位就会盖住进度条）。
  原因与接法见 `AppNav.kt` 的 `TabBar` / `BottomBarOverlap.kt`。
- **浮层类的玻璃面底下必须有内容可滚**：底栏是浮层（`LocalBottomBarOverlap` = 76dp）；
  顶栏的图标键、浮动操作条走玻璃壳。
- 深色页面底**不用纯黑**（tone 6）。
- **一套配色内只有一个强调色**：按钮 / chip / 底栏 / 设置行的「选中」必须同色。
- **药丸的「底色」与「选中色」是两件事。**
  底色**恒有、恒中性**：`cardContainer` + `outlineVariant` 描边 —— 一个 chip 永远在显示一个
  **当前取值**（「全部分类」「默认」本身就是被选中的那一个，不是「没选」，所以未选中态也有底）。
  **选中 / 生效**才上 `secondaryContainer` + `onSecondaryContainer`（取值标记、列表工具条、
  分组胶囊、Caution 横幅）。禁止 `surfaceVariant`（已让给卡片色）与任何中性族的**选中**槽位
  （被 `remapNeutrals` 钉死，不随配色风格变）。
  ⚠️ **简洁档不要全局改 `secondaryContainer` / `onSecondaryContainer`。** 那个 token
  同时喂给 `TonalButton`、Caution 横幅、多选卡片和底栏；上一轮把它改成淡染后，底栏选中的
  图标文字退成了墨色（「选中跟配色无关」），大面积选中卡片却仍是一整块色。
  简洁档的规则是**大面积中性、强调色只落在前景 / 描边上**，逐个组件处理：
  - 底栏 / 侧栏选中：中性 `surfaceContainerHigh` 胶囊 + `primary` 图标与文字；
  - 取值 chip（`FilterChipButton`）：中性体 + `primary` 描边 + `primary` 标签；
  - 预设色卡：中性 `cardContainer` 底 + 三条色带，不再整块铺色；
  - `TonalButton` / Caution 横幅保持 M3 的 `secondaryContainer`，不能被淡染带走。
  **列表行尾的动作按钮不算药丸** —— 一屏十几行各挂两个实心药丸会把强调色摊薄，见第四节。
  ⚠️ **取值 chip 只有一条实现路径**：`ListToolbar.kt` 里的 `FilterChipButton`（internal）——
    形状、玻璃壳、48dp 触达槽、12sp 标签、选中那圈细边全在它里面。页面里**不许再写裸
    `FilterChip`**（M3 默认形状是 `shapes.small` = 6dp，而且没有玻璃壳）。它的**底一律
    `cardContainer`**：`surfaceContainerLow` 是内容卡那一档，深色下比别处暗一整档
    （详情页 `TagChip` 与搜索历史 `HistoryChip` 都栽过这一条）。
  ⚠️ **M3 组件自带一批不在我们梯子里的尺寸**（如 `FilterChipDefaults.IconSize` 是 **18dp**、
  `FilterChipDefaults.Height` 是 32dp）。要往这些组件里塞图标，**必须显式传
  `Modifier.size(Sizes.IconInline)`**，别让 18dp 这种值漏进界面 —— 它不是我们的四档之一。
- **测速语义色不随色板变**，经 `LocalSpeedColors` 取：
  浅色 `#2E7D32` / `#E65100` / `#C62828`，深色 `#81C784` / `#FFB74D` / `#E57373`。
  不得塞进 `secondary` / `tertiary` 槽位。
- **压在封面图上的叠加物用固定黑白，不用主题色**（它压的是图片，明暗主题下应一致）：
  角标底与文字胶囊底 = 黑 55%，前景白。**封面不再铺底部渐变**。
  ⚠️ **轮播侧卡的遮罩是这条的例外，取页面底色（`colorScheme.background`）。** 判据不是「压没压图片」，
  而是**覆盖面**：角标只盖图片那一块，固定黑成立；轮播遮罩盖的是**整张卡**，包含下面那条
  `surfaceContainerLow` 的标题区 —— 浅色下它接近白，拿黑去压会糊成灰的。取页面底色的效果是
  侧卡「褪进背景里」，深浅两套都成立，不用分主题写两个值。见 `ui/common/AlbumCarousel.kt`。
- **压在页图上的文字与图标用「白填充 + 深描边」**，走 `ui/reader/ReaderOverlayText.kt` 的
  `OutlinedText` / `OutlinedIcon`（全 App 唯一入口），同样固定黑白、不跟主题。
  与上一条的差别在于**没有底**：封面叠加物自带一枚黑 55% 胶囊，页图上没有，
  而页图底色不可控（漫画多是白页，也有整页黑或大片网点）—— 单色的字总会在某类页上糊掉，
  描边把字形边界钉住。描边宽取 `Sizes.Stroke`(1dp)。
  ⚠️ **「要淡」只能压填充的 alpha，不能去掉描边**。
- 封面占位底 = `outlineVariant`（不可用 `surfaceVariant`，浅色下即白，会看不见）。
- 窗口底色由 `MainActivity` 在 `setContent` **之前**按当前色板设置；
  `res/values*/colors.xml` 的 `window_background` 只是进程起来那几帧的兜底。
- `LocalContentColor` 的唯一来源是 `Theme.kt` 根部那层 `Surface`，必须包住全部 content。

### 界面风格（Material 3 / 简洁）

- 持久化键 `ui_style`，默认 `MATERIAL`。只改**按压反馈、圆角档位与曲率、选中态 / 浮起面明度、
  按钮字重**，不改布局，也不写第二套页面分支。
- 下发：`LocalUiStyle`（`ui/theme/UiStyleLocal.kt`）、`LocalAppShapes`（`Shape.kt`）、
  `LocalIndication`（`PressFeedback.kt`）；页面只读 token，不写 `if (isClean)`。
- 参数来源是 NeriPlayer 的 `CleanTheme.kt` / `NeriDesign.kt` / `CleanPressIndication.kt`，
  不自己拍数字。新增「按风格不同」的尺寸时优先扩展 `AppShapes` / `Sizes` /
  `styleRoundedShape`，不要在页面里写两套。
- 选中态**按组件处理**（底栏 / 侧栏、取值 chip、预设色卡），不改 `secondaryContainer`
  这类共享 token；规则见 §二「药丸的底色与选中色」。大面积保持中性，强调色只落在
  前景与描边上。
- 简洁档的专属形态（Material 档保持原样，**不要删**）：
  - 顶部三段切页走 `AppTabRow` 的分段胶囊：轨道 `surfaceContainerHighest` + 选中块
    `surfaceContainerHigh`（浅色下即白），文字 `labelMedium` / 手选用 `onSurface`，
    不用强调色。左右必须跟页面边距走，胶囊不能通栏。
    选中块是**一颗滑动的胶囊**，弹簧走 `Motion.tabIndicator`（同底栏选中背景），
    不要退回逐段淡入淡出（那样读起来没有切换动画）。
    高度默认 48dp；首页表头经 `cleanHeight` 跟着图标键的 `keySize` 走，
    收起后与搜索 / 显示级别两枚键同为 32dp；
  - 设置页行首图标底用固定彩色（`ui/theme/SettingsIconColors.kt`）+ 白字形，
    与种子色无关；Material 档仍是 `primaryContainer`；
  - 设置页顶部 `AppInfoCard` 中性化：`cardContainer` + 描边，不铺
    `primaryContainer` / `tertiaryContainer` 渐变；
  - 「界面风格」两张缩略图**各自固定取自己的方案**（Material = 种子色派生，
    简洁 = 固定中性灰），不跟当前选中项走，否则切回 Material 后两张会一样；
    标题（含「预览」胶囊）居中，说明文字左对齐。

---

## 三、卡片组件规范

### 圆角 `AppShapes`

| 令牌 | Material 3 | 简洁 | 用途 |
|---|---|---|---|
| `Chip` | 6 | 10 | 不带手势的小矩形底 |
| `Cover` | 8 | 18 | 封面图 |
| `Button` | 胶囊（percent 50） | 胶囊 | 所有可点小件 |
| `Card` | 12 | 20 | 内容卡 |
| `GroupCard` | 28 | 22 | 设置分组卡 |
| `Sheet` | 20 | 30 | 弹层 / 对话框 |

映射到 M3：`extraSmall`=Chip、`small`=Chip、`medium`=Card、`large`=Button、`extraLarge`=Sheet。

⚠️ `AppShapes` 的形状属性是 `@Composable @ReadOnlyComposable get()`，从 `LocalAppShapes` 取，
数值由 `UiStyle` 决定。**只能在组合函数里读** —— `graphicsLayer` / `drawBehind` / `remember`
这类非 composable 的 lambda 里要先在组合期取出来（`AlbumCarousel` 踩过）。

⚠️ 简洁档的数值取自 NeriPlayer（`CleanTheme.kt` / `NeriDesign.kt`），不是自己拍的；
曲率走 `ContinuousRoundedCornerShape`（`ui/theme/ContinuousShape.kt`），API < 30 回落圆弧
（命中测试兜底）。

**`Button` 是「能被点的东西」唯一的形状**：全部按钮包装件（`PrimaryButton` / `SecondaryButton` /
`TonalButton` / `AppTextButton` / `PageActionButton`）、列表行尾按钮、工具条筛选 chip、
读数胶囊、多选计数、搜索历史、详情页标签、主题页的配色风格 chip、区块标题行的「更多 / 展开」
—— 都是它。
⚠️ 曾经它是 6dp（与 `Chip` 同值），理由是「一屏十几行的行尾按钮圆角一大就抢焦点」；
那条理由现在由**尺寸**承担（行尾 32dp 高、标签 12sp），形状上不该再分两套 ——
一屏里方角按钮与半圆胶囊混着，读起来是两种语言。

⚠️ `Chip`（Material 6dp / 简洁 10dp）**不是给 chip 用的**，它只画不带手势的矩形底：提示条、
`Markdown` 代码块底、存储占用条、主题色板预览块、设置行取值药丸、以及
`appM3Shapes(uiStyle)` 的 `extraSmall` 槽位（`OutlinedTextField` —— 输入框是「能往里打字的矩形」，
不跟按钮走胶囊）。
**内容卡（Material 12 / 简洁 20）与设置分组卡（28 / 22）故意不同值，不要统一。**

### 作品网格卡 `AlbumCard`

- 圆角取 `AppShapes.Card`（Material 12 / 简洁 20），底 `surfaceContainerLow`；
  多选选中态换 `secondaryContainer`（画在**卡片底面**，封面不再盖住它）。
- 结构 = **3:4 出血封面** + 卡片底面的文字区（标题 `bodyMedium` SemiBold，固定两行）。
- **高度恒定**：标题 `minLines = maxLines = 2`，文字区末尾那条进度条的槽位**无条件占位**。
- 默认 2 列（阈值 `Sizes.GridCardMin`，⚠️ 它是**卡宽**不是下限，含义与踩过的坑见
  §窗口宽度分档）；页面边距 16dp、列间距 8dp、行间距 16dp（竖缝约横缝 2 倍，与首页轮播的卡间距一致）。
- 类别 / 页码在**封面胶囊**里；书架「收藏」列额外把**分组名**放封面左下角。

### 封面 `AlbumCover`（所有封面的唯一入口）

叠加物按**四个角各占一边**排（照官方 App 的卡片）：

| 角 | 放什么 |
|---|---|
| 左上 | 页码胶囊；**合集是「合集图标 + N话」**（合集的 `pages` 是话数），写法只走 `pagesLabel()` |
| 右上 | 类别胶囊 |
| 左下 | **多选勾选标记** + 收藏分组名（只有**网格卡**给名字，且多选时名字往右让一格） |
| 右下 | ♥ 收藏 / ⬇✓ 已缓存 / ⬇ 队列中；**后两者互斥，已缓存优先** |

- ⚠️ **多选标记在左下角，不在左上角。** 左上那格要同时容下「标记 + 页码 + 类别」三样，
  而标记是其中唯一**不能截断**的（另外两样都能省略号），于是它成了那格里最硬的一块。
  左下只有分组名，同样可截；而且它离拇指更近（卡片是 3:4 的竖长方形）。
- ⚠️ **列表视图不显示分组。** 100dp 的缩略图左下角放了多选标记之后，再挂一个分组图标
  就是两个 16dp 的小圆挤在一起，谁也认不出谁 —— 所以那边**整个不传**
  （`AlbumCover` 的 `bottomStartIcon` 已随之下线）。分组名只出现在网格卡上，那里宽一倍。
- 四块都**不画空位**；每一边是**一条 `Row` + `SpaceBetween`**，不是各自 `align` 的独立子项
  —— 后者在两块都很宽时会横向叠在一起，谁也拦不住。
- 占位侧（类别 / 分组名）带 `weight(1f, fill = false)`：自己放不下时先截自己。
- 胶囊自绘黑 55% 底。**不压标题、无底部渐变**。
- 占位分三态：加载中（明灭图片图标）/ 失败（破图图标）/ 成功。
- 标题由调用方画在卡片底面上（先过 `maskedTitle()`），不在 `AlbumCover` 里。

### 列表行

- **每行一张独立卡**：圆角 `AppShapes.Card`（Material 12 / 简洁 20）四角，
  行间 `Spacing.sm`(8dp)，页面边距 16dp。
  （不是「整列一张大卡 + 2dp 缝」—— 那个形状已废弃，一屏排下来像一堵墙。）
- 缩略图 100dp × 133dp，**出血贴死卡片左上角**：行内没有四周内边距，
  左 / 上 / 下的圆角由卡片的 `clip` 提供，缩略图**不再自己 `clip`**。
- 文字列上下各 8dp、右 16dp，元素间距 8dp —— 这组值是算出来的：
  右栏必须 ≤ 缩略图的 133dp（`Sizes.ThumbRowHeight`），否则卡片被文字撑高、
  缩略图下方露出卡片底色。内容合计 120dp，**余下那 13dp 是留给系统字号放大的**，
  不要为了塞东西把它花掉。
- 自上而下：标题（`bodyMedium` SemiBold，固定两行）→ 元信息一行
  → 动作按钮（`RowActionButton` 平分列宽；多选态不渲染）。
- **进度条不占内容流**：它挂在**卡片那一层**（`Box` + `align(BottomStart)` +
  `fillMaxWidth()`），横铺在底边上，**起点贴封面右缘**（`padding(start = ThumbRowTall)`）
  、右端铺到卡片右缘由圆角收口，有没有进度都不影响行高 ——
  起点不能退到卡片左缘：底边左 100dp 是封面，铺过去就是压在图片上（而它用的是主题色，
  不是封面叠加物那套固定黑白），还正从封面左下角的体积 / 分组胶囊底下穿过。
  分成四条内容带各隔 4dp 堆在 133dp 里会挤得不透气，且分类 / 排行 / 搜索页
  每一行都在为一条永远不画的进度条占着空带。网格卡那边相反：文字区只有
  标题 + 一条进度线，进度格**无条件占位**，且只占卡片本身的宽度。
- 元信息是**一行弱色小字**（`bodySmall` + `onSurfaceVariant`），段间 ` · `、超出省略，**无图标**。
  值自带单位的（`24P`）不写标签，裸值（日期）必须写（`上传：2024-09-17`）。
- 缩略图只压类别胶囊（右上）；页码、进度、日期只在右栏，不在封面上重复。

### 设置卡 `SettingsCard`

- 底色 `cardContainer`，外角 Material 28dp / 简洁 22dp，内角 4dp。
  ⚠️ 简洁档 `cardContainer` 已被 `forUiStyle` 收回 `surfaceContainerLow`，分组卡与内容卡同档。
- 位置枚举 `SINGLE` / `FIRST` / `MIDDLE` / `LAST` 决定圆角；动态列表用 `settingsCardPosition()`。
- 组内行间 `hairline` 2dp，**组间 `xxl` 28dp**。
- **行组件不画底色、不设圆角**，底色与裁剪唯一来源是 `SettingsCard` 的 `Surface`。
- 分区标题放在组内**第一张卡**（`SettingsHeaderCard`），不画在卡外；`SettingsGroup.title` 恒传 `null`。
- `SettingsContentCard` 承载非行内容（色板、占用条、进度块）：最小 64dp、左右 16dp、
  **上下 8dp**（仅主题页传 16dp）。不得用它包裹 `SettingsRow` 系列。
- 禁用态：整卡 alpha **0.45**；行内文字 alpha **0.38**（图标底 / 开关 / 单选圈不变）。
- 要「松一点」加卡片边距，不要动卡内元素尺寸。

---

## 四、按钮组件规范

- **M3 按钮的形状不受 `MaterialTheme.shapes` 控制**（取 `ButtonDefaults.shape` = 全圆胶囊），
  一律走包装件，它们统一传 `AppShapes.Button`（**胶囊形**）：
  `PrimaryButton`（主色实心）· `SecondaryButton`（描边）· `TonalButton`（`secondaryContainer` 实心）·
  `AppTextButton`（文字）。列表行尾那一对走下面的 `RowActionButton`，同样是胶囊。
- 设置二级页的**提交型主动作**用 `PageActionButton`：**通栏、直接铺在页面背景上**。
  不得再用卡片包裹按钮（药丸悬在矩形卡里会形成视觉断层）。次级动作放分区头卡右侧。
- **破坏性 / 中途取消用 `TonalButton`，不用描边** —— **设置页**上空心会被读成「不可点」。
  要更轻用 `AppTextButton`。
- **覆盖 / 删除类动作一律先弹确认框**（`AlertDialog`），框里写清数据后果。三条硬要求：
  1. 框里的数字**必须来自真实内容** —— 当场取回来解出来的、算出来的，**不许靠文件名 /
     时间戳推断**（`WebdavRestoreScreen` 的「先拉下来解码、才弹框」是这条的来源）。
  2. 比两边差的时候**比集合，不比数量之差**：云端 100 本、本机 100 本也可能有 20 本对不上，
     相减会得出「一样多，没事」这个错误结论（`BackupDiff`）。
  3. **只陈述比对过的项，不下判语。** 只比了收藏与分组，就只能写「云端那份的收藏与分组
     本机都有」；**不许写「覆盖不会丢东西」** —— 那份文件照样会被覆盖，而没进比对的字段
     本来就不知道。这条犯过一次。
- **列表行尾的一对按钮走 `RowActionButton`**（三处列表行共用：浏览列表 / 缓存页 / 下载页）：
  **胶囊** `AppShapes.Button`、高 `Sizes.ButtonRow`(32dp)、标签 `labelMedium`(12sp)、
  内边距 `Spacing.md`、**平分列宽**。
  - ⚠️ 标签**比标题小一档**（标题 `bodyMedium` 14sp）。别改回 M3 默认的 `labelLarge` ——
    同号时一屏十几行排下来，按钮和标题一样抢眼。
  - ⚠️ 别用无边框的文字按钮 —— 按钮的位置和边界都读不出来。
  - 图标只给下载页 / 缓存页（那里图标本身带状态，▶ 还是 ⏸）；**主色实心每行至多一颗**，
    浏览列表那一对都走 `lightButtonBorder()`（一屏十几行，实心药丸会把强调色摊薄）。
- 页内「添加一项」用 `SettingsActionRow` 放在列表卡最后一行（行首 20dp 朴素图标），
  不用悬在卡里的药丸按钮。
- **区块标题行右侧的动作走 `PillButton`**（`ui/common/CountPill.kt`，与工具条读数胶囊同源）：
  **胶囊** `AppShapes.Button`、`cardContainer` + `outlineVariant`、文字 + 可选尾随图标。
  现在是首页的「更多 →」、详情页的「展开 / 收起」、搜索历史的「清空」、设置页的「恢复默认 /
  重新检测」、下载页的「已缓存」。
  - ⚠️ 挂在**标题行右边**时高度传 `Sizes.ChipSmall`(28dp)：那里没有等高的邻居，
    32dp 的一颗带底胶囊会比左边的标题（`titleMedium` 16sp / `titleSmall` 14sp）还重。
  - ⚠️ 展开 / 收起类**必须带箭头图标**（`ExpandMore` / `ExpandLess`），尺寸统一
    `Sizes.IconInline`(16dp) —— 不许再出现「只有文字」的展开键，也不许箭头时 16 时 24。
  - ⚠️ 它**不是**链接型的文字按钮：`AppTextButton` 留给对话按钮与错误态里的次级动作。
- **小胶囊的字号与内边距全 App 只有一份**（`PillContent`）：`labelMedium`(12sp) + 12dp。
  这一档同时管 `CountPill`（读数）、`PillButton`（动作）、以及**工具条上那颗 `FilterChip` 的标签**
  —— `labelLarge`(14sp) 是 M3 的 chip 默认值，但配 32dp 的胶囊摆在一排 32dp 图标键旁边时，
  块头会明显压过那几个键。高度则按「有没有等高的邻居」分 32 / 28（见上）。
- **图标键走 `IconButtonSurface`，没有文字**：一枚图标坐在 `cardContainer` + `outlineVariant`
  的底上（同底栏胶囊、下载页浮起舱，**零阴影**）。形状**默认圆形** —— 这也是 M3 对图标键的
  定义（`IconButtonDefaults.shape` = `CircleShape`）；工具条上传 32dp、浮起舱传 48dp，只差尺寸。
  ⚠️ **可见尺寸与触达区是两件事，两句修饰符的顺序不能反**：外层的
  `minimumInteractiveComponentSize` 只负责在**布局里让出 48dp 的槽位**（触达区本身由系统在
  输入层扩展，M3 `InteractiveComponentSize.kt` 的原话），内层的 `size` 才定住可见的底。
  反过来外层会把整棵子树钉死在 `size` 上，槽位就没了。
- 视觉尺寸小于 48dp 的可点元素必须把触达区撑到 48dp（做法见上一条）。
- **分段控件走 `CapsuleSegmentedButton`**（`ui/common/SegmentedButton.kt`）—— 阅读设置弹层里那几行
  （画面段的阅读质量，其他段的阅读方式 / 翻页方向 / 自动滚动速度）、设置页「阅读设置」那三行
  （那边叫 `ChoiceBlock`）、锁屏的「生物识别 / 手势 / 密码」是**同一个控件**
  （⚠️ 生物识别那一格的**标签与图标按设备硬件写**「指纹」或「人脸」，
  见 `docs/changes/biometric-unlock.md`）。
  - **可以带图标**（`SegmentOption.icon`）。尺寸由 `CapsuleSegment` 统一钉成
    `Sizes.IconInline`(16dp) —— M3 的 `Icon` 默认 24dp，那是「工具栏」那一档，漏进 32dp 的
    胶囊里会头重脚轻。**调用方不用自己传 `Modifier.size`**。图标恒传
    `contentDescription = null`：语义由标签承担，否则 TalkBack 会把同一件事读两遍。
  - ⚠️ 图标只用在**分节 / 切路**这种要和下面的设置行区分开的地方（阅读设置弹层的顶部分段、
    锁屏的解锁方式）。**一行设置里的分段不带图标** —— 一屏图标就泛滥了。
  - ⚠️ **不要用 M3 原生的 `SegmentedButton`**：它 `icon` 槽位默认画一个选中对勾
    （`SegmentedButtonDefaults.Icon(selected)`），而且那个槽位的宽度是**无条件保留**的
  （M3 布局里 `IconSize + IconSpacing`）—— 传 `icon = {}` 只是去掉对勾，**文字不会回到正中**，
  标签一长（「从左往右」）就明显偏左。阅读设置弹层踩过这一次。
- **多选态的批量操作只有一种形态：右下的竖排图标圆钮簇**（`SelectionActionCluster` +
  `SelectionIconAction`，`ui/common/SelectionChrome.kt`）。书架两列与下载页共用，**不要**再为某页
  另做一种：
  一列 48dp 圆钮，右 16 / 离底 12 + `LocalBottomBarOverlap`，底与描边同 `IconButtonSurface`。
  **只有图标、没有文字** —— `contentDescription` 就是它的名字，而**动作的范围**
  （「移出分组」vs「取消全部收藏」、「删除」vs「取消下载」）只能由确认框交代，那几句正文不许省。
  ⚠️ 顺序：**破坏性的在最上**（离拇指最远）、**主动作在最下**（贴着拇指）。
  ⚠️ 它是**浮层、不占布局**，会压住最后一行右下角 —— 那是有意的（多选时用户在勾选、
  不在读最后一行），别为了让开而给它腾位。下载页那一簇和浮起舱 `QueueActionsMenu`
  **占同一个位置**（两者互斥），换进换出锚点不动。
  ⚠️ 曾经还有一条**横排文字胶囊**（`SelectionActionBar` + `SelectionAction`）给下载页用，
  理由是「动作少、标签短」；**已删** —— 同一次多选在一个页面里出现两种长相，
  而那一页行内本来就已经是圆钮簇了。别按「动作少」再把横条加回来。
  ⚠️ 圆钮里**不能用实心按钮** —— 圆钮自己已经是浮起面，再放实心按钮就是**一层底套一层底**
  （底栏胶囊里的 tab 同理，那一层里只有图标和文字）。
  一簇里只有**唯一**那个主动作上主色（`emphasized`），
  **破坏性的动作不上主色** —— 上主色会把「删除」画成推荐操作。
  ⚠️ **同一族字形不能在两个列里一加一减**：批量图标簇里「加入收藏」是实心 ♥、
  「取消收藏」必须用**断心**（空心 ♡ 与实心 ♥ 那对约定属于 `FavoriteToggle`
  那种**同一个开关的两种状态**，跨列的两个不同动作共用会读反）。
- 行尾尖括号只画在「点了会去别处」的行上，必须 `ChevronRight`（粗 V 形），
  禁用时随行一起变灰。

---

## 五、字体规范

`AppTypography` 是**全 App 唯一的字号来源**，页面内不得再写 `fontSize`。

| 槽位 | 字号 / 行高 / 字重 | 用途 |
|---|---|---|
| `headlineSmall` | 24 / 32 / Bold | **顶栏页面标题，全局唯一一档**（tab 页不设大标题） |
| `titleLarge` | 18 / 26 / SemiBold | 二级页顶栏标题、卡片大标题 |
| `titleMedium` | 16 / 24 / SemiBold | 区块标题、弹层标题、设置行标题 |
| `titleSmall` | 14 / 20 / Medium | 小节标题 |
| `bodyLarge` | 16 / 24 | 正文主力 |
| `bodyMedium` | 14 / 20 | **作品标题**（网格卡与列表行，配 SemiBold）、行右侧当前值 |
| `bodySmall` | 12 / 16 | 说明文字、次要信息、列表行的元信息行 |
| `labelLarge` | 14 / 20 / Medium | 按钮、胶囊文字 |
| `labelMedium` | 12 / 16 / Medium | 次要标签、底栏 tab 标签、**列表行尾按钮**、**小胶囊（读数 / 标题行动作 / 工具条 chip）** |
| `labelSmall` | 11 / 16 / Medium | 角标、封面胶囊 |

- **`letterSpacing` 全部归零**（界面是纯中文，M3 默认字距是为拉丁文调的）。
- **`fontFamily` 只从 `AppTypography` 取**，页面内不得再指定。字体文件打包在 APK 里
  （子集 + 改名，产出脚本 `artwork/build_font.py`），这样系统的字体替换够不着它 ——
  `FontFamily.SansSerif` 那种「请求系统字体族」的做法钉不住（OEM 优先级更高）。
  设置里的「应用内置字体」可以关掉改跟随系统，两套都在 `ui/theme/Type.kt` 里。
- 设置行标题 `RowTitle` 把 `titleMedium` 的字重覆盖回 Medium。
- **标题单行省略，副标题不设 `maxLines`**：说明写长就换行撑高该行，不用省略号。
- 设置行右侧当前值限宽 120dp（它是行内唯一自由变长且不带权重的元素）。

---

## 六、导航栏规范

### 结构（声明顺序即叠放顺序，不可调）

1. `Scaffold` —— tab 层 + 底栏
2. `NavHost` —— 二级页，盖住底栏
3. 浮层

### 底部导航

- **四个 tab 不是路由**，是 `HorizontalPager` 的四页：首页 / 书架 / 下载 / 设置。
  全部常驻（`beyondViewportPageCount = TABS.size - 1`），`userScrollEnabled = false`
  —— 横滑归页面内的 tab。
- **冷启动落在哪一页**取设置里的「默认打开的页面」（首页 / 书架 / 下载三选一，**不含设置**）。
  ⚠️ 必须**同步读**（`AppContainer.startTabAtLaunch`）：`rememberPagerState` 的 `initialPage`
  **只在首次组合生效**，异步读会先落首页再跳一下。进程被杀重建时 `rememberPagerState`
  自带的 saveable 恢复会盖过它、落在用户离开那一页 —— 那是想要的，不要去干预。
- 底栏是一条**浮起的胶囊**，放在 `Scaffold` 的 `bottomBar` slot（内边距由 Scaffold 免费给）：
  高 64dp，左右 16dp、离底 12dp，`RoundedCornerShape(percent = 50)`，
  底 `cardContainer` + 1dp `outlineVariant` 描边，自带 `navigationBarsPadding()`，
  **无 elevation**。
- 选中态：Material 档 = `secondaryContainer` 高亮小胶囊 + `onSecondaryContainer` 图标与文字；
  简洁档 = `surfaceContainerHighest` 胶囊 + `primary` 图标与文字。两档都加 SemiBold。
  ⚠️ 简洁档不能取 `surfaceContainerHigh`：浅色下它是白色，和白色底栏融成一片。
  未选中 `onSurfaceVariant` + Normal。图标未选描边 / 选中填充，24dp，
  标签 `labelMedium`，图标与标签间距 2dp，指示器动画 `Motion.tabIndicator`（**不是** `Snappy`）。
- ⚠️ **每个 tab 的手势节点必须与选中胶囊同尺寸**：外层 `Box` 铺满格子，内层四周收
  `Spacing.xs` 再 `clip` + `clickable`。按压反馈 / 水波纹画在 `clickable` 节点范围内，
  节点铺满整格时会和选中胶囊差一圈，表现为「按下去一大一小两枚胶囊」。
- 有二级页压上来时底栏**从下缘滑出**（不是瞬消），弹簧走 `Motion.settleOffset`，同进同出。
  ⚠️ 它的可见态与 `LocalBottomBarOverlap` 必须同相，否则列表底部 padding 会在转场途中跳一下。

### 左侧导航栏（宽屏）

`EXPANDED` 档位用左侧导航栏（`ui/nav/NavRail.kt`），`COMPACT` 仍是底部浮动胶囊 ——
**两种形态不是「切换」而是各出现各的**，所以不给它们做交叉动画，旋转时页面整体重排。
⚠️ 判据取的是**窗口**宽度（`NekoToonTheme` 下发）。栏占位后内容区窄 80dp，但那之后
720dp 的限宽仍小于剩下的宽度，所以不必按内容区重算档位 —— 那样会让「栏出不出现」
与「档」互为因果。

- 尺寸全部照抄 M3 `NavigationRail` 的 token：栏宽 `Sizes.NavRailWidth`(80dp)、
  条目高 `Sizes.NavRailItemHeight`(64dp)、图标 24dp、标签 `labelMedium` —— 其中后三样与
  底部胶囊**逐值相同**，两种形态是一家人。
  ⚠️ **选中指示器不用 M3 的 56×32**（那是「只包住图标」的扁条），而是与底部胶囊同款的
  **整格**胶囊（格高 − 四周 `Spacing.xs`）—— 两种导航形态共用同一个选中反馈，
  rail 不能自己长成一个扁椭圆。
- **自绘，不用 M3 的 `NavigationRail`。** ⚠️ **不是**因为它带阴影 —— Compose 版的
  `ContainerElevation` 是 `Level0`、底色就是 `surface`，并没有 elevation（3dp 那个是 View 版
  `NavigationRailView` 的 Expressive 档）。真理由：① 选中态要与底部胶囊同源
  （`secondaryContainer` + `Motion.tabIndicator` 的**滑动**；M3 的指示器是逐条目长出来的）；
  ② M3 版自带 `systemBars(Vertical + Start)` 的 insets，而本栏坐在 `Scaffold` 的 `inner` 里；
  ③ 与「刻意不用 M3 `NavigationBar`」是同一条既有决定。
- **栏是常驻的**：`Scaffold`（tab 层）与 `NavHost`（二级页）各加一条 `padding(start = railSpace)`，
  于是二级页坐在栏**右边**、与 tab 层的内容区**对齐** —— 从列表点进详情时内容不会横向跳一下。
  ⚠️ 这与底部胶囊**相反**：那个是浮层，二级页压上来时把它盖住。两者的差别是有意的 ——
  竖栏占的是布局宽度，横条占的是内容高度。
- **宽屏下 `LocalBottomBarOverlap` 恒为 0**（阅读器那 104dp 除外）：没有底部浮层，不需要底部
  让位。栏的让位是**布局占位**，不走这个 CompositionLocal。
- ⚠️ **宽屏下 `pager` 上那条 `layerBackdrop` 不挂**：没有底部胶囊就没有采样方，录了白录。
  rail 自己也**不传 `backdrop`** —— 它浮在页面底色上、没有可模糊的内容，走「玻璃壳」那一档。

### 顶栏 `AppTopBar`

- 普通 `Row`，**不用 `TopAppBar`**（外层已处理系统栏，嵌套会重复计算内边距）。
- 最小高固定 48dp（不因有无返回键而变），下方另留 12dp。
- 标题 `headlineSmall`，单行省略。含返回键时左边距 4dp，否则 16dp。
- 不做滚动折叠。

### 页面外壳与手势

- 二级页必须挂 `Modifier.pageChrome()`：不透明底 + `systemBars` insets，
  **`background` 写在 `windowInsetsPadding` 之前**。
- **阅读器不挂 `pageChrome()`**：自铺纯黑、自己处理系统栏；黑底必须无条件铺在最外层、
  在任何门禁之外。
- 二级页层挂 `blockTouches()`：**只消费 DOWN，绝不消费 MOVE**
  （消费 MOVE 会打死所有 `DragGestureNode` —— 滚动、pager、Slider 同一个状态机）。
  且必须条件性地**加修饰符**，不能条件性地生效。

### 转场

- **封面形变（点封面 → 展开进详情页）**：`ui/common/EntryMorph.kt`。点卡片上的封面 →
  封面**等比飞到**详情页那张 126dp 封面上（网格卡→变小、列表缩略图→变大），页面同时淡入。
  **详情页不走下面那套统一转场**，它那四个 transition 全是 `None`。
  机制是「自己量矩形（`boundsInWindow`）+ 根 `Box` 的浮层画飞行封面」，**不是** Compose 的共享元素。
  ⚠️ **别改回共享元素**：那套要求来源那端也参与「退出」（官方两个样例里列表与详情都在同一个
  `AnimatedContent` 内），而 tab 层是刻意留在 `NavHost` 之外、原地不动的；硬塞进去的症状是
  **封面脱离容器乱飞**（2026-10-14 踩过）。
  ⚠️ 飞行由根节点浮层自己驱动，路由那四个 transition 只管淡入淡出（**不能是 `None`**）。
  ⚠️⚠️ **收回哪条腿只由 `MorphFlight.sync()` 决定**（`AppNavHost` 收 `currentBackStack` 做差），
  **不要在页面里用 `BackHandler` 宣布退场**：退场动画期间页面还收得到返回，那样会弹掉下一层
  却漏掉它的收回，腿栈从此失步、封面全不飞且不自愈。批量弹出前先 `morphFlight.clear()`。
  ⚠️ 浮层里必须走 `AlbumCover`（工作场合模式的门禁在里面），且要 `provides null` 包一层，
  否则那张会按「key 命中」把自己藏掉。
- **设置行 → 二级页的形变**（`MorphContent.Page`，只挂在 `settings/{section}` 这一个目的地）：
  那一行**原地撑大**成整页、页面同时淡入（`Motion.sectionExpand`）。⚠️ 与上面那条**形态不同** ——
  飞的是**页面自己**：`Modifier.sectionMorph` 把页面**裁剪**进一个逐帧长大的窗口里；
  封面 / 标签两条是在浮层里另画一个替身飞过去，**不碰目的地**。
  - ⚠️⚠️ **读 `MorphFlight.rectNow()` 之前一律先看 `settled`。** 那条腿落定后**不出栈**
    （返回时要用它的 `from` 把窗口缩回去），所以 `flight.key != null` 在整个停留期间都成立 ——
    判据只有 `settled`。`MorphFlightOverlay` 一直有这条早退，`sectionMorph` 漏了：症状是
    **旋转之后二级页被裁进旧方向那块矩形**（横竖来回切，页面只剩一角可见、其余露底色）。
  - ⚠️ **窗口尺寸一变（旋转 / 自由窗口缩放），在飞的形变整个作废**（`AppNavHost` 里
    `onSizeChanged` → `morphFlight.clear()`）：两端都是**屏幕绝对坐标的快照**，换了方向
    就没有意义。⚠️ 判据别用 `LocalConfiguration` —— 屏幕宽只有 `WindowSize.kt` /
    `ReaderPrefetch.kt` 能读（`LayoutGuardTest` 钉着），而且 `Configuration` 是原地改的，
    拿它当 `LaunchedEffect` 的 key 未必认得出变化。
  - ⚠️ **只有从设置主页那一行点进去的才走形变。** 同一个目的地里，从二级页再点进去的
    （错误日志 / 开源许可 / 选择备份 / 选择目录）没有来源行，走下面那套左滑右滑；
    被它压住的上一页（关于 / WebDAV）成对滑走、滑回。判据是 `isUnmorphedSection`
    （`AppNav.kt`）：形变当前的 key 不是这一页的就滑动。旋转清空形变之后，
    主页那几行的返回也会退成右滑，可接受。**别把这几页改回淡入淡出**，那就是「闪入闪出」。
- **其余二级页与阅读器共用同一套**：左滑进入、右滑退出，四个方向两两相反，
  位移 **1/4 屏**，曲线取 `MaterialTheme.motionScheme` 的
  `defaultSpatialSpec`（位移）/ `defaultEffectsSpec`（透明度）。
  ⚠️ 这两个是**弹簧**（`motionScheme.standard()` 内部就是 `spring(...)`）。2026-10-14 一度
  换成 FlClash 的 450ms tween + 错峰淡入，用户反馈「没有弹簧的感觉」而撤回 ——
  **别再把它换回 tween。**
- tab 层不在 `NavHost` 里，**不参与页面转场**（返回时列表原样露出，滚动位置不变）。
- **深浅色切换**：切深色时新配色从「主题模式」点中的那一段散开，切浅色时旧画面收回触点。
  机制取自 NeriPlayer 的 `ThemeRevealOverlay` / `AppThemeRevealCapture`
  （`ui/theme/ThemeReveal.kt`）。
  - 写设置**之前**先抓一张窗口快照（`PixelCopy`；失败时退回 `View.draw` 到位图），
    换色后把快照经 `BitmapShader` 画在新配色之上：展开方向画成**圆外的环**，
    收回方向画成**收缩到触点的圆盘**（最后一段淡出）。
  - ⚠️ **不用 `GraphicsLayer` 录制整棵树**，也不做二次组合：前者会把玻璃边饰录丢、
    静止时还要为每一帧付代价，后者会让 ViewModel / 请求跑两遍。
  - ⚠️ 覆盖层**等 `darkTheme` 真的翻转后才开始**：写设置是异步的，早播会在旧底色上
    空跑一截。抓快照与动画期间忽略新的切换（NeriPlayer 的 `shouldBlockThemeModeChange`），
    另有一个 4 秒兜底撤掉快照。
  - 深浅没变（「自动」与「浅色」之间切）不走动画，直接写。
- 切 tab 是独立路径：`Motion.tabSwitch()` —— 相邻 240ms，每多跨一页 +80ms，封顶 320ms。
  它管的是**页面内容怎么滑**，跟底栏那颗胶囊无关。
- **底栏那颗选中背景（滑动胶囊）走 `Motion.tabIndicator`** ——
  `spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessLow)`：**软、慢、收尾一下极轻的回落**。
  ⚠️ 别换回 `Motion.Snappy`（阻尼 1.0，**过冲恒为 0**，只会「移过去」不会「弹过去」），
  也别只降阻尼不降刚度（那样是「又尖又快」，用户的原话是「太硬太快」）。
  这两个值用户 2026-10-14 亲自确认过，改之前先读 §一 那张旋钮表。

### 路由

- 设置二级页是**同一个 destination**（`settings/{section}`），跳它**禁止 `launchSingleTop`**
  （会复用栈顶导致返回栈不长）。跳别的 destination 可以用。
- 关键词进搜索页必须 `Uri.encode`（标签里有 `/` `&` `#` 和空格）。
  `Routes.search(kw, fillOnly = true)` 只填输入框不搜（详情页标题弹窗用），默认仍是进页即搜。
- 返回键：非首页 tab → 滑回首页；首页 → 2 秒内再按一次退出。

---

## 七、空态 / 错误态 / 加载

三个盒子都在 `ui/common/StateViews.kt`，共用**同一副骨架**（整屏居中）：
**图形 → 主句 → 说明 → 动作**。骨架只有一份，空态与错误态只差图标颜色、有没有详情、
按钮是什么。

### 空态 `EmptyBox`

- **`icon` 与 `title` 必填**，`description` 与 `action` 可选。图形 64dp（`Sizes.EmptyArtwork`），
  取 `onSurfaceVariant`。
- **主句说状态，说明给出路**，两者**分开传**，不得压进同一个字符串靠 `\n\n` 分段 ——
  同字号同颜色的一坨正文，读者得自己分辨哪句是哪句。这才是空态读起来「生硬」的真正来源，
  换更活泼的词治不了。文案基调是工具不是玩具（这个 App 有工作场合模式），
  **不写波浪号 / 颜文字 / 语气词**。
- **一态一图，不复用**。参照实现 AVBox 的六个空态共用同一个 `ic_empty_record`，等于没给。
  图形是区分「没有收藏」和「没有浏览记录」的唯一标记。
- **动作只在真有去处时给。** 分类 / 排行 / 搜索的空态**不给按钮** —— 出路是上方那枚取值
  chip；webdav 那几个也没有去处。有动作的只有两处：书架三列 + 下载队列 →
  「去首页逛逛」（`PrimaryButton`，走 `LocalGoHome`）；首页推荐空 → 「刷新」
  （`SecondaryButton`，那一页的主路径是下拉，按钮只是给它一个看得见的位置）。
- 动作是**槽位**不是 `label + onClick`：实心还是描边由调用方定，但按钮只能从 `Buttons.kt` 取。

### 错误态 `ErrorBox`

- **红色只在图形上**（`Icons.Outlined.ErrorOutline` + `colorScheme.error`），主句用**常规色**。
  以前是一整段 `error` 色的红字，文案一长（`接口返回错误（code=429）：…`）满屏红字很难看。
- 文案是**两层**的 `UiError(message, detail)`（`ui/common/Errors.kt`）：`message` 是给人看的
  一句人话，**不得出现 `code=` / HTTP 状态码 / 异常类名**；`detail` 是排障用的原始判据。
  **两个都要留** —— 只给人话，出问题时无从下嘴；只给判据，用户只看到一行乱码。
- `detail` 默认收起，`[重试] [详情]` 并排；展开的详情画在按钮**下面**，按钮不挪位置。
  `detail` 为 `null` 时那枚「详情」**不出现**（摆一个点了没反应的按钮是骗人）。
- **重试键常驻**：失败大多是网络一侧的临时状况，重试一次往往就好，不把它藏进详情里。

### 加载 `LoadingBox`

M3 Expressive 的 loading indicator（形体会变形），居中、无文案、无动作。
`LoadMoreRow` / `ReaderPageImage` / 测速那几个小转圈**不在其列** —— 它们是图内、行内的局部状态。

### 空列表上的工具条

列表为空时**不摆一排动作键**（没有东西可搜、可选、可切视图）：`ListToolbar` 传
`showActions = false`，右边那三个图标键整组撤掉；另外两列连工具条一并撤掉，
免得剩一条空白横带。「收藏」列**留着分组 chip** —— 它是取值显示不是动作，
而且是空分组唯一的出口。

⚠️ **撤掉，不置灰。** 那几个动作是「定义上不可能」而不是「暂时不满足」；何况那排整条是
玻璃面，置灰要往玻璃里再塞一个 alpha，体色 / 高光边 / 内外阴影三层都得跟着走。

### 不在这套里

`AlbumCover` 的封面占位与失败态、`ReaderPageImage` 的页图失败态、锁屏页的错误行
—— 它们是**图内 / 行内**状态，不是整屏状态，各有本地的呈现，不要「统一」过来。

---

## 八、阅读器覆盖层

阅读器是唯一不挂 `pageChrome()` 的页面（自铺纯黑、自己吃系统栏），覆盖层只有四块：
**顶栏 · 底栏 · 底栏上方那条信息行 · 左侧亮度滑轨**。前三块**同一套进出动画**（一层
`AnimatedVisibility` 包住信息行 + 底栏），拆开写会让两条东西各滑各的；滑轨与它们共用
`chromeVisible`，自己从左边滑入滑出。

### 顶栏 / 底栏

普通 `Row` + `Modifier.appGlass`，高 `Sizes.ToolbarHeight`(48dp)、圆角 `AppShapes.Sheet`、
左右 `Spacing.lg`、离屏幕边 `Spacing.md`。insets 写在胶囊**外面**（黑底才能铺到屏幕边缘）。
⚠️ **不能换 `Surface`** —— M3 的非点击 `Surface` 挂一个空 `pointerInput`，会把栏盖住的范围
变成拖动死区。

- 顶栏放低频动作：**返回 / 目录（仅合集）/ 自动滚动 / 收藏 / 下载**（标题不在这里，见下）。
  合集的一话里，收藏写在**合集**上，下载下的是**这一话**。
- 底栏只放**每次翻页都要碰**的：进度条 + 页码 + 阅读设置。
- 图标与文字的颜色走 `readerChromeTint()`：**简洁档浅色下取纯黑**（近白胶囊上的灰字发虚），
  其余档位保持「弱化元素 `onSurfaceVariant`、普通图标 `onSurface`」。

### 合集：章节卡与切话

- 一话的结尾页换成章节卡（`ChapterEndCard`：第 N 话 · 完 / 上一话 / 目录 / 下一话），
  普通作品仍是 `ReaderEndPage`。信息行标题写「第 N 话 · 标题」。
- **切话 = 列表到头后继续拉**（`ChapterPullBox`，三种阅读方式共用，纵向上下、翻页左右，RTL 对调）：
  到头的那部分拖动换成带阻尼的拉伸，过线震一下、**松手才切**，没过线弹回。
  ⚠️ **只认手指拖动，惯性一概不算**，松手时剩余速度整个吞掉 —— 防的就是「甩太猛冲进下一话」。
  参数（上限 `Sizes.ChapterPullMax` 120dp、阻尼 0.65、切话线 65%）是真机调定的，改之前先问。
  ⚠️ **别回到「在列表两端垫哨兵页」那条路**：试过，甩一下惯性就冲过去，阻力形同虚设。
- 切话是**导航替换**（新的一话替换当前阅读器，返回栈不长），reader → reader 走淡入淡出。
  阅读方式 / 画质 / 方向 / 自动滚动由 `SeriesSession` 接力给下一话 —— **一本一份会话态**，
  只在切话时交接，从详情页 / 书架重新进来仍按默认值开始。
- 目录（`ui/series/ChapterSheet.kt`）列表 / 格子两种视图，顺序与视图、各自滚动位置**按合集记**
  （内存，详情页 / 阅读器 / 合集下载页共用）。目录只负责选话，下载统一走顶栏下载键。
  章节标题只显示去掉合集名与序号后的副标题（`chapterSubtitles`），去不掉就原样。

### 信息行（底栏上方：标题 · HH:mm · 电量）

- **不画底**：只有 `OutlinedText` / `OutlinedIcon` 的白字 + 描边，无胶囊、无浮起面。
  它是次要信息，再起一条浮起面就会与进度条那一层摊平，一屏出现三块同质的浅色面。
- 字号比底栏**小一档**：标题 `bodySmall` + SemiBold，时间与电量 `labelSmall`。
- 一行三段、间距 `Spacing.sm`；标题 `weight(1f)` 单行省略（右边两样必须始终看得见），
  且**必须过 `maskedTitle()`**（同顶栏那条）。
- 时间恒为**24 小时制** `HH:mm`（`ui/common/DateFormat.kt` 的 `formatClock`，不碰 `SimpleDateFormat`）。
- **电量图标是横排的**：Material 图标库里的电池**全是竖排**（`BatteryFull` / `BatteryAlert` /
  `BatteryChargingFull` / `Battery0Bar`..`6Bar`，实测正极朝上），没有横排素材 ——
  用 `rotate(90f)` 把正极转到右边（`BATTERY_ROTATION`）。

### 亮度滑轨

左侧一枚竖直玻璃胶囊，**与上下两条栏同进同出**。内含：三档太阳图标（随亮度换
`BrightnessLow` / `BrightnessMedium` / `BrightnessHigh`）、竖直轨道 + 圆钮、百分比读数。
宽 `Sizes.TouchTarget`(48dp)、高最多 `Sizes.BrightnessRailMaxHeight`(240dp)，上下按两条栏的
inset 与高度让位，矮屏自动收窄；轨道粗细 `Sizes.BrightnessTrack`、圆钮 `Sizes.BrightnessThumb`。

⚠️ **不再有沿屏幕边缘拖动的亮度手势** —— 那套不管栏在不在都生效、起手区又压在左侧点击翻页区上，
很容易误触。亮度值只在本次进程里记（冷启动跟随系统），见 `frontend.md` 的数据流一节。

### 自动滚动开关

顶栏上的一枚键，图标画的是**点下去会变成什么**（关 = ▶、开 = ⏸），生效时 `primary` 着色。
⚠️ 它**不用 `IconButtonSurface`** —— 顶栏这一条本身就是浮起面，再放一枚带底的键
就是一层底套一层底。

### 设置面板（底栏那枚「阅读设置」）

`ui/reader/ReaderSettingsSheet.kt`，`ModalBottomSheet`。**scrim 必须透明**（调色是看着画面调的
事，隔一层黑纱调出来的亮度是错的），行件**不套设置页的卡片语言**（一层底套一层底）。

- **分「画面 / 其他」两段**，顶部一枚通栏分段控件切换，**两颗都带图标** —— 下面那些设置行用的是
  同一个控件，不靠图标分不出「分节」还是「又一个设置项」。默认停在「画面」。
- ⚠️ 两段高度差约 200dp，切段时必须 `Modifier.animateContentSize(Motion.settleSize)`，
  否则弹层顶边是**瞬间跳**过去的（`ModalBottomSheet` 的高度就是内容高度）。
- ⚠️ 每段外面套 `GroupScroll` 兜住超屏（小屏 / 大字号）。**不能铺满整屏**（铺满了就没画面可调），
  也**不能用 `LazyColumn`**（`ModalBottomSheet` 给的是无限高约束，会崩）。
- ⚠️ 这个面板里「四项会话态 / 两项落盘」的不对称是**有意的**，见 `frontend.md` §四，别顺手统一掉。
