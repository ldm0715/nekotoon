# UI / UX 设计规范

本项目现行有效的视觉规则。**代码中的 token 定义是唯一事实来源**
（`ui/theme/` 下 `Palette` · `Colors` · `Shape` · `Sizes` · `Spacing` · `Type` · `Motion`）。
页面内不得书写 dp / sp 字面量，一律从 token 取。

样式参照实现是 `AVBox/`（Compose 版 TVBox）；对齐它时读源码，不目测截图。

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

- **图标只有四档**：行内 16 / 行首 20 / 工具栏 24 / 空态 32。
- 触达下限 `TouchTarget` 48dp；工具条 / 搜索条高 48dp；胶囊高 32dp；列表行尾按钮高 32dp。
- 底栏胶囊 64dp；设置行最小高 64dp；分组选择行最小 52dp。
- 设置行圆形图标底 40dp / 内部图标 22dp；设置行右侧当前值限宽 120dp。
- 列表行缩略图宽 100dp（高 133dp）；详情页封面 126dp；首页横向卡片 140dp。
- 角标：网格 22dp / 列表 16dp。胶囊文字限宽 200dp；分组名限宽 240dp。
- 色板圆点 40dp。
- 图标键（`ui/common/Buttons.kt` 的 `IconButtonSurface`）：**圆形**，工具条上 32dp 直径
  （取 `ChipHeight`）、浮起舱里 48dp（取 `TouchTarget`）；两者的底与描边同源，浮起面的描边 1dp。
  （圆形是 M3 对图标键的定义 —— `IconButtonDefaults.shape` 就是 `CircleShape`。）
- 列表工具条：32dp 的控件在 48dp 的行里居中，**上下各留 16dp** —— 上面 8dp 在工具条自己
  （`ListToolbar` 的 `padding(top = sm)`），下面 8dp 在列表的顶部 `contentPadding` 里。
  ⚠️ 两边分着给，别把下面那 8dp 也挪进工具条：那样内容会被**永久**推下去 8dp，而不是
  留出一段可滚动的留白。
- **封面宽高比 `CoverAspect` = 3:4**（与官方 App、`/data/t/` 缩略图一致），全 App 封面唯一一份。
  详情页内容预览九宫格用 `PageAspect` 0.72（正文扫描页，与封面是两个值）。

### 动效 `Motion`

1. 位移 / 尺寸 / 缩放 → **spring**：`Spatial`(0.9/MediumLow 默认) · `Snappy`(1.0/Medium 小元素) ·
   `Settle`(0.82/Low 展开收起) · `Flight`(共享元素) · `Floor`(阅读器进出)。
2. 透明度 / 颜色 → **tween**：`fade()`。时长 `Instant` 80 / `Fast` 160 / `Medium` 240 / `Slow` 320。
3. 跟手拖拽 → **不用任何 spec**（pager 拖动、sheet 拖拽、pinch/pan）。松手吸附才用 spring。

不做动画的场景：阅读器纵向 seek、进度条拖动中的页码、**主题深浅与配色切换**。

页面转场用 `MaterialTheme.motionScheme`，页内小元素用 `Motion` 手写 spec — **两套并存，不要统一**。

---

## 二、全局颜色规范

- 整套配色由**种子色派生**（MaterialKolor），明暗各一套。来源二选一：
  `CUSTOM`（自选种子色 + 九种风格）/ `SYSTEM`（系统动态取色，Android 12 以下回落默认种子色）。
  默认 `CUSTOM` + `#528AD2` + `TonalSpot`。
- **任何来源的中性族都必须过 `remapNeutrals`**，彩度固定 6，明度固定档位：

| 语义 | 槽位 | 浅色 tone | 深色 tone |
|---|---|---|---|
| 页面底 | `background` · `surface` · `surfaceContainerLowest` | 95 | 6 |
| 卡片 | `surfaceVariant` · `surfaceContainerLow` · `surfaceContainer` | 100 | 12 |
| 抬升面 | `surfaceContainerHigh` · `surfaceContainerHighest` | 97 | 17 |
| 设置卡 | `surfaceBright`（扩展属性 `cardContainer`） | 100 | 24 |

- **全项目零阴影**：层次只靠明度差。禁止 `elevation` / `tonalElevation`
  （后者会把 `surfaceTint` = primary 染上来）。
- 深色页面底**不用纯黑**（tone 6）。
- **一套配色内只有一个强调色**：按钮 / chip / 底栏 / 设置行的「选中」必须同色。
- **药丸的「底色」与「选中色」是两件事。**
  底色**恒有、恒中性**：`cardContainer` + `outlineVariant` 描边 —— 一个 chip 永远在显示一个
  **当前取值**（「全部分类」「默认」本身就是被选中的那一个，不是「没选」，所以未选中态也有底）。
  **选中 / 生效**才上 `secondaryContainer` + `onSecondaryContainer`（取值标记、列表工具条、
  分组胶囊、Caution 横幅）。禁止 `surfaceVariant`（已让给卡片色）与任何中性族的**选中**槽位
  （被 `remapNeutrals` 钉死，不随配色风格变）。
  **列表行尾的动作按钮不算药丸** —— 一屏十几行各挂两个实心药丸会把强调色摊薄，见第四节。
  ⚠️ **M3 组件自带一批不在我们梯子里的尺寸**（如 `FilterChipDefaults.IconSize` 是 **18dp**、
  `FilterChipDefaults.Height` 是 32dp）。要往这些组件里塞图标，**必须显式传
  `Modifier.size(Sizes.IconInline)`**，别让 18dp 这种值漏进界面 —— 它不是我们的四档之一。
- **测速语义色不随色板变**，经 `LocalSpeedColors` 取：
  浅色 `#2E7D32` / `#E65100` / `#C62828`，深色 `#81C784` / `#FFB74D` / `#E57373`。
  不得塞进 `secondary` / `tertiary` 槽位。
- **压在封面图上的叠加物用固定黑白，不用主题色**（它压的是图片，明暗主题下应一致）：
  角标底与文字胶囊底 = 黑 55%，前景白。**封面不再铺底部渐变**。
- 封面占位底 = `outlineVariant`（不可用 `surfaceVariant`，浅色下即白，会看不见）。
- 窗口底色由 `MainActivity` 在 `setContent` **之前**按当前色板设置；
  `res/values*/colors.xml` 的 `window_background` 只是进程起来那几帧的兜底。
- `LocalContentColor` 的唯一来源是 `Theme.kt` 根部那层 `Surface`，必须包住全部 content。

---

## 三、卡片组件规范

### 圆角 `AppShapes`（按元素尺寸拉开：越小越方）

`Chip` 6 · `Cover` 8 · `Button` 6 · `Card` 12 · `GroupCard` 28 · `Sheet` 20。
映射到 M3：`extraSmall`=Button、`small`=Chip、`medium`=Card、`large`=Button、`extraLarge`=Sheet。
**内容卡 12dp 与设置分组卡 28dp 故意不同值，不要统一。**
`Chip` 与 `Button` 同值也是刻意的 —— 一屏十几行的列表行尾各挂两个按钮，圆角一大就抢焦点。

### 作品网格卡 `AlbumCard`

- 圆角 12dp，底 `surfaceContainerLow`；多选选中态换 `secondaryContainer`（画在**卡片底面**，
  封面不再盖住它）。
- 结构 = **3:4 出血封面** + 卡片底面的文字区（标题 `bodyMedium` SemiBold，固定两行）。
- **高度恒定**：标题 `minLines = maxLines = 2`，文字区末尾那条进度条的槽位**无条件占位**。
- 默认 2 列；页面边距 16dp、列间距 8dp、行间距 16dp（竖缝约横缝 2 倍，与首页横行一致）。
- 类别 / 页码在**封面胶囊**里；书架「收藏」列额外把**分组名**放封面左下角。

### 封面 `AlbumCover`（所有封面的唯一入口）

叠加物按**四个角各占一边**排（照官方 App 的卡片）：

| 角 | 放什么 |
|---|---|
| 左上 | 页码胶囊 |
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

- **每行一张独立卡**：圆角 `AppShapes.Card`(12dp) 四角，行间 `Spacing.sm`(8dp)，页面边距 16dp。
  （不是「整列一张大卡 + 2dp 缝」—— 那个形状已废弃，一屏排下来像一堵墙。）
- 缩略图 100dp × 133dp，**出血贴死卡片左上角**：行内没有四周内边距，
  左 / 上 / 下的圆角由卡片的 `clip` 提供，缩略图**不再自己 `clip`**。
- 文字列上下各 8dp、右 16dp，元素间距 4dp —— 这组值是算出来的：
  右栏必须 ≤ 缩略图的 133dp，否则卡片被文字撑高、缩略图下方露出卡片底色。
- 自上而下：标题（`bodyMedium` SemiBold，固定两行）→ 元信息一行 → 进度条槽位（无条件占位）
  → 动作按钮（`SecondaryButton` 平分列宽；多选态不渲染）。
- 元信息是**一行弱色小字**（`bodySmall` + `onSurfaceVariant`），段间 ` · `、超出省略，**无图标**。
  值自带单位的（`24P`）不写标签，裸值（日期）必须写（`上传：2024-09-17`）。
- 缩略图只压类别胶囊（右上）；页码、进度、日期只在右栏，不在封面上重复。

### 设置卡 `SettingsCard`

- 底色 `cardContainer`（= `surfaceBright`），外角 28dp、内角 4dp。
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
  一律走包装件，它们统一传 `AppShapes.Button`（10dp）：
  `PrimaryButton`（主色实心）· `SecondaryButton`（描边）· `TonalButton`（`secondaryContainer` 实心）·
  `AppTextButton`（文字）。
- 设置二级页的**提交型主动作**用 `PageActionButton`：**通栏、直接铺在页面背景上**。
  不得再用卡片包裹按钮（药丸悬在矩形卡里会形成视觉断层）。次级动作放分区头卡右侧。
- **破坏性 / 中途取消用 `TonalButton`，不用描边** —— **设置页**上空心会被读成「不可点」。
  要更轻用 `AppTextButton`。
- **列表行尾反过来**：一屏十几行，实心药丸会把强调色摊薄，所以次要动作（收藏 / 下载 /
  删除）用 `SecondaryButton`，**平分列宽、标签居中**，且三处一起压低存在感：
  高度 `Sizes.ButtonRow`(32dp) 而不是 M3 默认的 40dp、描边走 `lightButtonBorder()`
  （`outlineVariant` 而不是 `outline`）、**不放图标**。
  ⚠️ **别用无边框的文字按钮** —— 按钮的位置和边界都读不出来。
  ⚠️ 下载页那两个按钮**例外，必须留图标**：那里图标本身带状态（▶ 还是 ⏸）。
  主色实心 `PrimaryButton` 只留给每行**唯一**那个主动作（下载页的「开始」、缓存页的「阅读」）。
- **窄容器必须传 `contentPadding = Spacing.md`**：默认 24dp 会让列表行内并排的两个按钮
  文字折行或被省略号吞掉。
- 页内「添加一项」用 `SettingsActionRow` 放在列表卡最后一行（行首 20dp 朴素图标），
  不用悬在卡里的药丸按钮。
- **图标键走 `IconButtonSurface`，没有文字**：一枚图标坐在 `cardContainer` + `outlineVariant`
  的底上（同底栏胶囊、下载页浮起舱，**零阴影**）。形状**默认圆形** —— 这也是 M3 对图标键的
  定义（`IconButtonDefaults.shape` = `CircleShape`）；工具条上传 32dp、浮起舱传 48dp，只差尺寸。
  ⚠️ **可见尺寸与触达区是两件事，两句修饰符的顺序不能反**：外层的
  `minimumInteractiveComponentSize` 只负责在**布局里让出 48dp 的槽位**（触达区本身由系统在
  输入层扩展，M3 `InteractiveComponentSize.kt` 的原话），内层的 `size` 才定住可见的底。
  反过来外层会把整棵子树钉死在 `size` 上，槽位就没了。
- 视觉尺寸小于 48dp 的可点元素必须把触达区撑到 48dp（做法见上一条）。
- **多选态的底部操作条**（`SelectionActionBar`）是一条**贴内容宽**的浮起小胶囊：
  高 `ToolbarHeight`(48dp)、靠右下、左右 16 / 离底 12，与底栏胶囊同一套浮起手法。
  **不铺满整行** —— 它是临时出现的操作簇，不是常驻底栏，铺满会和真底栏抢分量。
  里面的项走 `SelectionAction`：**无底色的图标 + 文字**。
  ⚠️ **不能用实心按钮** —— 那层胶囊自己已经是浮起面，再放实心按钮就是**一层底套一层底**，
  读起来像两块矩形贴在胶囊里（底栏胶囊里的 tab 同理，那一层里只有图标和文字）。
  每行只有**唯一**那个主动作传 `emphasized = true` 上主色。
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
| `labelMedium` | 12 / 16 / Medium | 次要标签、底栏 tab 标签 |
| `labelSmall` | 11 / 16 / Medium | 角标、封面胶囊 |

- **`letterSpacing` 全部归零**（界面是纯中文，M3 默认字距是为拉丁文调的）。
- **不指定 `fontFamily`** —— 钉不住（OEM 字体配置优先级更高），也不该钉。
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
- 底栏是一条**浮起的胶囊**，放在 `Scaffold` 的 `bottomBar` slot（内边距由 Scaffold 免费给）：
  高 64dp，左右 16dp、离底 12dp，`RoundedCornerShape(percent = 50)`，
  底 `cardContainer` + 1dp `outlineVariant` 描边，自带 `navigationBarsPadding()`，
  **无 elevation**。
- 选中态：`secondaryContainer` 高亮小胶囊 + `onSecondaryContainer` 图标与文字 + SemiBold；
  未选中 `onSurfaceVariant` + Normal。图标未选描边 / 选中填充，24dp，
  标签 `labelMedium`，图标与标签间距 2dp，指示器动画 `Motion.Snappy`。
- 有二级页压上来时底栏隐藏。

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

- **四个二级页与阅读器共用同一套**：左滑进入、右滑退出，四个方向两两相反，
  位移 **1/4 屏**，曲线取 `MaterialTheme.motionScheme` 的
  `defaultSpatialSpec`（位移）/ `defaultEffectsSpec`（透明度）。
  `motionScheme` 是 composable，须在 `NavHost` 外读好再捕获进 lambda。
- tab 层不在 `NavHost` 里，**不参与页面转场**（返回时列表原样露出，滚动位置不变）。
- 切 tab 是独立路径：`Motion.tabSwitch()` —— 相邻 240ms，每多跨一页 +80ms，封顶 320ms。

### 路由

- 设置二级页是**同一个 destination**（`settings/{section}`），跳它**禁止 `launchSingleTop`**
  （会复用栈顶导致返回栈不长）。跳别的 destination 可以用。
- 关键词进搜索页必须 `Uri.encode`（标签里有 `/` `&` `#` 和空格）。
- 返回键：非首页 tab → 滑回首页；首页 → 2 秒内再按一次退出。
