# 设计 token 统一化（阶段一）

> 阶段一：抽出色板 / 字号 / 间距 / 圆角四类 token，收敛封面与标题的工作场合模式防线。
> **页面结构尚未重排**（那是阶段二~四），所以这一轮之后外观会变，但信息架构不变。

## 起因

界面被评审指为「信息层级、组件语义和间距规则都不统一」：几乎所有东西都是
大圆角深灰容器 + 描边胶囊按钮，视觉重点被冲淡。核实后大方向成立，
但**审核意见里有五条是误判**，见文末「哪些没改」。

---

## 一、四类 token 拆成四个文件

| 文件 | 内容 |
|---|---|
| `ui/theme/Colors.kt` | 色板（改） |
| `ui/theme/Shape.kt` | 圆角（新建） |
| `ui/theme/Spacing.kt` | 间距（新建） |
| `ui/theme/Type.kt` | 排版（新建） |
| `ui/theme/Theme.kt` | 接线（改） |

不合成一个 `Tokens.kt`：这四类的**变化频率和审查方式不同** —— 颜色要对着对比度核、
圆角要对着 M3 槽位核、间距要对着网格算式核、字号要对着中文排版核。分开之后
每次 commit 的 diff 天然按关注点分开，不会被无关改动干扰。

间距用普通 `object` 而非 `CompositionLocal` —— dp 不随主题变化，
包一层没有收益，还会挡住 `Arrangement.spacedBy(Spacing.md)` 这类非 composable 上下文。

---

## 二、配色：结束「两套强调色并存」★

这是本次最实质的修复。

之前 `primary` 是降饱和 iOS 蓝 `#528AD2`，但 `primaryContainer = #B2DFDB`、
`secondaryContainer = #CCE8E4`、`secondary = #4A6360` **全是青绿** ——
是从 Material 默认模板残留的，和 primary 不是一个色系。

后果：`FilterChip` 选中态、`NavigationBar` 的 indicator、设置页的选中行
**全部走青绿 container，只有按钮是蓝**。同一种「选中」语义在不同组件里颜色不一样。

现在统一到蓝：`primary` 不动，把 container 族从青绿改成蓝族。

| 槽位 | 浅色 | 深色 |
|---|---|---|
| `primaryContainer` | `#D6E3FF`（原 `#B2DFDB`） | `#22436E`（原 `#1A6B6B`） |
| `secondary` | `#455E75`（原 `#4A6360`） | `#B6C9DC`（原 `#B1CCC8`） |
| `secondaryContainer` | `#D3E4F8`（原 `#CCE8E4`） | `#2A3F55`（原 `#334B48`） |
| `onPrimary`（深色） | — | `#002F51`（原 `#003737`，青绿底的深色） |

### ⚠️ 深色方案原本整个漏掉了 `tertiary`

`DarkColors` 只覆盖了 primary / secondary / background / surface / outline，
**没给 tertiary**。`darkColorScheme()` 没给的值会回落到 M3 默认 —— 深色下是**紫色**。
任何用到 tertiary 的组件都会在深色模式冒出一块和整套配色无关的紫。这次补齐了四条。

### 页面底色：深色不再用纯黑

`GroupedBgDark` `#000000` → `#101112`，卡片 `#1C1C1E` → `#1A1C1E`，
描边 `#38383A` → `#303236`。纯黑在 OLED 上大面积拖动有拖影，
而且会让卡片显得是「浮在黑上」而不是「分组的底」。

⚠️ **四处必须同改**，任一处不同步冷启动第一帧就跳色：
`Colors.kt` 的 `GroupedBg*`、`MainActivity.WINDOW_BG_*`、
`res/values/colors.xml`、`res/values-night/colors.xml`。

---

## 三、圆角：按元素尺寸拉开

原来是 `extraSmall = small = 12dp`、`medium = 20dp` —— chip / 按钮 / 输入框 / 卡片
全挤在 12–20dp，所有东西都是同一个圆润度的胶囊，缺少结构。

现在 `AppShapes` 给了命名 token，并按元素尺寸排序：标签 6 / 封面 8 / 按钮 10 / 卡片 12 / 弹层 24。

### ★ 坑：M3 的按钮形状**不受 `Shapes` 控制**

反编译 `material3:1.4.0` 核实：

```
ButtonSmallTokens.ContainerShapeRound   = CornerFull    → ShapesKt.fromToken 直接返回 CircleShape
ButtonSmallTokens.PressedContainerShape = CornerSmall   → MaterialTheme.shapes.small  ★
```

两条结论：

1. 按钮静止态是**硬编码胶囊**，改 `MaterialTheme.shapes` 对它完全无效。
   「描边胶囊按钮」这条评审意见，不包一层包装件是改不掉的 →
   新增 `ui/common/Buttons.kt`（`PrimaryButton` / `SecondaryButton` / `AppTextButton`）。
2. 按钮的**按下态**读 `Shapes.small`。所以把 `small` 从 12dp 改成 6dp 之后，
   任何没显式传 `shape` 的 `Button`/`OutlinedButton` 会在按下时从胶囊突变成
   6dp 圆角矩形。**改 `small` 和转换按钮调用点必须同批做完** ——
   本次共 9 处（`SettingsScreen` 6 / `DetailScreen` 2 / `StateViews` 1）。
   `TextButton` 的 17 处不用动（容器透明，按下态看不出来）。

---

## 四、排版：钉 letterSpacing，不换字体

M3 默认 `Typography` 的 `letterSpacing` 是**为拉丁文调的**（`bodyMedium` 0.25sp、
`labelSmall` 0.5sp）。拉丁文靠字距拉开小写辨识度；汉字是等宽方块字，
正字距只让整行显得松散、显旧。界面是纯中文的，所以全部归零。

同时显式钉 `FontFamily.SansSerif` —— 不指定时字体由系统决定，
OEM 皮肤（各家「字体」设置）可以把它换掉。

`titleLarge` / `titleMedium` 提到 SemiBold，供详情页标题与区块标题用。

---

## 五、组件抽取

| 文件 | 作用 |
|---|---|
| `ui/common/AlbumCover.kt` | **封面图的唯一入口**，工作场合模式三分支收在一处 |
| `ui/common/Buttons.kt` | 统一按钮形状（见上） |
| `ui/common/SectionHeader.kt` | 区块标题 + 可选右侧动作 |
| `ui/common/SettingSection.kt` | 设置页分组容器（**不套卡片**，靠标题 + 分割线分组） |
| `ui/common/RouteListItem.kt` | 线路类设置项统一（选中态 = 左侧 3dp 色条，不再是整张青绿卡） |

### ★ `AlbumCover`：把工作场合模式从「约定」变成「结构」

之前 `AlbumGrid`、`DetailScreen`、`DownloadTab` **各写了一遍**封面的三分支
（`NO_IMAGES` → `#id`；否则 `workSafeImageModel`）。任何一处写漏，
那一页就整页泄露原图 —— 而作者自测时是正常模式，看不见。

现在三处 `AsyncImage` 收敛成一处，另加一条**源码扫描测试**
`app/src/test/.../ui/WorkSafeGuardTest.kt` 把契约钉成可执行的：

- `AsyncImage` 只允许出现在 `AlbumCover.kt` 与 `PageImage.kt`（阅读器整页图，
  带域名降级链，不是封面）
- 渲染作品标题的文件必须同时调 `maskedTitle`

测试里特意先断言源码根存在 —— 否则路径假设一旦失效，
它会在空文件列表上**静默通过**，变成安慰剂。

---

## 六、顺带修掉的

| 现象 | 根因 | 修法 |
|---|---|---|
| 「下划线横跨整个页面」 | M3 `TabRow`/`PrimaryTabRow` 默认在 tab 条底部画一条**通栏 `HorizontalDivider`** | `divider = {}`；同时 `TabRow` 已废弃，迁到 `PrimaryTabRow` |
| 首页与分类页卡片尺寸会漂 | `RecommendPane.COLUMNS` 和 `AlbumGrid.DEFAULT_COLUMNS` 是**两个独立字面量** | 统一引用 `DEFAULT_COLUMNS`；`COVER_ASPECT` 同理 |
| 封面尺寸在收紧边距后会掉 | 页面边距 10dp → 16dp 会让封面从 106dp 掉到 102dp（低于实测可读下限） | **封面出血**铺满卡片宽度：115.7dp，比原来还大 |

封面算式（屏宽 395dp，边距 16dp，列间距 8dp，3 列）：

```
卡片宽 = (395 − 16×2 − 8×2) / 3 = 115.7dp
封面宽 = 115.7dp   ← 出血，不留内边距；原方案留 6dp 内边距只有 102.3dp
```

---

## 七、图标：换掉「不要引入 extended」的决定

原 `AppNav.kt` 注释明确写了不要引入 `material-icons-extended`（+10MB）。
本次改为引入，理由是 core 只有 **49 个图标**，`FilterList` / `Download` /
`Bookmarks` / `Speed` 一个都没有。版本目录里**显式钉死 `1.7.8`** ——
该 artifact 已被 Google 冻结（官方停止更新并移出 Material 3），
不钉版本的话哪天 BOM 不再管理它就是构建失败。

`release` 的 `isMinifyEnabled = false`，所以那 10MB 不会被 R8 裁掉。

---

## 八、哪些没改（评审意见里经核实是误判的）

| 评审意见 | 核实结果 |
|---|---|
| 「正文是宋体/衬线字，换成 Noto Sans SC」 | 全项目**零** `fontFamily`、零 `Serif`、零 `.sp`，走 M3 默认 Roboto + 系统 Noto Sans CJK，本来就是无衬线。只做字距归零 + 钉死 `SansSerif` |
| 「推荐/分类/排行改成 TabRow」 | 已经是 `TabRow`。真正的问题不是结构而是那条通栏分割线，已修 |
| 「封面固定比例、文字最多两行」 | 已经是 `aspectRatio(0.72f)` + `maxLines = 2` |
| 「标签用可换行 AssistChip」 | 已经是 `FlowRow` + `AssistChip` |
| 「顶部加筛选入口图标」 | 接口（`act=home` / 分类 / 排行）**没有排序或筛选参数**，加了就是死按钮 |

评审没提到、但核实出来的另外两个真问题（详情页无返回入口、深色漏配 tertiary）
分别在阶段三和本次修复。

---

## 九、验证

- `./gradlew assembleDebug` 通过
- `./gradlew testDebugUnitTest` 通过（45 → **48** 个单测，新增 3 个防绕过测试）
- 真机待确认：首页 / 书架 / 详情 / 设置四页无布局塌陷，
  以及工作场合模式三档（正常 / 马赛克 / 不出图）行为不变

---

## 十、别踩回去

1. `surfaceVariant` 被刻意让给卡片色（浅色下是白），**占位色只能用 `outlineVariant`**。
   评审说「占位别用一片灰」的正解是**加内容**（`#id` / 占位图标），不是换底色 ——
   换 `surfaceVariant` 或 `surfaceContainerHighest` 在浅色下都是白，等于看不见。
2. 刻意不支持 Material You 动态取色：会把这套有取向的配色整个覆盖掉。
3. 设置页必须保持单 `LazyColumn`，分组只能铺平成 `item{}`。
4. 推荐 tab 不能嵌 `LazyVerticalGrid`（无限高约束直接崩）。
5. 书架 tab 内容必须包 `Box(Modifier.weight(1f))`。
6. `ZoomablePage` 的手势契约不能动：单指未放大时**完全不消费**事件。
7. 改页底色时上面第二节列的四处在同一次提交里改完。
