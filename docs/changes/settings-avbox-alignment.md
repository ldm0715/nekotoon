# 设置页对齐 AVBox：卡片底色、二级页统一、主题页重建、文案精简

> 2026-09-20。接在 [`ui-refresh.md`](ui-refresh.md) 之后的第二轮。
> 用户看过第一轮的结果后提了四条：卡片背景「跟 TVBox 源码不一样」、二级页「样式全不统一、
> 按钮出现断层」、文案「把用户当傻子」、主题页「除液态玻璃外全部照搬 AVBox」。

---

## 一、四个问题的根因

### 1. 卡片背景为什么不一样 —— 槽位取错了

AVBox 的 `SettingsCard` 取 `cardContainer`，而它就是 **`surfaceBright`**
（`AVBox/.../ui/theme/Color.kt` 一行：`val ColorScheme.cardContainer get() = surfaceBright`）。
选项抽屉里的卡片也显式传 `surfaceBright`（`BottomSheet.kt:110`）。

本项目第一轮用的是 `surfaceContainerLow`。看 tone 值就清楚差在哪：

| | 页面底 | 卡片 |
|---|---|---|
| AVBox 深色 | `surfaceContainer` = 12 | `surfaceBright` = **24** |
| 本项目第一轮深色 | `background` = 6 | `surfaceContainerLow` = **12** |

**本项目的「卡片」正好是 AVBox 的「页面底」。** 深色下整页看起来就是 AVBox 的底色铺满全屏、
卡片浮不起来。这不是「像不像」的主观问题，是取值差了一整档。

修法：`Colors.kt` 加同名扩展 `cardContainer = surfaceBright`；`Palette.kt` 的 `remapNeutrals`
**显式接管 `surfaceBright`**（深 24 / 浅 100）。浅色不用 AVBox 的 98 —— 与纯白差 2 档肉眼无从分辨，
而 100 能保住 95→100 这段已验证过的 ΔL\* 余量（98 对 95 只剩 3，贴着测试下限）。

### 2. 「断层」是什么 —— 药丸按钮悬在矩形卡里

第一轮把每个二级页的按钮都塞进 `SettingsContentCard`，而且每页塞法都不同：

| 页 | 第一轮的做法 |
|---|---|
| 下载位置 | 两个按钮**并排**在一张孤卡里（主色 + 描边） |
| WebDAV 备份 | **两张**各含一个按钮的孤卡：「测试连接」描边非通栏、「立即备份」主色通栏 |
| 存储管理 | 头卡 + 一张含说明文字与描边按钮的卡 |
| DoH | 两个描边按钮并排在孤卡里 |
| WebDAV 文件夹 | 主色按钮在孤卡里；「上一级 / 回到入口」两个文字按钮又在另一张卡里 |

一个 10dp 圆角的药丸浮在 28dp 圆角的矩形卡中央，四周留着一圈卡片底色 —— 这就是「断层」。
AVBox 里**根本没有**这种结构：它的动作要么是行、要么是头卡右侧的 `TextButton`、要么是抽屉。

### 3. 「不统一」是什么 —— 五个页面五套骨架

- 线路页用 `LazyColumn` + 每组各自 `padding(horizontal)`，其余页用 `Column + verticalScroll` + 页面级 padding
- 恢复页 / 文件夹页各自手写 `BackupRow` / `ActionRow` / `FolderRow`，几何「对齐 `SettingsRowShell`」全靠注释约束
- 恢复页的箭头是 `KeyboardArrowRight`（细箭头带杆），其余页是 `ChevronRight`（粗 V）
- 下载页的迁移进度块里各元素自带 `padding(lg)`，与外层 `SettingsContentCard` 的 16/12 叠成两层
- 横幅：线路页的两条常驻横幅铺在滚动区**外面**，与内容不在同一坐标系

### 4. 文案 —— 副标题三句话起步

`SettingsHeaderCard.subtitle` 普遍两到三句，确认框普遍三段。例：WebDAV「连接」头卡
「填写服务商提供的 WebDAV 入口（通常以 /dav/ 结尾），文件夹在下一页点选。仅支持 Basic 认证，
不支持 Digest。该配置不参与系统备份，换机后需重新填写。」—— 三句里两句对操作没帮助。

---

## 二、做了什么

### 按钮语言（三条规则，全部二级页统一）

1. **提交型主动作**（每页至多一个）→ `PageActionButton`：通栏、**直接铺在页面底上**，
   放在所属分组下方，两者之间 `Spacing.md` 12dp（**比组间距 28dp 紧**，否则看不出归属）。
2. **重置 / 次级动作**（恢复默认、测试连接、重试、上一级）→ `SettingsHeaderCard(action = …)`，
   头卡右侧的 `AppTextButton` / `IconButton`。**始终显示、不可用时置灰**（不按条件隐藏 ——
   「按钮不存在」与「当前已是默认」两种状态无法区分，线路页早有此约定）。
3. **「添加一项」**（添加端点、新建文件夹）→ 列表卡的**最后一行** `SettingsActionRow`。

`SettingsContentCard { PrimaryButton / SecondaryButton }` 这种用法**全部删除**。破坏性动作
（清除缓存、放弃迁移）用 `PageActionButton(primary = false)` 描边。

### 骨架（一份模板）

```kotlin
Column(Modifier.fillMaxSize()) {
    AppTopBar(onBack = onBack, title = …, actions = { /* 仅 ⓘ */ })
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.lg).padding(bottom = Spacing.xl),
        verticalArrangement = Arrangement.spacedBy(Spacing.xxl),
    ) { /* 横幅区 / SettingsGroup / Column(md){ SettingsGroup + PageActionButton } */ }
}
```

线路页改回 `Column`（线路条数有限）；恢复页 / 文件夹页的私有行组件删除，改用
`SettingsRow` / 新增的公共 `SettingsActionRow`（朴素 20dp 图标 + 标题 + 可选尾部，
**不是**彩色圆底 —— 圆底是主页入口行的专用语言）。

### 主题页（照搬 AVBox `ThemeSettingsPage`，去掉液态玻璃那一组）

五件套：主题模式（`CapsuleSegmentedButton`，Expressive `ToggleButton`）→ 自定义主题开关 →
预设色卡（8 张、真实配色缩略图、`Dispatchers.Default` 上生成）→ 自定义颜色（HSV 色轮取色器）
→ 配色风格（9 种 `PaletteStyle` 的 `FilterChip`，用 `FlowRow` 折行而非 AVBox 的横滚）。

数据模型从「7 个固定色板 id」换成 AVBox 的四元组 `(source, mode, seed, style)`：
- `ThemeSource.SYSTEM` = Material You 壁纸取色；`CUSTOM` = 种子色 + 风格。**默认 CUSTOM**。
- 存量的 `THEME_PALETTE` id 在**读取时**迁移到种子色（`resolveThemeSeed`，纯函数、有单测），不写回。
  「中性」必须连 `Neutral` 风格一起迁 —— 用 `TonalSpot` 派生出的 primary 与默认蓝几乎一致。
- 冷启动镜像同步扩到四元组；镜像里没有种子色时回落到旧 id 的迁移结果，与 Flow 一致。
- `appColorScheme(context, source, seed, style, dark)` 是**唯一分支点**，`WnacgReaderTheme` 与
  窗口底色都走它 —— 两处不可能算出不同底色。

设置首项「配色」改名「主题」。

### 文案

原则：副标题一行、只说「这项是什么」；控件本身能表达的状态不复述（开关行不写「已开启」）；
排障长文进顶栏 ⓘ。**保留但压成一句**的五条安全 / 数据后果：

| 在哪 | 保留的一句 |
|---|---|
| 显示级别 → 马赛克 | 原图仍会下载到缓存（2026-09-20 已按要求删除该句） |
| 代理检测页底 | 路由器上的代理检测不到 |
| WebDAV http 横幅 + 确认框 | 账号密码会明文传输 |
| 恢复确认框末行 | 不会删除任何现有内容 |
| 下载位置确认框 | 别选相册目录；同盘复制期间占两份空间 |

---

## 三、推翻了上一轮的三条「否掉」

[`ui-refresh.md`](ui-refresh.md) §三 列为否掉的以下三项，本轮**由用户明确拍板**改为实现。
后续 agent 看到那边的记录**不要再改回去**：

| 上一轮否掉 | 本轮 | 为什么变了 |
|---|---|---|
| 系统动态取色（Material You） | 实现，作为 `ThemeSource.SYSTEM` | 用户要「完全照搬」。原顾虑「辨识度归零」由**默认 CUSTOM** 化解 —— 要壁纸取色得自己去关开关；「Android 12 以下没有」由回落默认蓝化解，不会退成 M3 紫基线 |
| 自定义种子色 / 配色风格选择器 | 实现 | 同上。8 张预设色卡只是快捷入口，不再是「全部可选项」 |
| AVBox 的分段连体设置卡 | 第一轮已实现（`SettingsCardPosition`），本轮沿用 | 那条否决在第一轮后期就已被推翻，索引没更新 |

⚠️ 系统取色的 scheme **不能原样用**：M3 浅色下 `surface` 与 `surfaceBright` 同为 tone 98，
设置卡片会与页面底同色而整个消失。所以 `systemColorSchemeFor` 仍过 `remapNeutrals`，
中性族色相取系统方案的 `primary`。

---

> **2026-09-20 主题页两处微调**（都只改观感，不动数据）：
> 1. **色卡圆角 28dp → 16dp**（AVBox 的值）。28dp 是**设置分组卡**的尺度，
>    色卡一屏十来个，用同样的圆角会把四个角啃掉一大块。
> 2. **主题页那几张内容卡的上下内边距 8dp → 16dp**（`SettingsContentCard` 新增
>    `verticalPadding`，只有 `ThemeCard` 传 16）。
>
> ⚠️ **要「松一点」就加卡片的边距，别去动里面的元素。** 这条踩过两次：
> 先试了「色卡从四列改三列」（加宽元素），再试了「色卡改宽高比 0.8」+
> 「分段控件撑到 48dp」（改高元素）—— 用户两次都打回来，原话是
> *「包裹这些元素的外面的那个条 bar，你怎么去动元素啊」*。
> 元素该多大还多大，留白由**卡片自己**给。

## 四、别踩回去

- **`SettingsCard` 的底色是 `cardContainer`，不是 `surfaceContainerLow`。** 后者是全 App 其余
  卡片（列表项、下载行）的底色，两者在深色下差一整档，改回去就又是「背景不一样」。
- **`remapNeutrals` 里 `surfaceBright` 的接管不能删。** 删了浅色下它会回到生成值 98，
  `PaletteContrastTest` 的「页面底与设置卡有可辨识的明度差」只剩 ΔL\* 3、贴着下限。
- **选项抽屉的面板底色是 `background`，不是 `surfaceContainer`。** 本项目 `remapNeutrals` 把
  `surfaceContainer` 映射成卡片色（浅色 tone 100），面板会比卡片还亮，卡片反而塌进面板。
- **分组与它的主动作按钮之间是 12dp，不是 28dp。** 同为 28dp 时按钮夹在两组之间看不出归属。
- **头卡右侧的次级动作始终显示、不可用时置灰。** 不要改成按条件隐藏。
- **`PresetSeeds` 首项必须是 `DefaultSeedArgb`**，否则「没动过设置」的用户在主题页看不到自己当前
  用的是哪一张。
- **`LEGACY_PALETTE_SEEDS` 不能删**，存量设备上 DataStore 里就是那些 id。
- `CapsuleSegmentedButton` 依赖 Expressive 的 `ToggleButton` / `ButtonGroupDefaults`，
  alpha 之间会变，升 material3 要逐个 alpha 手改。

---

## 五、验收清单（真机，release 包）

| 检查项 | 通过的样子 | 失败的样子 |
|---|---|---|
| 深色下设置卡片 | 卡片明显比页面底亮，能一眼数出每张卡 | 整页一块深色，只能靠 2dp 缝隙分辨卡片边界 |
| 浅色下设置卡片 | 白卡浮在浅灰底上（与第一轮相同） | 卡片与页面底同色 |
| 下载位置页 | 「选择文件夹」通栏按钮直接在页面上、紧贴上方分组；「恢复默认」在头卡右侧 | 按钮外面套着一圈卡片底色 |
| WebDAV 备份页 | 只有一个通栏「立即备份」；「测试连接」在「连接」头卡右侧 | 页面上有两张只装着按钮的卡 |
| DoH 页 | 列表最后一行是「+ 添加端点」；「恢复默认」在头卡右侧、已是默认时置灰 | 底部一张卡里并排两个按钮 |
| 线路页 | 两条横幅随内容一起滚动、与分组同一左右边距 | 横幅钉在顶部不动 / 与分组左右不齐 |
| 恢复页 | 每份备份一张卡、粗 V 尖括号；点击后该行右侧显示「读取中…」 | 细箭头带杆；所有备份挤在一张卡里 |
| 主题页 | 五张卡：分段模式 / 开关 / 色卡网格 / 色块 / 风格胶囊；关掉「自定义主题」后三张卡置灰 | 色卡不置灰仍可点；或开关关掉后颜色没变 |
| 主题页 · 色卡 | 每张缩略图三条色带颜色各不同，选中的带主色描边 + 勾 | 八张色卡长得一样（预览没算出来） |
| 取色器 | 拖色轮、拉亮度，「新色」块实时变；确定后整 App 换色 | 拖动时整页在闪（说明在即时应用） |
| 老用户升级 | 升级前选的色板（如「青」）升级后颜色不变，色卡网格里没有选中项（自定义色） | 升级后变回蓝 |
| 冷启动 | 深色 / 自定义色的用户冷启动第一帧就是对的底色 | 先闪一帧默认蓝再跳 |
| 显示级别抽屉 | 「马赛克」下有一句「原图仍会下载到缓存」 | 那句**用户明确要求删掉**（2026-09-20）；首次启动向导 `WorkModeDialog` 里还留着 |
| 存储页 | 「清除图片缓存（xx MB）」描边通栏按钮；没缓存时置灰 | 按钮在卡片里 / 有一段说明文字 |
