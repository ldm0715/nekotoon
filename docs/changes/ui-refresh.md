# 界面现代化改造：Material 3 Expressive + 令牌统一 + 多套配色

> 2026-09-20。改动的**为什么**、被否掉的方案、踩到的坑，以及真机验收清单。
> 「当前架构」看 [`../implementation-plan.md`](../implementation-plan.md)，本文不重复。

---

## 一、为什么要改

用户的原话是「现在的界面完全不好看」，外加「有的卡片大有的卡片小，有的文字间距也不一样」。
两条都能在仓库里找到可核查的证据，不是主观感受：

| 症状 | 证据 |
|---|---|
| 四个 tab 长得一模一样 | 设置 / 书架 / 下载 / 首页全是「`surfaceContainerLow` 白卡片头部 + `titleLarge` 22sp 标题 + `bodySmall` 副标题 + `HorizontalDivider` + 内容」 |
| 卡片浮不起来 | 页面底 `#F2F2F7` vs 卡片 `#FFFFFF`；深色 `#101112` vs `#1A1C1E`。层次只靠这点明度差，全项目零阴影 |
| 尺寸无体系 | `Spacing` 只有 5 档，但 UI 层实测 `20.dp` **22 次**、`18.dp` **10 次**、`10.dp` **9 次** —— 三个最高频的中间值**都不在尺度内**；列表间距同时存在 8/10/12/24dp 四种 |
| 圆角双轨 | 7 处走 `MaterialTheme.shapes.medium`，14 处走 `AppShapes.Card`，值相同但改一处就分叉 |
| 胶囊宽度不一致 | `CHIP_MAX_WIDTH` 在搜索历史/标签块是 `200dp`、在收藏分组条是 `240dp` |
| 卡片高矮不一 | `AlbumCard` 的标题在封面**下方**用 `Text(maxLines = 2)`，而 `LazyVerticalGrid` 的项按内容定高 —— 一行标题和两行标题的卡片天然不等高 |

**目标样式**取自 [AVBox](https://github.com/XiaochangXu/AVBox)。查清它是什么：
**不是第三方设计语言**，是 Google 官方的 **Material 3 Expressive**（`material3:1.5.0-alpha`）
+ `com.materialkolor:material-kolor`（配色生成）+ Kyant 的 `backdrop`/`capsule`（液态玻璃）。

---

## 二、做了什么

### 1. 工具链（Phase A）

| 项 | 从 | 到 |
|---|---|---|
| AGP | 8.13.2 | **9.3.2** |
| Gradle | 8.14.3 | **9.7.1** |
| compileSdk | 36 | **37**（+ `compileSdkMinor = 0`） |
| Compose BOM | 2026.06.01 | **2026.09.00** |
| material3 | 1.4.0 | **1.5.0-alpha28**（显式覆盖 BOM） |
| 新增依赖 | — | **materialKolor 5.0.1** |
| Kotlin | 2.3.21 | **不动**（原以为要升 2.4.x，实测不需要） |
| Room / WorkManager / Coil / OkHttp / navigation / KSP / DataStore / Lifecycle / Retrofit / biometric | 全部**不动** | |

**明确不引入 `capsule` / `backdrop`**：它们只服务于「浮动玻璃底栏」，而底栏本次不改形态
（见下面「被否的方案」）。加两个用不上的依赖是净负担。

### 2. 设计令牌（Phase B）

- 新建 `ui/theme/Sizes.kt`：图标四档（16/20/24/32）、行高与触达、缩略图与封面、角标、胶囊宽度上限。
  **刻意不叫 `Size`** —— `androidx.compose.ui.geometry.Size` 已被 `RouteListItem` 使用，同名会歧义。
- `Shape.kt`：`AppShapes.Sheet` 24 → **20**；8 处 `MaterialTheme.shapes.medium` 全部改成显式
  `AppShapes.Card`，消除双轨。
- `Type.kt`：从「M3 默认 + 两处 `copy`」改成**显式字号阶梯**。原因见下面「坑」第 4 条。
  `titleLarge` 22 → **18**，`headlineSmall` 明确为 **24/32/Bold 的页面大标题**（全局唯一）。
- `Spacing.kt`：档位**不动**（4/8/12/16/24），把游离值**回归**到档位上而不是新增档位。

### 3. 配色系统（Phase C）

- 新建 `ui/theme/Palette.kt`：`AppPalette(id, label, seed)` + 7 套预设（蓝/青/绿/紫/粉/橙/石墨）。
  整套 M3 色板由种子色派生，明暗各一份。
- **中性族不直接用生成值**：`dynamicColorScheme` 生成的浅色 `surface`(98) 与
  `surfaceContainerLow`(96) 只差 2 个明度档，而本项目整套层次靠明度差（零阴影）——
  直接用等于没有层次。所以中性族用 `TonalPalette` 按**固定明度档**
  （浅色 95/100/97，深色 6/12/17）+ 种子色相重新算。
- 新建 `ui/settings` 主题页的色板选择器（`SettingsDetailScreen.PalettePicker`）：
  一行四个圆点，圆点就是那套配色的强调色，选中态靠**描边 + 勾**而不是颜色深浅。
- `SettingsStore` 新增 `theme_palette` 键 + 一个 **SharedPreferences 同步镜像**（见「坑」第 5 条）。
- `MainActivity` 按当前色板算窗口底色。

### 4. 页面语言（Phase D）

- **页面大标题**：设置 / 书架 / 下载三个 tab 的「白卡片头部 + 分割线」→ 标题直接画在页面底色上，
  用 `headlineSmall`（24sp Bold）。书架的 `PrimaryTabRow` 跟着落到页面底色。
- **封面卡**（观感差异最大的一处）：封面铺满整张卡，底部叠黑色渐变（`Transparent → Black 0.78`），
  标题白色粗体压在渐变上，类别/页数胶囊在标题下面一行。
  **顺带修掉了「卡片高矮不一」**：卡片高度现在只由 `aspectRatio(CoverAspect)` 决定，
  与标题行数无关。
- **底栏选中态**：加一档字重（选中 SemiBold）并把标签从 `labelSmall`(11sp) 提到 `labelMedium`(12sp)。
  **颜色不动** —— 见「被否的方案」。
- **组内分割线全部删除**：`showDivider` 参数从 13 个文件里移除，靠行高（垂直内边距 12→16dp）分隔。

---

## 三、被否掉的方案（不要再提议）

1. **走 Miuix（HyperOS 风格）**。仓库里那份 `docs/miuix-migration-plan.md` 是这条路线，未执行。
   它的调研成果仍有效（尤其是「miuix 0.9.3 要求 `minCompileSdk=37` + Kotlin 2.4.20」那几条），
   但方向已由用户改为 AVBox 风格，该文件作废。
2. **浮动玻璃底栏**（`capsule` + `backdrop`）。是 AVBox 最有辨识度的一处，
   但用户明确选择了「换视觉 + 照搬页面语言」，不含骨架级的底栏改造。
   真要做是独立一步，届时再引依赖。
   > **2026-09-21 更新**：底栏已经换成**胶囊**形态了，但**不含玻璃** ——
   > 只抄外形（浮起的胶囊 + 滑动的高亮指示器），形状用 `RoundedCornerShape(percent = 50)`
   > 而不是 `ContinuousCapsule`，**一个新依赖都没引**。
   > 本文这条否决针对的「玻璃」部分**仍然成立**：blur / lens 要 `backdrop`，
   > 而且压在滚动列表之上在 60Hz 设备上是明确的性能风险。
   > 见 [`capsule-bottom-bar.md`](capsule-bottom-bar.md)。
3. **底栏 indicator 改回 `secondaryContainer`**。`settings-ia-and-screen-polish.md`
   记录过：默认的 `secondaryContainer` 是一整块明显的色块，在只有四个 tab 的底栏上太抢眼，
   所以改成了低饱和的 `surfaceContainerHighest` —— **那条理由仍然成立**。
   选中态改用字重表达，不动颜色。
4. ~~**设置行做成 AVBox 那种分段连体卡**~~ —— **已推翻**，后期已实现（`SettingsCardPosition`，
   28dp 大圆角档位上收益明显）。见 [`settings-avbox-alignment.md`](settings-avbox-alignment.md) §三。
5. ~~**自定义种子色 / 配色风格选择器**~~ —— **已推翻**，用户第二轮改口要求「完全照搬 AVBox」，
   连系统动态取色一起做了。原顾虑「用户会选坏」的处理见
   [`settings-avbox-alignment.md`](settings-avbox-alignment.md) §三。**不要按这条改回去。**
6. **借机升 Coil（3.5.0→3.6.x）/ OkHttp（5.4.0→5.5.0）/ core-ktx / navigation**。
   compileSdk 37 只是**解锁**了它们的上限，不是**要求**升。每一次升级都引入一个独立变量，
   而 Coil 尤其危险 —— 它牵动 `reader-perf-regression-and-placeholder.md` 记录的
   三个 `*CoroutineContext` 与内存缓存同步命中。本次一个都没升。

---

## 四、踩到的坑（别踩回去）

### 1. AGP 8.x 与 Gradle ≥ 9.6.0 **硬冲突**

`AGP 8.13.2` 依赖的 `org.gradle.api.problems.internal.InternalProblems` 是 Gradle 内部 API，
**在 Gradle 9.6.0 被移除**。报错原文：

```
Plugin 'com.android.internal.application' relies on 'org.gradle.api.problems.internal.InternalProblems',
a Gradle internal API that was removed in Gradle 9.6.0. Update the plugin to a version that no longer
uses Gradle internal APIs, or use Gradle 9.5.
```

**后果**：计划里「先只升 Gradle、不动 AGP，好二分定位」那一步**做不到**——
中间态不存在。Gradle 与 AGP 必须一起升。

### 2. **没有 `platforms;android-37` 这个包**

Google 从 API 37 起改成**按小版本发布平台包**，`repository2-3.xml` 里只有
`android-37.0` / `android-37.1` / `android-37.2`。

而 AGP 把 `compileSdk = 37` 解析成 hash 字符串 `android-37`，找不到就报
`Failed to find target with hash string 'android-37'`。**必须同时写 `compileSdkMinor = 0`。**

本机装法（无 `cmdline-tools` / `sdkmanager`）：下 `platform-37.0_r02.zip`（67,281,901 字节）解压到
`F:\Android_SDK\platforms\`。

⚠️ **手解压的那份还缺 `package.xml`**（SDK 包元数据），AGP 认不出来会**自己再下一份**到
`android-37.0-2`，然后报 `Observed package id in inconsistent location`。
把 `package.xml` 补进去之后才正常。只留一份、目录名必须是 `android-37.0`。

⚠️ 删掉多出来的目录后如果不重启 Gradle 守护进程，KSP 会拿着**已删除路径**的
`android.jar` 报 `Failed to transform android.jar`。`./gradlew --stop` 即可。

### 3. AGP 9 的两个 opt-out 开关（技术债）

AGP 9 把 `android.builtInKotlin` / `android.newDsl` 的默认值从 `false` 翻成 `true`，
且**运行时依赖固定绑 KGP 2.2.10**。本项目要自己钉 Kotlin 版本，所以两个都关掉：

```properties
android.builtInKotlin=false
android.newDsl=false
```

⚠️ 官方明确说这两个 opt-out **会在 AGP 10（2026 年中）移除**。届时的正解是迁到内置 Kotlin。
⚠️ 已知组合陷阱（官方 issue #446123111）：再加 `android.enableLegacyVariantApi=false`
会让 `kotlin-android` 插件报 `API 'applicationVariants' is obsolete'`。**别加那第三个。**

**实测结论：Kotlin 不需要升。** 升到 material3 1.5.0-alpha28 后 Kotlin 2.3.21 仍然够用，
`gradle.properties` 里那条注释已经按实测改过。

### 4. `material3` 是 alpha，**必须把排版阶梯抄成字面量**

`material3:1.5.0-alpha28` 会传递把 foundation / runtime / ui **整条拉到 `1.13.0-alpha01`**
（实测解析结果：`material3 1.4.0 → 1.5.0-alpha28`、`foundation 1.12.1 → 1.13.0-alpha01`）。
alpha 线上的 `Typography` **默认值随时可能变**，而 `Type.kt` 原来是
`Typography()` 的默认值 + 两处 `copy()` —— 那样写，依赖一升级全部字号会集体漂移，
**而且不会有任何编译错误提示**。这就是现在把每个槽位的字号/行高/字重都写成字面量的原因。

⚠️ alpha 之间 API 会变：升级必须**逐个 alpha** 手动改，不要用区间。
⚠️ 退路：钉回 `material3 1.4.0`。**令牌层、配色系统、页面语言都不依赖 alpha**
（它们是自绘与主题层的事），所以退路不会让整个改造白做。

### 5. 可换配色打破了「窗口底色是一个常量」的前提

`Colors.kt` 原来记着「改背景色必须同步改 4 处」，因为窗口底色是个编译期常量。
加了可换色板之后，底色变成运行时值。**但 `DataStore` 是异步的，`onCreate` 里读不到** ——
用 `collectAsStateWithLifecycle(initialValue = 默认色板)` 的后果是：
选了非默认色板的用户，每次冷启动都会先闪一帧默认色再跳过去。

**解法**：`SettingsStore` 里加了一个 `SharedPreferences` **同步镜像**（`theme_mirror`），
只写不读地跟着主题 setter 走，`MainActivity.onCreate` 在 `setContent` **之前**同步读它算窗口底色。

⚠️ **不要**把界面上的主题状态也改成读镜像 —— 那会变成「界面用 Flow、底色用镜像」两套状态。
镜像**只**给冷启动窗口底色用。

### 6. `AlbumCover` 加标题参数后，脱敏责任仍在调用方

`WorkSafeGuardTest` 是**源码扫描**，规则是「文件里出现 `Text(` + `album.title` 却**没有**
`maskedTitle(` → 失败」。所以标题渲染留在 `AlbumGrid`（它本来就调 `maskedTitle`），
`AlbumCover` 只收一个**已脱敏的字符串**。新增卡片形态时照这个分工走。

### 7. 令牌的「游离值」有两个合法豁免

统一化的目标是「任何 dp 值都落在令牌表内」，但有两类例外**不属于布局尺寸**：

1. **自绘几何** —— `PatternLock` 的圆点半径、`ReaderChrome` 的进度条厚度与滑块半径、
   `StorageScreen` 的图例圆点。它们是图形参数，改了是改图形不是改布局。
2. **`AnnotatedString` 的 inlineContent 尺寸** —— `AlbumList.META_ICON_SIZE` 是 `14.sp`
   而不是 dp，因为 Compose 里 `Placeholder` 的尺寸单位是 sp。**不要**为了"统一"改成 dp。

---

## 五、验收清单

按下表逐条验。**失败的样子比通过的样子更有用** —— 只报"通过了"的话，下一轮没法判断回归。

### 工具链与构建

| 场景 | 通过的样子 | 失败的样子 |
|---|---|---|
| `./gradlew assembleDebug assembleRelease testDebugUnitTest` | 全绿 | release 失败 → 大概率是 `android.r8.strictFullModeForKeepRules` 翻 true 后 keep 规则要补 `{ <init>(); }`（AGP 9 起 `-keep class A` 不再隐含保留默认构造器） |
| 冷启动 | 底色与所选色板一致，**不跳色** | 先闪一帧灰再变 → §四.5 的镜像没生效 |
| 切色板 | 全局即时生效，窗口底色也跟着变（下拉通知栏能看到） | 只有界面变了、通知栏背景还是旧色 → `LaunchedEffect` 的依赖里漏了 `palette` |
| 切深浅模式 | 同上 | 同上 |

### 视觉

| 场景 | 通过的样子 | 失败的样子 |
|---|---|---|
| 四个 tab 顶部 | 设置/书架/下载是 24sp 粗体大标题直接压在页面底上；首页无大标题 | 还有一条白卡片头部或一条横分割线 → Phase D 没做完 |
| 作品网格 | 封面铺满整张卡，标题白字压在底部黑色渐变上；**所有卡片一样高** | 卡片高矮不一 → `AlbumCard` 外层 `aspectRatio` 被去掉、或标题又跑回卡片下方了 |
| 长标题 | 最多两行，超出省略；渐变块往上长，**卡片高度不变** | 卡片被撑高 |
| 设置页 | 组内**没有**分割线，行靠更高的留白分开 | 行糊在一起/或还看得见细线 → §五 的行高没调 |
| 底栏 | 选中项图标+文字是强调色且**加粗**，未选中是次要色常规字重 | 选中项不加粗 → 字重那行没生效 |
| 工作场合模式「不出图」 | 封面是灰底 + `#id` 居中，**底部渐变与白色标题仍可读**，胶囊仍可读 | 标题/胶囊消失在灰底里 |
| 工作场合模式「马赛克」 | 标题显示成「作品 #id」，封面糊掉 | 任何一处露出原题 → `WorkSafeGuardTest` 应该先拦住 |

### 布局不变量（踩过的坑，改样式时最容易碰坏）

| 场景 | 通过的样子 | 失败的样子 |
|---|---|---|
| 二级页慢慢拖列表 | 拖得动 | 「快速甩能滑、按住慢慢拖拖不动」→ `blockTouches` 被改成了消费 MOVE |
| 阅读器顶/底栏 | 正常滚动、进度条能拖 | 那两根栏被换成了 `Surface` → 触摸被它吃掉 |
| 暗色下的二级页 | 文字可见 | 黑底黑字 → 主题根那层 `Surface` 被删了（它是 `LocalContentColor` 的唯一来源） |
| 换成色板后 | 所有文字可读 | 看不清 → `PaletteContrastTest` 应该先拦住 |

---

## 六、后续（本次刻意没做）

1. AVBox 的分段连体设置卡（首/中/末卡不同圆角）—— 见「被否的方案」第 4 条。
2. 浮动玻璃底栏 —— 见第 2 条。
3. 顶栏随滚动折叠 + 顶部渐变遮罩。要做的话注意 `AppTopBar` 是普通 `Row` 且**有文档记录的
   insets 理由**（`pageChrome()` 已经吃掉系统栏，再叠一层会双份状态栏高度）。
4. Coil / OkHttp 等依赖升级 —— 独立课题，见第 6 条。
