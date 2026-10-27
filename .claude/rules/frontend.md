# 前端（Compose）工程约定

配套：[`ui-design.md`](./ui-design.md)（视觉规范）· [`../ARCHITECTURE.md`](../ARCHITECTURE.md)（架构）

---

## 一、Material 3 单一化

**本项目只用 Material 3。禁止引入 Material 2。**

### 禁止

- 依赖 `androidx.compose.material:material`（M2 组件库本体）。
- `import androidx.compose.material.<大写类名>` —— 即 M2 的 `Text` / `Button` / `Surface` /
  `MaterialTheme` / `Scaffold` / `Card` / `Icon` / `IconButton` 等任何组件与主题。
- `androidx.compose.material.ripple.*` · `androidx.compose.material.pullrefresh.*` ·
  `darkColors()` / `lightColors()` / `ExperimentalMaterialApi`。

### 唯一允许的 `androidx.compose.material` 前缀

```kotlin
import androidx.compose.material.icons.*        // ✅ 图标资源库，不是 M2
```

`material-icons-core` / `material-icons-extended` 的 Maven group 叫
`androidx.compose.material`，但它**只含 `ImageVector` 资源**，没有任何组件或主题。
Material 3 从 1.4 起不再传递依赖图标库，**必须显式引入** —— 这是纯 M3 项目的标准做法。
`material-ripple` 同理，是 `material3` 自己的传递依赖，不要手动引也不要排除。

> `material-icons-extended` 已被 Google 冻结在 **1.7.8** 且移出 Material 3，
> 版本必须钉死、不走 BOM。

### 护栏

新增依赖后自查一次：

```bash
# 应为 0 命中
rg '^import androidx\.compose\.material\.[A-Z]' app/src
rg '^import androidx\.compose\.material\.(ripple|pullrefresh)' app/src

# 应只出现 material-icons-* 与 material-ripple
./gradlew app:dependencies --configuration releaseRuntimeClasspath | rg 'androidx.compose.material:'
```

### M3 版本线

`material3 = 1.5.0-alpha28`（**显式覆盖 BOM**，Expressive 只存在于 alpha 线，无稳定版）。
alpha 之间 API 会变，升级必须**逐个 alpha** 手动改，不要用版本区间。

已接受的实验 API：`ExperimentalMaterial3ExpressiveApi`（`CapsuleSegmentedButton` 依赖的
`ToggleButton`、`LoadingBox` 的 `LoadingIndicator`）。新增实验 API 前先确认没有稳定替代。

⚠️ 页面转场仍然走 `motionScheme`（它是弹簧）。2026-10-14 一度换成 tween，因「没有弹簧的
感觉」撤回；tab 切换与底栏进出则从 tween 换成了弹簧。详见 `ui-design.md` §一 / §六。

---

## 二、刻意不使用 M3 组件的地方

这些是**有依据的决定，不是混用，不要「统一」回去**：

| 位置 | 不用 | 改用 | 原因 |
|---|---|---|---|
| 底部导航 | `NavigationBar` | 自绘 `Surface` 胶囊 | 浮动胶囊形态；默认 80dp 过高，本项目 64dp |
| 页面顶栏 | `TopAppBar` | 普通 `Row` | 外层已处理系统栏，嵌套会重复计算内边距 |
| 阅读器进度条 | `Slider` | 自绘 `PageProgressBar` | 在 `Initial` 通道自己消费，绕开 `DragGestureNode`；触达区更大 |
| 封面多选标记 | `Checkbox` | 自绘小圆 | 自带 48dp 热区会压掉大半张缩略图；这里只要状态显示 |
| 按钮形状 | `ButtonDefaults.shape` | `ui/common/Buttons.kt` 包装件 | M3 按钮形状**不受 `MaterialTheme.shapes` 控制** |

自绘组件仍须取主题 token（颜色 / 圆角 / 间距 / 动效），不得写死色值。

---

## 三、唯一入口组件

同一件事只能有一个实现点，绕过即为 bug：

| 组件 | 职责 |
|---|---|
| `AlbumCover` | **所有封面**。工作场合模式三分支、角标、类别/页数胶囊都在这里 |
| `ReaderPageImage` | **所有页图**。失败退避重试 + 等待提示 |
| `AlbumCard` / `AlbumRow` | 网格卡 / 列表行 |
| `AlbumCarousel` | **所有作品轮播**（`ui/common/AlbumCarousel.kt`，含窥视量 / 侧卡缩放与遮罩 / 吸附 / 循环）。⚠️ 横向手势的隔离（`isolateHorizontalScroll()`）长在它里面 —— 换任何横向组件都得带上，别挪回调用点 |
| `SettingsCard` 系列 | 设置页全部卡片与行 |
| `Buttons.kt` | 全部按钮（列表行尾那一对走 `RowActionButton`：胶囊 + 12sp，三处列表行共用） |
| `AlbumPages.kt` | **页数 / 话数的唯一写法**（`pagesLabel`：`24P` / `5话`）、连载状态、「第 N 话」、章节副标题 |
| `ChapterSheet` | **全部章节目录**（`ui/series/`，详情页「全部 N 话」/ 阅读器目录 / 下载多选三处共用） |
| `groupBySeries` | 下载页 / 缓存页把同一合集的各话收成一张卡（`ui/common/SeriesGroups.kt`） |
| `CountPill.kt` | **全部小胶囊**：`CountPill`（读数，不可点）/ `PillButton`（可点：区块标题行右侧的「更多 / 展开 / 清空 / 恢复默认」、许可页展开） |
| `StateViews.kt` | **全部空态 / 错误态 / 加载态**（`EmptyBox` / `ErrorBox` / `LoadingBox`） |
| `Errors.kt` | 异常 → 文案的唯一转换点（`toUiError()`，两层表述见 `ui-design.md` 第七节） |
| `MarkdownBody` | **全部 Markdown 渲染**（`ui/common/Markdown.kt`）。⚠️ 别引成套的 Compose 渲染库 —— 它们自带一套字号与块级排版，与「`AppTypography` 是全 App 唯一的字号来源」直接冲突 |
| `AppTopBar` | 全部二级页顶栏 |
| `ListToolbar` | 全部列表工具条（分类 / 排行 / 搜索 / 书架四处共用），**也是取值 chip 的唯一实现** —— `FilterChipButton` 是 internal 的，要加用法（如主题页「配色风格」那颗）就给它加参数，不许在页面里另画一颗 chip。左侧那排取值 chip 是**一串** `filters: List<ToolbarFilter>`：搜索页传两枚（类型 / 语言，条件相乘），其余各一枚 |
| `Modifier.appGlass` | **全部液态玻璃面**（`ui/theme/Glass.kt` 是唯一入口，配 `glassSolidColor` / `glassSolidBorder`） |
| `LockDisc` | **全部锁屏圆盘**（数字键盘的键 / 九宫格的九点 / 那枚「重试圆盘」，`ui/lock/PinPad.kt`）。玻璃开着时它就是玻璃壳，关着时是不透明那一档 —— 三处不许各画一个圆 |
| `OutlinedText` / `OutlinedIcon` | **全部压在页图上的文字与图标**（`ui/reader/ReaderOverlayText.kt`）。白填充 + 深描边，见 `ui-design.md` §二 |
| `Motion` / `Spacing` / `Sizes` / `AppShapes` / `AppTypography` | 全部尺度常量 |
| `WindowSize` / `LocalWindowWidth` | **窗口宽度分档**的唯一来源（`ui/theme/WindowSize.kt`，两档：< 840 / ≥ 840）。页面不许自己写宽度比较 —— `LayoutGuardTest` 扫源码守着这条。⚠️ 分档只管**形态**（导航、阅读器对开、详情页两栏）；网格列数 / 列表分列 / 轮播张数按**可用宽度**自适应，别拿 `LocalWindowWidth` 去定尺寸 |
| `Modifier.contentFrame()` / `pageChrome()` / `Modifier.sheetAlign()` | 宽屏的三种收窄：tab 层**内容**居中（`contentFrame`）、二级页**整页**限宽（`pageChrome` 内置）、弹层居中基线（`sheetAlign`） |
| `PagerSwitch.switchTo` | 切换 pager 的统一入口 |

**标题渲染必须先过 `maskedTitle()`**，自由文本按 `freeTextSuppressed()` 整块收起。
`WorkSafeGuardTest` 会扫源码：渲染 `xxx.title` 的文件必须调 `maskedTitle`。

**要把东西导出到应用之外时**（保存到相册、分享…）同样要过门禁，形态是把 `WorkMode` 做成
**必填参数**收进唯一的产出点（`canExportToGallery(mode)` / `ShareItems.shareItems(title, aid, mode)`）。
⚠️ **`WorkSafeGuardTest` 覆盖不到这类路径** —— 它只扫 `AsyncImage` / `maskedTitle` /
`freeTextSuppressed` / `diskCacheKey` 四条，而导出走的是页面数据本身（`ReaderPage.url` 之类）。
**别指望新开一条导出路径时测试会变红**，门禁得自己写在产出点上，且只写一处。

**可长按选中的正文也算导出路径。** 详情页的简介正文走 `SelectionContainer`
（`ui/detail/DetailScreen.kt`），门禁**不另加** —— 简介整块本来就只在 `WorkMode.OFF`
下渲染（`freeTextSuppressed`），隐蔽 / 不出图两档里根本没有可复制的东西，
「那一处 `if`」就是这条路径的唯一门禁。
⚠️ **只包那一段 `Text`**，不要包整页：封面卡 / 按钮 / 标签胶囊 / 九宫格 / 推荐行都不进选区
（长按缩略图不该选中旁边那行字）。

**长按标题弹出的完整标题（`TitleDialog`，可复制 / 可搜索）同理**：只在 `WorkMode.OFF` 下打开，
`DetailScreen` 里那处判断就是唯一门禁，`WorkSafeGuardTest` 覆盖不到。

**`fontFamily` 只从 `AppTypography` 取**，页面内不得再指定 —— 字体文件打包在 APK 里
（`app/src/main/res/font/`，由 `artwork/build_font.py` 派生），系统的字体替换够不着它。
⚠️ 「请求系统字体族」那种做法（`FontFamily.SansSerif` 之类）**钉不住** —— OEM 的字体配置
优先级更高。另外四档字重是**显式** `variationSettings`（550/650/750/850），别删。
理由见 `ui-design.md` 第五节与 `docs/changes/embedded-font.md`。

---

## 四、状态与数据流

- **手写 `AppContainer`，不用 Hilt。** ViewModel 一律走 `viewModel(factory = XxxViewModel.factory(container))`。
- `SettingsViewModel` 的 `init` 有真实副作用，**全 App 只能有一个实例**，在 `AppNavHost` 层建一次、两处共用。
- UI 状态用 `StateFlow` + `collectAsStateWithLifecycle()`。
- **门禁类状态读冷启动快照**（`lockStateAtLaunch` / `proxyGuardAtLaunch`），不实时订阅 store ——
  实时值会翻转 `when` 分支，Compose 会拆掉整个 `content()` 重建（表现为「拨一下开关整个应用刷新」）。
  这类 `when` 里 `content()` **只能出现一次**。
- 跨页共享的轻量状态走 `CompositionLocal`：`LocalWorkMode` · `LocalLibraryIds` · `LocalSpeedColors`。
- **跨页的「动作」也走 `CompositionLocal`**：`LocalGoHome`（空态里「回首页」的唯一出口，
  语义 = 弹掉所有二级页 + 切到首页，provider 在 `AppNavHost` 顶层一处）。
- **离开页面就该停的协程**用 `rememberCoroutineScope()`（探测、测速）；
  **离开页面也必须跑完的**用 `container.appScope`（备份 / 恢复、阅读器最后一次进度落盘、
  长按保存图片 —— 用户完全可能点完就返回）。
- **一次性提示（提示条）只有一条通道**：页面侧用 `LocalNotifier`。VM 侧那套
  `Notice` + `consumeNotice` **全 App 只在 `SettingsViewModel` 上开一份**（它的 KDoc 写着理由）——
  别的 ViewModel 要发提示时优先在调用点判断；实在拿不到完成时刻，就在**自己的** VM 上开一条
  `SharedFlow` 把结果交回页面，**不要再往 `AppNav` 加第二条全局通道**。
- **「默认值」与「本次会话」分层**：阅读方式 / 阅读质量 / 翻页方向 / 自动滚动速度四项的
  **默认值**住在「设置 → 阅读设置」里，阅读器弹层（`ReaderSettingsSheet`）里改的**只活在
  `ReaderUiState` 里、退出阅读器即还原** —— `ReaderViewModel` 那四个 setter **不写 DataStore**。
  ⚠️ 但「双指缩放」与「画面调节」**仍然落盘**（那两处 KDoc 明写要落盘：一个是「不落盘就每次
  自己开回来」，一个是「调一次管很久」），弹层里那六行是**四行会话态 + 两行落盘**的混合体，
  这个不对称是有意的，别顺手「统一」掉。
  合集里切话会换一个阅读器实例，那四项会话态由 `SeriesSession` 交接给下一话（只在切话时）。
- **合集 = 若干独立 aid 的章节**：章节自己的 aid 走现成的 `act=pages` / 下载 / 进度，
  合集（sid）只负责「读到哪一话」（`series_progress`）、浏览记录、收藏与封面角标。
  对合集 aid **不调** `act=pages`（官方也不调）；合集的 `pages` 字段是话数。
- **输入类请求的防抖 job 必须能被「提交」取消。** 搜索页的联想是 300ms 防抖的一次请求，
  而输入法按「搜索 / 回车」是**两步**：先提交 composing 文本（触发 `onKeywordChange`、起一个 job），
  紧接着才是 `onSearch` → `search()`。`search()` 里**必须** `suggestJob?.cancel()` ——
  否则那次联想在结果出来之后才落地，把结果列表盖掉。
  另：`onKeywordChange` 对「输入框内容 == 已提交的词」直接跳过，挡住输入法原值重复提交。
  两条管的是不同的缺口（在途 job / 原值重复提交），别只留一条。
- **搜索框是 `TextFieldState` 版**（为拿 `ScrollState`，拖手柄到边缘自动滚，见
  `search/FieldEdgeAutoScroll.kt`）。VM 的 `keyword` 仍是唯一对外的值，两边靠 `TextEcho` 同步：
  输入框 → VM 遇到与 `echo` 相同的值必须跳过，否则建框那次空串会把进页时预填 / 带入的词盖掉。

---

## 五、手势

1. **`blockTouches()` 只消费 DOWN，绝不消费 MOVE。**
   `ScrollableNode`（`scrollable` / `verticalScroll` / `LazyColumn` / `HorizontalPager`）
   与 M3 `Slider` 的 `DraggableNode` 是**同一个 `DragGestureNode` 状态机**；每帧消费 MOVE 会让它
   转入 `AwaitGesturePickup` 且整个手势内无法恢复 —— 症状是「快速甩能滑、按住慢拖完全拖不动」。
2. **条件性地加修饰符，不能条件性地生效。** 一个「永远挂起、什么也不做」的 `pointerInput`
   节点**依旧在命中路径上**，会吃掉手势。用
   `Modifier.then(if (cond) Modifier else Modifier.blockTouches())`。
3. `clip` 必须写在 `clickable` / `combinedClickable` / `background` **之前**，
   否则方形水波纹或方角色块会露在圆角外。
4. 可点击的 `Surface` 外面不要再套 `combinedClickable` —— 内层 `clickable` 会先吃掉事件；
   用**没有 `onClick` 的 `Surface`** 自己挂手势。
5. `background` 写在 `windowInsetsPadding` **之前**，背景才出血到状态栏底下。
6. 某块区域要独吞横向手势时用 `GestureIsolation.isolateHorizontalScroll`。
7. **「只消费 DOWN」有一条很窄的例外：亮度手势的夺轴。**
   `ui/reader/ZoomablePage.kt` 的 `pinchAndPan` 里那一段 —— 起手点落在**屏幕左侧 1/4**、
   **单指未放大**、**纵向位移先过 `touchSlop`** 时才接管，此后每帧 consume MOVE，
   把垂直轴从祖先 `LazyColumn` / `HorizontalPager` 手里夺过来；抬手即结束。
   它**只长在叶子节点上**（Main 通道按子 → 父派发，祖先的 `DragGestureNode` 会看到消费而放弃），
   而且**绝不消费 DOWN** —— 那一格里的单击要照常翻页。
   ⚠️ 这不是推翻第 1 条：第 1 条针对的是「永远挂着、无差别吃掉整块区域」的浮层屏障
   （`blockTouches()` 那种）。**别把这条例外扩大到别处** —— 浮层、页面外壳、列表本身仍然只消费 DOWN。
8. **给 `detectTapGestures` 加 `onLongPress` 不会让单击变慢**（只有 `onDoubleTap` 会，约 300ms）。
   但 `pointerInput` 的 key 不变时**闭包不会刷新**：长按 / 点击回调只要捕获了下标、实体这类会变的东西，
   一律包一层 `rememberUpdatedState` —— 否则列表项复用之后，手势会作用在**上一个**元素上
   （长按第 8 页、结果操作了第 1 页）。
9. **阅读器两端的切话拉伸走嵌套滚动，不走手势节点**（`ui/reader/ChapterPull.kt`）：
   挂在三个 reader 的**外层**，只拿列表 / pager 自己吃不下的那部分位移
   （`onPostScroll` + `NestedScrollSource.UserInput`），不碰 DOWN、不改第 1 条。

---

## 六、性能红线

- **性能验证一律用 release 包。** debug 没有 R8、JIT 全程冷启动，会把 Compose 首帧成本放大 2~3 倍。
- tab 层四页**全部常驻**（`beyondViewportPageCount = TABS.size - 1`）。不要为省内存改小 ——
  切到没预组合的 tab 会在**动画进行中**首次组合，顿挫直接暴露。
- **不要改 Coil 的三个 `*CoroutineContext`。** `fetcher` / `decoder` 默认已在 IO；
  `interceptorCoroutineContext` 必须留在主线程，内存缓存命中才能**同帧同步返回**、
  `AsyncImage` 直接进 `Success` 不经过 `Loading`。挪走 = 每页滚进视口都闪一次 Loading。
- `workSafeImageModel()` 必须 `remember` —— 它在组合期求值，内含两次正则。
- 列表项动画用 `Modifier.animateItem()` + 稳定 `key`。
- **拖动中每帧都在变的值，不要放进「整棵子树都会读」的状态里**（`ReaderUiState` 这类）。
  亮度手势是第一例：进 UiState 会让 `ReaderContent` 里 `when (state.mode)` 分派出去的三个
  reader **每帧重组**（它们收到的 inline lambda 参数不稳定，跳过不了）。
  改用 `remember` 出来的 holder（内部 `mutableStateOf`）：只让需要显示它的那一个小组件读，
  命令式副作用（写窗口）**不经状态**，而且**松手才落盘一次**。
- 跳页一律**瞬移**（`scrollToItem` / `scrollToPage`），不用 `animateScrollToPage` ——
  后者会真的扫过路径上每一页，每页各发一次图片请求。
- 封面角标数据源用**只读单表的轻量查询**（`observeFavoriteIds` / `observeDoneIds` /
  `observeQueuedIds`），不要接整行实体的 observe，否则每翻一页都触发全局重组。
- 掉帧用 `JankMonitor`（logcat tag `JankMonitor`）；请求数用 `RequestCounter`（tag `ReqCount`）。
- **简洁档的连续曲率走 `Outline.Generic`，每次 `createOutline` 新建 `Path`。** 新增使用它的面
  前先在 release 包上看 `JankMonitor`；网格卡掉帧就退回 `RoundedCornerShape`。
- **观测到「硬」不等于它是元凶** —— 一次只改一个变量，改前先取证据。

---

## 七、代码风格

- 注释**简要**：不写长篇 KDoc、不复述实现、不用小标题写论文。旧文件的风格不是范例。
- 中文注释，代码 / 命令 / 变量名 / 路径保持英文。
- 页面内不得书写 dp / sp / 颜色 / 时长字面量，一律从 token 取。
- 纯函数（URL 拼装、域名替换、退避、合并计划、格式化）抽出来写 JVM 单测；
  依赖 Room / DataStore / SAF 的不写 mock 测试（只会给假信心），列出真机验收项交给用户操作。
