# UI / UX 设计规范

本项目现行有效的视觉规则（单一 **Editorial Glass** 风格，无双主题切换）。**代码中的 token 定义是唯一事实来源**
（`ui/theme/` 下 `Palette` · `CleanPalette` · `Colors` · `Shape` · `Sizes` · `Spacing` · `Type` · `Motion`）。
页面内不得书写 dp / sp 字面量，一律从 token 取。

---

## 一、基础尺度

### 间距 `Spacing`

| 值 | 用途 |
|---|---|
| `divider` 0.5dp | 卡片内发丝分割线、细描边 |
| `hairline` 2dp | 极细微间隔（底栏图标与标签等） |
| `xs` 4dp | 图标与紧邻文字 |
| `sm` 8dp | 同一组内的元素间距 |
| `md` 12dp | 卡片内边距（紧凑） |
| `lg` 16dp | **页面左右边距** / 卡片内边距（常规） |
| `xl` 20dp | 区块之间 / 弹窗内边距 |
| `xxl` 20dp | 设置页分组之间 |

### 尺寸 `Sizes`

- **控件上的图标只有四档**：行内 14 / 行首 18 / 工具栏 22 / 封面占位 32。
  空态与错误态走圆形徽章 `StateEmblem` 72dp（内含 32dp 图标），文案区限宽 `StateTextMaxWidth` 280dp。
- 触达下限 `TouchTarget` 48dp；紧凑图标键横向槽宽 `IconButtonSlot` 40dp；工具条 / 搜索条高 42dp；
  胶囊高 30dp（标题行右侧附件胶囊 `ChipSmall` 26dp）；列表行尾按钮高 30dp（胶囊）。
- 底栏浮动胶囊高 `NavBarHeight` 58dp、宽度上限 `NavBarMaxWidth` 268dp，右侧配等高圆形独立搜索钮（间距 `NavBarSearchGap` 10dp），让位量 `NavBarOverlap` 70dp。
- 设置行最小高 `SettingsRowMin` 52dp（无副标题单行收至 `TouchTarget` 48dp）；分组选择行最小高 48dp。
- 设置主页行首图标走 32dp 同色极淡圆底（`SettingsBadge`，浅色 12% / 深色 18%）+ 18dp 鲜明系统级色板图标（`SettingsBadgeGlyph`，见 `SettingsIconColors.kt`）；设置行右侧当前值限宽 `SettingsValueMaxWidth` 120dp。
- 列表行缩略图宽 `ThumbRowTall` 92dp（按 3:4 得约 123dp 高）；详情页裸封面与横向推荐行单卡宽统一取 `CardRow` 124dp。
- **首页推荐流**（`ui/home/RecommendPane.kt`）：每个分组最多 2 行网格（`homeGridColumns`，基于 `Sizes.HomeGridCardMin` 128dp，手机保底 3 列共 6 本，中屏 4 列共 8 本，平板 5 列共 10 本），页边距 16dp、列间距 `Spacing.md`（12dp）、行间距 `Spacing.lg`（16dp），卡片启用 `compact = true` + `pagesAtTopEnd = true`（16dp 角标、裸海报无白框、单行居中标题、仅右上角页数/话数轻胶囊）。
- **详情页推荐行**（`ui/detail/RecommendRow.kt`）：一排通栏自由横滑的 `LazyRow`，卡宽 `Sizes.CardRow`（124dp），左右 `contentPadding = Spacing.lg` 与标题对齐，卡间距 `Spacing.md`（12dp），同样走 `compact = true` + `pagesAtTopEnd = true`。
- 角标：网格 20dp / 列表与紧凑三列卡 16dp。胶囊文字限宽 200dp；分组名限宽 240dp。色板圆点 36dp；主题页顶部迷你手机模拟屏 `ThemePreviewWidth` 148dp × `ThemePreviewHeight` 264dp（约 9:16 竖屏比例）。
- 沉浸式头图：首页精选轮播高 `ImmersiveHomeHeroHeight` 460dp（宽屏 `ImmersiveHomeHeroHeightWide` 380dp），分页指示点 `HeroDotSize` 6dp / 当前胶囊宽 `HeroDotActiveWidth` 18dp；详情页全幅头图高 `ImmersiveDetailHeroHeight` 440dp（宽屏 `ImmersiveDetailHeroHeightWide` 360dp）。
- 图标键（`ui/common/Buttons.kt` 的 `IconButtonSurface`）：**圆形**，工具条上 30dp（`ChipHeight`，横向槽宽 40dp、纵向槽高 48dp）、二级页顶栏返回键 40dp（`IconButtonSlot` + 22dp 图标）、浮起舱 48dp（`TouchTarget`）。
- 锁屏圆盘（`ui/lock` 的 `LockDisc`）：数字键与重试圆盘 64dp，九宫格九点 40dp；矮屏或宽屏（`高度 < LockRoomyMin` 720dp 或 `宽度 ≥ LockWideMin` 600dp）时宽度上限收至 `LockContentWidthTight`（280dp），格子边长取列宽平分与高度平分四行里更紧者。
- 列表工具条：30dp 控件在 42dp 行里居中，上 8dp 在 `ListToolbar`，下 8dp 在列表顶部 `contentPadding`。左侧取值 chip 为一串，多枚时用 `weight(1f, fill = false)` 平分宽度。
- **封面宽高比 `CoverAspect` = 3:4**，全 App 封面唯一一份。详情页内容预览九宫格用 `PageAspect` 0.72。

### 窗口宽度分档（宽屏适配）

分档唯一来源：`ui/theme/WindowSize.kt`（经 `LocalWindowWidth` 下发）。页面禁止直接比较 `screenWidthDp`（`LayoutGuardTest` 守卫）。

| 档 | 阈值 | 典型设备 | 内容宽度上限 |
|---|---|---|---|
| `COMPACT` | < 840dp | 手机竖屏、平板竖持（约 711dp）、手机横屏 | 720dp |
| `EXPANDED` | ≥ 840dp | 平板横屏（约 1138dp） | 720dp |

- **分档只管形态，不管尺寸**：仅控制导航形态（底栏胶囊 / 左侧栏）、阅读器对开、详情页两栏。网格列数与列表分列一律按可用宽度自适应（`GridCells.Adaptive(Sizes.GridCardMin)` / `homeGridColumns` / `ListColumns`）。
- **`GridCardMin` 必须低于最窄手机双列卡宽**（360dp 手机双列为 160dp），防止最窄机型掉成单列。
- **两种限宽语义**：
  - `Modifier.contentFrame()`：tab 层内容限宽、**居中于整屏**（左侧导航栏是浮层不参与居中，仅做起点下限）。
  - `Modifier.pageChrome()`：二级页整页含底收窄并居中。
- 弹层（`ModalBottomSheet`）与居中弹窗（`AppDialogShell`）均为独立 window，天然居中于整屏。
- 阅读器在 `EXPANDED` 下自动将「单页」升为对开（`effectiveReaderMode`，纯渲染层派生，不进 `ReaderUiState`）。

### 动效 `Motion`

1. 位移 / 尺寸 / 缩放 → **spring**：`Spatial`（0.9 / MediumLow）· `Snappy`（1.0 / Medium）· `Settle`（0.82 / Low，展开收起、底栏升起、`animateContentSize`）· `Flight`（共享元素）· `Floor`（阅读器进出）。
2. 透明度 / 颜色 → **tween**：`fade()`。时长 `Instant` 80 / `Fast` 160 / `Medium` 240 / `Slow` 320。
3. 跟手拖拽不用 spec，松手吸附才用 spring。
4. 切 tab 走 `Motion.tabSwitch()`（240–320ms）；底栏与顶部分段胶囊的选中滑动块走 `Motion.tabIndicator`（`dampingRatio = 0.75f, stiffness = Spring.StiffnessLow`）。
5. 改整块位移类动效时从「低刚度 + 高阻尼」起步，不把 `stiffness` 拉到 `Medium` 以上。

### 按压反馈

- 唯一来源 `ui/theme/PressFeedback.kt`：
  - 裸 `clickable` / `combinedClickable` 由 `LocalIndication`（`PressIndication`）自动接管：draw 阶段按短边最多缩 6%（每边 3dp 封顶）+ 7% `onSurface` 高光，按下 `Motion.pressIn`（1.0 / 1400），松手 `Motion.pressOut`（0.62 / 420）。高光画在缩放之外、与外层 `clip` 同尺寸。
  - M3 `Button` / `FilterChip` / `ToggleButton` 内部显式调 `ripple()`，由包装件接入 `MutableInteractionSource` + `Modifier.pressScale` + `CleanRippleScope`（透明水波纹）。
  - 玻璃浮层按钮可叠加 `Modifier.glassPressExpand`（按压微膨 1.04f，与纸卡微缩形成触觉反差）。
- 页面转场用 `MaterialTheme.motionScheme`，页内小元素用 `Motion` 手写 spec，两套并存。

---

## 二、全局颜色规范

- 强调色由种子色派生（MaterialKolor），来源二选一：`SYSTEM`（莫奈取色，默认；Android 12 以下回落默认种子色 `#528AD2`）/ `CUSTOM`（自选种子色 + 九种风格 + 色彩规范 2021/2025）。
- **中性族统一走 `CleanPalette.kt` 的 `applyCleanNeutrals`**：固定清冷浅灰白（浅色 `#F4F5F7` 底 / `#FFFFFF` 卡片 / `#ECEEF2` 抬升面）与冷炭黑（深色 `#101114` 底 / `#181A1F` 卡片 / `#1E2128` `cardContainer`），仅向 `primary` 轻偏 0.8%（深色 1.2%）。页面底在任意配色下保持中性，强调色只落在可交互元素与选中态上。
- **`surfaceTint` 恒为 `Color.Transparent`**，防止液态玻璃染层把整屏玻璃面染偏色。
- **装饰性元素不上强调色**（详情页「查看全部」入口统一用 `onSurfaceVariant`；区块标题 `SectionHeader` 与小节标题 `SectionTitle` 均不挂左侧竖线或装饰图标）。
- **选中态规范**（大面积保持中性，强调色落在前景、描边或轻透胶囊上）：
  - 底栏 / 侧栏选中：半透明轻胶囊 `onSurface @ 8%` + `primary` 图标与文字（SemiBold）。
  - 顶部无外框胶囊切页（`AppTabRow`）：选中项 `primary @ 14%` 淡主色胶囊 + `primary` SemiBold 文字，未选中透明底 + `onSurfaceVariant` Medium。
  - 取值 chip（`FilterChipButton`）：中性 `cardContainer` 底 + `primary` 描边 + `primary` 标签。
  - `TonalButton` 保持 M3 的 `secondaryContainer`；`WarningBanner` 用 8% 语义淡底 + 24% 0.5dp 语义细描边。
- **全项目零阴影**：禁止 `elevation` / `tonalElevation`；唯一例外为液态玻璃自带的高光边与内外阴影。
- **测速语义色**经 `LocalSpeedColors` 取（浅色 `#2E7D32` / `#E65100` / `#C62828`，深色 `#81C784` / `#FFB74D` / `#E57373`），不进 `secondary` / `tertiary`。
- **封面叠加物**用固定黑白（全圆角胶囊 `AppShapes.Button` + 黑 48% 底 + 白前景，角标圆用黑 55% 底），不铺底部渐变；**页图叠加文字/图标**用 `OutlinedText` / `OutlinedIcon`（白填充 + 1dp 深描边）。
- 封面占位底取 `outlineVariant`；窗口底色由 `MainActivity` 在 `setContent` 前按当前色板设置；`LocalContentColor` 由 `Theme.kt` 根部 `Surface` 提供。

### 液态玻璃

- **唯一入口 `Modifier.appGlass(shape, bodyColor, backdrop, minDimension)`**（`ui/theme/Glass.kt`），参数对齐 AVBox 源码常驻启用（`blur = 20dp`、`distortion = 30dp`、`bodyAlpha = 0.45f`、`refractionDepthRatio = 0.4f`、`ambientIntensity = 0.55f / 0.45f`、外阴影 8dp、内阴影下缘 4dp / `alpha = 0.3f`，API < 31 自动回落实心）。
- 三种落法：有源层（真模糊，底栏与 `FloatingTopBarScaffold` 顶栏采样带）/ 空源层（玻璃壳，仅跑 `blur()`）/ API < 31 实心回落。
- 体色在绘制期经 `rememberUpdatedState` 读取；边饰按短边相对 48dp（`TouchTarget`）等比缩放；浅色小件高光用纯白 + `SrcOver`；玻璃件淡入淡出需用 `CompositingStrategy.ModulateAlpha`，不得套会开离屏层的 `fadeIn`/`fadeOut`。
- `Surface` 配合玻璃时必须用 `glassSolidColor` / `glassSolidBorder` 让位；禁止把玻璃挂在带 `onClick` 的 M3 `Surface` 上（避免内部 MIS 撑出双同心圆），须用非点击 `Surface` + 自行挂手势。
- 底层为本地 vendor 的 `libs/backdrop/`，不要顺手升级。

---

## 三、卡片与弹窗组件规范

### 圆角 `AppShapes`（连续曲率）

| 令牌 | 数值 | 用途 |
|---|---|---|
| `Chip` | 10dp | 小矩形底（代码块、存储占用条、输入框） |
| `Cover` | 12dp | 封面图 |
| `Button` | 胶囊（50%） | 所有可点按钮、胶囊、chip、提示条 |
| `Card` | 16dp | 内容卡、列表行、告警条 |
| `GroupCard` | 24dp | 设置分组卡、居中弹窗外壳、弹层内卡片 |
| `Sheet` | 28dp | 底部弹层、阅读器浮起栏 |

映射到 M3 `AppM3Shapes`：`extraSmall`/`small`=Chip、`medium`=Card、`large`=Button、`extraLarge`=Sheet。

### 作品网格卡 `AlbumCard`

- **裸海报形态**（无外层白底框）：直接铺 3:4 封面（圆角 `AppShapes.Card` 16dp）+ 封面下方 6dp 落标题（与封面同宽），多选选中态给封面加 2dp 主色描边。
- 常规网格卡（分类 / 排行 / 搜索 / 书架）：标题 `bodyMedium` Medium 固定 2 行左对齐；阅读进度条贴封面底缘内侧（无进度不占位）；页边距 16dp、列距 12dp、行距 16dp。
- 紧凑卡（首页三列推荐 / 详情页推荐行，`compact = true` + `pagesAtTopEnd = true`）：封面仅右上角保留 1 枚页数/话数轻胶囊（不叠类别），标题 `bodyMedium` Medium 单行居中。

### 详情页首屏与区块

- **标准首屏 Hero**：无外层白底框，左侧 `124dp`（`Sizes.CardRow`）裸封面（`AppShapes.Card`），右侧 4 层信息自上而下排布：标题（`titleLarge`）→ 可点主色上传者链接 → 核心信息轻胶囊行（`AppShapes.Chip` + `surfaceContainerHigh`，突出类别、页数/话数、合集连载状态）→ 次要信息单行弱字（上传日期 · `#编号`）。
- **操作行**：主按钮 `开始阅读`（占剩余宽度）与右侧等高 42dp 圆形「收藏（支持长按选分组）」「下载 / 下载章节」按钮同行排布；顶栏仅保留等尺寸 40dp「返回」「回首页」「分享」三枚圆形玻璃键。
- **简介 / 标签 / 章节 / 内容预览**：小节标题统一走无左侧图标的 `SectionTitle`，右侧操作入口统一走 `SectionActionLink`（保持行高恒定、切换选择态不跳动）；简介默认折叠 3 行，文本视觉溢出时显示「展开 / 收起」并配 `animateContentSize(Motion.settleSize)`；章节卡选中描边 `1.5dp`。

### 沉浸式视图（可选样式）

由「设置 → 主题」顶部的「沉浸式视图」总开关控制（默认关闭，写入 `SettingsStore` 与 `themeMirror` 同步镜像，经 `LocalImmersiveView` 下发），同组顶部配 9:16 实时手机模拟图 `ThemePreviewBlock`（`ui/settings/ThemePreviewCard.kt`，联动配色、深浅色与开关态）。

- **封面氛围取色与无接缝羽化**：
  - `CoverPalette`（`ui/common/CoverPalette.kt`）在后台线程对封面做 24×24 饱和度加权主色采样并 LRU 缓存（仅 `WorkMode.OFF` 生效，工作场合模式退回主题纯底），按浅/深色温和混入 `background` 得到氛围色。
  - 封面图统一顶部对齐（`Alignment.TopCenter`），经 `CompositingStrategy.Offscreen` + `BlendMode.DstIn` 多段羽化将底缘淡出至透明，与外层单一连续 `ambientColor → background` 多阶 `lerp` 渐变无缝衔接，避免封面底缘出现水平分割线。
- **核心元信息胶囊 `HeroMetaPills`**（`ui/common/HeroMetaPills.kt`，首页轮播与详情页头图共用）：类别走淡主色底 + 主色细描边 + `Category` 图标 + `primary` SemiBold；页数/话数走 `cardContainer` 高对比轻胶囊 + `outlineVariant` 描边 + 书本/合集图标 + `onSurface` SemiBold；合集附加连载状态轻胶囊。
- **首页沉浸式轮播**（`ui/home/ImmersiveHomeHero.kt`）：从各推荐分组轮取首本并按 id 去重派生精选（最多 5 本，不额外发请求）；全宽出血至状态栏顶部，支持 5 秒自动轮播与 `isolateHorizontalScroll` 手滑隔离；底部居中落 `headlineSmall` 标题、`HeroMetaPills` 与胶囊/圆点分页指示器。
- **详情页沉浸式头图**（`ui/detail/ImmersiveDetailHero.kt`）：全宽出血封面 + 居中 `headlineSmall` 标题（长按查看完整标题）+ 可点主色作者短链 + `HeroMetaPills` + 单行弱色日期/`#id` → 通栏实心 `PrimaryButton`（不套液态玻璃，保持全屏第一主动作权重）→ 四枚居中无外框动作图标（收藏含长按分组 / 下载或章节下载 / 分享 / 回首页）→ 简介正文直接内联紧贴四图标下方（不另起「简介」区块标题，仍默认 3 行折叠 + `SelectionContainer` + `freeTextSuppressed` 门禁）；宽屏不拆标签至右栏。

### 封面 `AlbumCover`

四角落位（内边距 6dp）：常规卡左上页码/话数胶囊（走 `pagesLabel()`）、右上类别胶囊；紧凑卡（`pagesAtTopEnd = true`）页码/话数收至右上角、左上仅在有 AI 成品时显示徽标；左下多选勾选标记 + 收藏分组名（仅网格卡）；右下状态角标（♥ 收藏 / ⬇✓ 已缓存 / ⬇ 队列中，已缓存优先）。四边用 `Row` + `SpaceBetween`，占位侧带 `weight(1f, fill = false)` 防重叠。

### 列表行

- 每行独立 `AppShapes.Card` 卡片，行间 `Spacing.sm`（8dp），页边距 16dp。
- 左侧 92dp × 123dp 出血缩略图（右上仅压类别胶囊）；右栏上下 8dp、右 16dp，自上而下为两行标题、一行弱色元信息、平分宽度的 `RowActionButton`（多选态隐藏）。
- 进度条挂在卡片底部，起点贴封面右缘（`padding(start = ThumbRowTall)`），不占内容流。

### 设置卡 `SettingsCard`

- 组内相邻行无缝衔接（`gap = 0dp`），外圈四角取 `AppShapes.GroupCardCorner`（24dp）、内角 0dp；中间行与末行顶部画 0.5dp 缩进发丝线（左右 `Spacing.lg`）。
- 组间 `Spacing.xxl`（20dp）；底色 `cardContainer`；行组件自身不画底色与圆角。
- 分区标题用 `SettingsHeaderCard` 放在组内第一张卡；非行内容用 `SettingsContentCard`（最小 52dp、左右 16dp、上下 8dp，主题页传 16dp）；禁用整卡 alpha 0.45，行内禁用文字 alpha 0.38。
- 设置主页行首图标走 32dp 同色极淡圆底 + 18dp 鲜明色图标（`SettingsIconColors.kt`）；开关、单选、滑块统一走 `AppSwitch` / `AppRadio` / `AppSlider`（不使用默认 M3 `Switch` / `RadioButton` / `Slider`）。

### 居中弹窗与全局提示条

- **居中弹窗**一律走 `AppDialogShell` / `AppDialog`（`ui/common/AppDialog.kt`）：`AppShapes.GroupCard` + `cardContainer` + 零阴影 + `widthIn(max = Sizes.LoginCardWidth)` + `imePadding()`，底部等宽胶囊双按钮（左 `TonalButton` 取消，右 `PrimaryButton` 确认，破坏性确认换 `error` 底）。登录弹窗（`LoginDialog` / `AccountLoginDialog`）复用同一外壳。
- **全局提示条**（`AppSnackbarHost`）：实心不透明胶囊（`AppShapes.Button` + `cardContainer` + 0.5dp `outlineVariant` 描边），唯一入口 `LocalNotifier`。

---

## 四、按钮组件规范

- 全部按钮走 `ui/common/Buttons.kt` 胶囊包装件：`PrimaryButton` / `SecondaryButton` / `TonalButton` / `AppTextButton` / `PageActionButton`。
- 列表行尾按钮走 `RowActionButton`（高 30dp、`labelMedium` 11sp、胶囊、平分列宽）；内容区区块标题右侧的轻量动作统一走 `SectionActionLink`（无实心底，文字 + 可选箭头，支持 `emphasized` 主色高亮）；工具条并排胶囊动作走 `PillButton`。
- 小胶囊（`CountPill` / `PillButton` / `FilterChipButton`）统一 `labelMedium`（11sp）+ 12dp 内边距；`PillButton` 与 `CountPill` 共用 `PillSurface`（可点态由外层 `Box` 承接 48dp 触达槽与点击，内层 `Surface` 绘玻璃胶囊），保证并排时视觉完全一致。
- 图标键走 `IconButtonSurface`（圆形，工具条 30dp、顶栏返回键 40dp、浮起舱 48dp）。
- 分段控件统一走 `CapsuleSegmentedButton`（不用 M3 原生 `SegmentedButton`）；图标仅用于分节/切路，尺寸钉死 14dp（`IconInline`）。
- 覆盖 / 删除类动作必须先弹 `AppDialog` 确认，数字来自真实内容、比对集合而非数量差、只陈述已比对项。
- 多选批量操作统一走右下竖排 48dp 圆钮簇（`SelectionActionCluster`）：破坏性动作在最上不上主色，主动作在最下上主色，取消收藏用断心。
- 行尾尖括号仅画在跳转行（`ChevronRight`），下拉选择行画 `UnfoldMore`，禁用时同步变灰。

---

## 五、字体规范

`AppTypography` 是全 App 唯一字号来源，页面内不得写 `fontSize` 或 `fontFamily`。内置可变宋体 `NekoToonSerif` 四档字重：460 / 560 / 660 / 760，全部 `letterSpacing = 0sp`；`labelLarge` 在 `NekoToonTheme` 统一为 `SemiBold`。

| 槽位 | 字号 / 行高 / 字重 | 用途 |
|---|---|---|
| `headlineMedium` | 26 / 34 / Bold | 设置主页顶部大标题 |
| `headlineSmall` | 21 / 28 / Bold | 二级页顶栏标题 |
| `titleLarge` | 16 / 22 / SemiBold | 弹窗/弹层标题、空态标题、账号卡用户名 |
| `titleMedium` | 14 / 20 / SemiBold | 区块标题、设置行标题（`RowTitle` 覆写为 Medium） |
| `titleSmall` | 13 / 18 / Medium | 顶部 Tab、小节标题 |
| `bodyLarge` | 14 / 20 | 正文主力 |
| `bodyMedium` | 13 / 18 | 作品标题（网格/列表配 SemiBold，紧凑卡 Medium）、设置行当前值 |
| `bodySmall` | 11 / 15 | 说明文字、次要信息、列表行元信息 |
| `labelLarge` | 13 / 18 / SemiBold | 按钮、主胶囊文字 |
| `labelMedium` | 11 / 15 / Medium | 底栏 tab 标签、列表行尾按钮、小胶囊 |
| `labelSmall` | 10 / 14 / Medium | 角标、封面胶囊 |

标题单行省略，副标题不设 `maxLines`；设置行右侧当前值限宽 120dp。

---

## 六、导航栏与转场规范

### 结构（声明顺序即叠放顺序）

1. `Scaffold` —— tab 层（四页 `HorizontalPager`，`beyondViewportPageCount = 3`，`userScrollEnabled = false`）
2. 底部悬浮胶囊 + 右侧独立圆形搜索钮（宽屏改左侧常驻 `NavRail`）
3. `NavHost` —— 二级页，盖住底栏
4. 全局提示条 / 更新弹层 / 飞行封面浮层

### 底部与左侧导航

- **底栏**（`COMPACT`）：居中悬浮胶囊（高 58dp、最大宽 268dp）+ 右侧 58dp 圆形搜索钮，采样 pager 底部条带做液态玻璃折射；选中态为滑动 `onSurface @ 8%` 轻透胶囊 + `primary` 图标与文字（SemiBold），手势节点与选中胶囊同尺寸。二级页入场时用 `Motion.settleOffset` 从下缘滑出，与 `LocalBottomBarOverlap` 同相。
- **左侧栏**（`EXPANDED`）：自绘常驻竖栏（宽 80dp、条目高 64dp），选中胶囊与底栏同款（`onSurface @ 8%` + `Motion.tabIndicator` + `primary`），`LocalBottomBarOverlap` 为 0（阅读器除外），不挂底栏采样带。

### 悬浮顶栏

- **首页 / 书架顶部切页**：默认走无外框轻量胶囊切页 `AppTabRow`（`primary @ 14%` 淡主色选中胶囊 + `primary` SemiBold 文字，未选中透明底，嵌在 `TouchTarget` 48dp 槽位内，边距 top 8 / horizontal 16 / bottom 4）。首页套 `FloatingTopBarScaffold`（`TopScrim` 渐变遮罩），右侧附 40dp 玻璃显示级别圆钮。
  - **首页沉浸式模式**：左上角改用单选项液态玻璃下拉胶囊（`HomeHeader.kt`，仅外露当前选中项文字 + 旋转下箭头，点击弹出 `AppDropdownMenu` 切换「推荐 / 分类 / 排行」）；头图停在顶部时隐去 `TopScrim`，滚出头图或切至「分类 / 排行」后平滑淡入。
- **详情页与设置二级页**：走 `FloatingTopBarScaffold` / `SettingsSubPageScaffold` + `AppTopBar`（40dp 圆形玻璃返回键 + `headlineSmall` 标题），内容从顶栏与 `TopScrim` 背后滚过。详情页沉浸式加载出数据后顶栏仅保留返回键（回首页与分享收进头图图标行），`TopScrim` 随滚出头图平滑淡入。

### 页面外壳与手势

- 二级页挂 `Modifier.pageChrome()`（`background` 在 `windowInsetsPadding` 之前）；详情页沉浸式模式传 `edgeToEdge = true` 让头图出血至状态栏并自行处理顶部/底部系统栏让位；阅读器不挂，自铺纯黑并自行处理系统栏。
- 二级页层挂 `blockTouches()`（只消费 DOWN，绝不消费 MOVE）。

### 转场

- **封面形变**（卡片封面 → 详情页）与 **标签形变**（详情页标签 → 搜索框）：走 `EntryMorph.kt` 根浮层自绘矩形飞行，不走 Compose 共享元素；收回由 `MorphFlight.sync()` 按回退栈驱动，页面不自建 `BackHandler` 宣布退场；窗口尺寸变化时清空在飞状态。沉浸式视图下详情页头图非 3:4 比例，关闭封面形变（`MorphFlight.coverMorphEnabled = false`），详情页改走统一的弹簧右滑推入转场（标签形变不受影响）。
- **全部其余二级页（含全部设置二级页与阅读器）**：统一走左滑进、右滑出（位移 1/4 屏，`MaterialTheme.motionScheme` 弹簧 spec）。合集切话 reader → reader 走淡入淡出。
- **深浅色切换**：`ThemeReveal.kt` 抓窗口快照（`PixelCopy` 兜底 `View.draw`），从触点做圆形展开 / 收回裁剪动画。
- **返回键**：非首页 tab 滑回首页；首页 2 秒内再按一次退出。设置二级页禁止 `launchSingleTop`；搜索词入路由必须 `Uri.encode`。

---

## 七、空态 / 错误态 / 加载

全部收口在 `ui/common/StateViews.kt`，居中于窗口（补偿顶栏位移），文案区限宽 280dp：

- **空态 `EmptyBox`**：72dp 圆形徽章（`cardContainer` + 0.5dp `outlineVariant` 描边 + 32dp 图标）→ `titleLarge` 主句 → `bodyMedium` 说明 → 可选按钮。一态一图，工具基调，无语气词。
- **错误态 `ErrorBox`**：柔红 72dp 圆形徽章（10% `error` 底 + 22% `error` 描边 + `error` 图标）→ 常规色主句 → `[PrimaryButton 重试]` 与可选 `[TonalButton 详情]` → 可展开复制的等宽详情卡。异常转文案唯一入口 `Errors.kt`（`UiError(message, detail)`）。
- **加载 `LoadingBox`**：居中 M3 Expressive `LoadingIndicator`。
- 列表为空时工具条撤掉右侧动作键（`showActions = false`），不置灰。

---

## 八、阅读器覆盖层

阅读器自铺纯黑、自管系统栏，控制层**固定走暗色沉浸玻璃材质**（`readerDarkGlass`：深炭玻璃底 `#1A1D24` + 14% 白发丝边 + 柔白前景，不受应用浅/深色主题影响），分三块：**顶栏 · 底部综合控制面板 · 左侧亮度胶囊**（共用 `chromeVisible` 同进同出）。

- **顶栏**：顶部柔和黑→透明渐变托底，左侧独立 42dp 圆形暗色玻璃返回键，右侧紧凑暗色玻璃动作胶囊（目录 / AI / 自动滚动 / 收藏 / 下载），中间留白不吞拖拽（不用 `Surface`）。
- **底部综合控制面板**：底部透明→黑渐变托底 + 整块 `AppShapes.GroupCard` 暗色玻璃面板，将信息行（`ReaderInfoBar`：过 `maskedTitle()` 的标题 + 24 小时制 `HH:mm` + 旋转 90° 的横排电池图标）与进度条（`AppSlider`，柔白已读轨 + 22% 白未读轨）、页码、阅读设置整合为一体。
- **亮度胶囊**：左侧控制中心式 40dp（`IconButtonSlot`）竖直暗色玻璃胶囊（最大高 240dp），整条可点可拖、由底向上填充柔白水位 + 底部自适应反色太阳图标；进程级会话态不落盘，合集切话靠 `ReaderBrightnessScope` 进出计数避免互相覆盖。
- **合集切话**：`ChapterPullBox` 嵌套滚动阻尼拉伸（上限 120dp、阻尼 0.65、过 65% 松手切话，不认惯性），导航替换不增返回栈；目录走 `ChapterSheet`。
- **设置面板**（`ReaderSettingsSheet` / `ReaderAiSheet`）：`ModalBottomSheet` + 透明 scrim + 顶部分段胶囊（带 14dp 图标）+ `animateContentSize(Motion.settleSize)` + `GroupScroll`，内部控件统一走 `AppSwitch` / `AppSlider` / `CapsuleSegmentedButton`。
