# 阅读器：系统背光手势 · 状态信息行 · 自动模式

## 做了什么

三件事，都是「阅读时想马上做、但当时做不到」的：

1. **左侧竖滑调系统背光**（`window.attributes.screenBrightness`），拖动时一枚淡淡的太阳图标 + 百分比。
2. **底栏上方加一行「标题 · HH:mm · 电量」**（标题从顶栏搬下来）。
3. **顶栏加自动模式开关**：纵向匀速连续滚动，单页 / 双页定时自动翻页。

⚠️ 背光与设置页那个「**亮度**」是两回事：后者是 `ImageAdjust.brightness`，图片滤镜的加性偏移
（`ImageAdjustMatrix.kt:32`）。两个并存、互不影响，**没有**把设置页那一项删掉或改名。

## 一、系统背光：手势长在手势层里，不新挂浮层

### 为什么不新挂一层

1. **与内容层平级的浮层**会夺走命中路径 —— Compose 的命中测试遇到顶层兄弟节点命中就停、
   不再往下走（`ReaderChrome.kt` 早记过这个坑）。那样左侧 1/4 的**单击翻页**会一起消失，
   必须自己重做一遍点击分区。
2. **挂在根节点、用 `PointerEventPass.Initial` 抢先消费**则依赖「Initial 通道的消费对 Main
   通道可见」这一层跨通道假设。没必要赌。

### 那长在哪

长在 `ZoomablePage.kt` 的 `pinchAndPan` 里 —— **项目已经验证过的那条机制**：
Main 通道按**子 → 父**派发，叶子消费 MOVE 必定先于祖先 `LazyColumn` / `HorizontalPager`
的 `DragGestureNode`（就是 `block-touches-vs-scroll-gesture.md` 里「每帧消费 MOVE 会让它转入
`AwaitGesturePickup`」的同一条）。顺带把同一层的 `detectTapGestures` 也取消了 ——
拖着调亮度不会顺手翻一页。

判定三道边界，缺一不可：

- 起手点落在 **屏幕左侧 1/4**（`BRIGHTNESS_STRIP_FRACTION`，是**比例**不是 dp）；
- **单指**、未放大，且**纵向位移先过 `touchSlop`** 并大于横向位移（横向先过的让给翻页）；
- 接管后**每帧 consume MOVE**，抬手即结束 —— 下一个手势恢复正常。

⚠️ **只消费 MOVE，绝不消费 DOWN**：从窄条里起手的**单击必须照常翻页**。

⚠️ 关掉「双指缩放」时这一层**仍然要挂**（挂载条件从 `zoomEnabled` 放宽成
`zoomEnabled || brightness != null`），否则亮度手势会跟着缩放开关一起失效。

### 起手基线不能从 0 算

`screenBrightness` 的 **`-1f` 是「跟随系统」**。用户第一次拖动时若从 0 起算，屏幕会先黑一下。
基线取「记忆值 ?: `Settings.System.SCREEN_BRIGHTNESS / 255f`」—— **读**系统设置不需要权限，
只有写才要 `WRITE_SETTINGS`。

### 窗口写入与还原

照抄 `ReaderScreen` 里系统栏图标那一段的手法：**读旧值 → 改 → `onDispose` 还原**。
好处是不需要知道系统原本是怎么配的。`remember` 在首帧求值，早于任何写入；
写入走 `LaunchedEffect`，因为记忆值是异步从 DataStore 读回来的。

### ⚠️ 拖动值不进 `ReaderUiState`

它**每帧都变**。`ReaderContent` 里 `when (state.mode)` 分派出去的那三个 reader 收到的
inline lambda 参数不稳定、跳过不了 —— 进 UiState 等于**每帧重组整个页列表**。
改成 `BrightnessController`（`remember` 出来、内部 `mutableStateOf`）：只有那个小 HUD 读它，
**窗口写入命令式做、不经状态**，松手才落盘一次。

## 二、状态信息行：标题从顶栏搬下来

顶栏原来吃 `weight(1f)` 的标题位腾给了自动按钮，标题搬到底栏上方，与时间和电量并排。

- **不画底**：只有白字 + 描边，无胶囊、无浮起面。三块同质的浅色面会摊薄进度条那一层的分量。
- 字号比底栏**小一档**：标题 `bodySmall` + SemiBold，时间与电量 `labelSmall`。
- 标题 `weight(1f)` 单行省略，右边两样必须始终看得见；标题**必须过 `maskedTitle()`**。
- 时间睡到**下一个整分钟刻度**再更新（`delay(60_000)` 会让显示永久错开几十秒）。
- 电量注册 `ACTION_BATTERY_CHANGED`：它是个 **sticky** 广播，注册那一刻就回发当前值，
  没有「第一秒显示 0%」的竞态。`RECEIVER_NOT_EXPORTED` 是 Android 14 起的硬要求。

### 描边怎么来的

页图底色**不可控**：漫画多是白页，也有整页黑或大片网点。任何单一颜色的字都会在某类页上糊掉 ——
所以 `ui/reader/ReaderOverlayText.kt` 的 `OutlinedText` / `OutlinedIcon` 走
**白填充 + 黑 70% 描边**，描边宽取 `Sizes.Stroke`(1dp)。

- 文字用 `TextStyle.drawStyle = Stroke(...)` 画两遍（先描边层后填充层）。
  **已核过源码**：`drawStyle` 真的会落到原生 `Paint`（`ui-text` 的
  `AndroidTextPaint.setDrawStyle` → `PAINT_STYLE_STROKE`），不是摆设。
- **图标没有等价的入口**（`Icon` 不支持 `drawStyle`），改用**四向偏移各画一遍**当描边 ——
  电池这类轴对齐的矩形轮廓，四个方向盖得住。

### 电池图标为什么是转过来的

Material 图标库（`material-icons-extended` 1.7.8）里的电池**全是竖排的** ——
`BatteryFull` / `BatteryAlert` / `BatteryChargingFull` / `Battery0Bar`..`Battery6Bar`
逐个查过类清单，路径数据也是正极朝上，**没有横排素材**。
`rotate(90f)` 把正极转到右边，就是系统状态栏那个样子。

## 三、自动模式

### ★ 第一版的错：首屏十几秒毫无反馈

第一版是「先等满 `secondsPerScreen`（8~20 秒）再翻第一屏」，用户按下开关之后
**十几秒里屏幕上什么都不发生**，直接报上来「自动滑动没有实现」。

纵向模式没有这个问题（滚动是立刻开始的），所以只有分页模式读起来像坏的。
现在首屏只等 **1.5 秒**（`FIRST_TURN_DELAY_MS`）就翻 —— 短等待换反馈。
**不做成「立刻翻」**：那会把你正在读的那一页直接跳过去。

### ⚠️ 方向不要自己算

**不要按 `ReaderDirection` 去翻 `currentPage + 1` 的符号。**
`HorizontalPager` 的 `reverseLayout`（`if (direction == RTL) true`）已经把**页序和屏幕左右
对齐**了 —— 从右往左时下一页画在**左边**，所以 `+1` 恒等于「下一页」。
这与同文件里「RTL 时**左侧**点击区 = 下一页」是同一个约定（`Pager.kt` 的 `reverseLayout`
文档：「reverse the direction of scrolling and layout」）。手动翻一次符号，RTL 下就反了。

### 纵向：按帧差算位移，不按帧数

```kotlin
val now = withFrameNanos { it }
val step = viewport * ((now - previous) / 1e9f) / speed.secondsPerScreen
listState.scrollBy(step)
```

「每帧滚固定像素」在 120Hz 屏上速度会是 60Hz 的两倍 —— 速度必须由**时间**决定。

速度口径是**秒 / 屏**（`AutoSpeed`）：纵向一屏 = 一个视口，单页 / 双页一屏 = 一页，
所以用户不必记两套刻度。三档 20 / 12 / 8 秒。

### 「手动拖动即停」用 `DragInteraction`，不用 `isScrollInProgress`

⚠️ `isScrollInProgress` 对**程序化滚动同样为真** —— 用它会把我们自己每帧的 `scrollBy`
读成「用户介入」，开关一打开就自己关掉。

`DragInteraction` 只由**拖动**发出，已对着源码核实：

| 事实 | 出处 |
|---|---|
| 列表 / pager 的滚动节点 `ScrollableNode` 就是 `DragGestureNode` 的子类 | `foundation/gestures/Scrollable.kt:294` |
| `DragInteraction.Start` 由**拖动节点**发出 | `foundation/gestures/Draggable.kt:614-621` |
| 两个 state 的 `interactionSource` 真的接进了各自的 `scrollable` | `LazyLayoutPager.kt:196` |

而 `scrollBy` / `animateScrollToPage` 走的是 `ScrollableState.scroll`，**不经过拖动节点**。

### 速度的存法

「秒 / 屏」有**默认值**（住「设置 → 阅读设置」，落盘）与**本次会话**（弹层里改的只活
`ReaderUiState`）两层 —— 与阅读方式 / 质量 / 方向同一套分层。
自动模式的**开关**是会话态（`autoScroll`），它是「这次要自动看」的动作，不落盘。

翻一屏走 `animateScrollToPage`（也就是既有的 `PagerState.step`）——
「跳页一律瞬移」那条针对的是跨几十页的 seek，这里只翻一屏。

## 涉及文件

| 文件 | 改动 |
|---|---|
| `data/prefs/SettingsStore.kt` | `AutoSpeed` + `parseAutoSpeed`；key `reader_auto_speed` / `reader_brightness`；两个 flow 与 setter（默认值 = 删 key） |
| `ui/common/DateFormat.kt` | `formatClock`（24 小时制 `HH:mm`，不碰 `SimpleDateFormat`） |
| `ui/reader/ReaderBrightness.kt` | **新增**：`BrightnessController` + HUD + 窗口读写 |
| `ui/reader/ReaderOverlayText.kt` | **新增**：`OutlinedText` / `OutlinedIcon`（页图上文字与图标的唯一入口） |
| `ui/reader/ReaderInfoBar.kt` | **新增**：信息行 + 时钟 / 电量 |
| `ui/reader/AutoScroll.kt` | **新增**：纵向与分页两套驱动 + 手动介入即停 |
| `ui/reader/ZoomablePage.kt` | `pinchAndPan` 加亮度分支；`brightness` 参数一路透传 |
| `ui/reader/ReaderChrome.kt` | `ReaderTopBar` 去标题、加自动按钮 |
| `ui/reader/ReaderScreen.kt` | 背光写入 / 还原；controller 下传；底部 `Column` 接信息行；三个 reader 接线 |
| `ui/reader/ReaderSettingsSheet.kt` | 加「自动滚动速度」一行 |
| `ui/settings/SettingsDetailScreen.kt`、`SettingsViewModel.kt` | 「阅读设置」加同一项的默认值 |

## 新增单测

`DateFormatTest.formatClock`（24 小时制、补零、凌晨是 00 点）、
`ReaderModeParseTest` 的 `AutoSpeed` 解析（回落中速、三档按秒数严格递减）。

## 没做的事

- **背光没有「恢复跟随系统」的显式入口**。记忆值只会被下一次拖动覆盖，想回到跟随系统
  目前只能清数据。它是「调一次管很久」的观感设置，先这样。
- **自动模式没有常驻指示**。控制栏收起时，屏幕上唯一能看出「自动开着」的就是它自己在翻。
- **音量键翻页**仍然没做（`reader-redesign.md` 的「没做的事」里就记着）。

## 别踩回去

- ⛔ **别把亮度手势改成「新挂一层浮层」或「根节点 Initial 通道抢先消费」** —— 见第一节两条理由。
- ⛔ **别在亮度分支里消费 DOWN** —— 那一格里的单击是翻页。
- ⛔ **别把拖动值搬进 `ReaderUiState`** —— 每帧重组整个页列表。
- ⛔ **别给自动翻页的方向手动翻符号** —— `reverseLayout` 已经对齐了。
- ⛔ **别把「手动即停」换回 `isScrollInProgress`** —— 会自触发。
- ⛔ **别给信息行加回胶囊底**：去掉底是为了不摊薄进度条那一层，可读性由描边负责。
- ⛔ **别把 `OutlinedText` / `OutlinedIcon` 换成单色 `Text` / `Icon`** —— 白页上会看不见。

## 验收清单

| # | 通过的样子 | 失败的样子 |
|---|---|---|
| B1 | 三种模式**左侧 1/4 内竖拖**，亮度连续变化，HUD 出现、松手后淡出 | 没反应 / 右侧竖拖也调亮度 |
| B2 | **纵向模式**从左侧 1/4 起手慢拖 → 调亮度，**画面不滚**；抬手后滚动恢复 | 画面跟着滚 / 之后整本划不动 |
| B3 | 左侧 1/4 区域内**单击**（不拖）→ 仍然翻上一页 | 变成调亮度 / 干脆不翻 |
| B4 | 双指放大后左侧竖拖 = 平移图片；关掉「双指缩放」后亮度手势**仍可用** | 放大后误调亮度 / 关掉缩放就不能调 |
| B5 | 退出再进亮度是记忆值；**彻底退出阅读器后系统亮度回到原值** | 每次都要重调 / 系统亮度被改坏 |
| B6 | 设置页那个「亮度」（图片滤镜）仍然独立可用，两个不打架 | 其中一个失效 |
| I1 | 底栏上方一行白字 + 描边，**白页和黑页上都读得清**，没有第三块浅色面 | 白页上看不见 / 多出一块底 |
| I2 | 内容是「标题 · 24 小时制时间 · 横排电池 + 百分比」；工作场合模式下标题是「作品 #id」 | 竖排电池 / 时间带 AM-PM / 标题漏masked |
| I3 | 时间**跨分钟会跳**；插拔电源电量图标与数字跟着变 | 时间停住 / 电量恒为 0% |
| I4 | 顶栏没有标题了，自动按钮在返回键右边 | 标题还在 / 自动按钮找不到 |
| A1 | 开自动后**1.5 秒内**就有第一下动作，之后按档位节奏 | 十几秒毫无反应 |
| A2 | 从右往左时，自动翻页的方向与「点左侧翻页」一致 | 反着走 |
| A3 | 自动滚动中**手一拖就停**；滚到底 / 翻到最后一页自己停 | 拖不动 / 到底了还在空转 |
| A4 | 「设置 → 阅读设置 → 自动滚动速度」改了下次进阅读器生效；弹层里改只活本次 | 弹层里改把默认也改了 |
| A5 | 自动滚动时 `JankMonitor` 无持续掉帧、`ReqCount` 不异常增长（只请求相邻页） | 整本狂发请求 / 持续掉帧 |
| A6 | `./gradlew assembleDebug` + `testDebugUnitTest` 全绿 | —— |
