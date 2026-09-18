# 阅读界面重做

阅读器从「一个顶部控制条 + 两个文字按钮」重做成「顶栏 + 底部面板 + 画面调节面板」，
并修掉一个功能性缺陷：**进度滑块是死控件**。

## 1. 滑块为什么是死的

`ReaderChrome` 的滑块把 `onSeek` 接到了 `ReaderViewModel::onPageChanged`：

```kotlin
// 旧代码
Slider(value = pageIndex.toFloat(), onValueChange = { onSeek(it.toInt()...) })
// ReaderScreen.kt:328-333，onSeek == viewModel::onPageChanged
```

而 `onPageChanged` 的语义是**上报**（画面已经滚到第 N 页），它只做两件事：

```kotlin
_pageIndex.value = index
progressSink.tryEmit(index)
```

**没有任何一行去驱动 `LazyColumn` / `HorizontalPager` 滚动。** 两个 reader 的
`rememberLazyListState(initialFirstVisibleItemIndex=)` / `rememberPagerState(initialPage=)`
又都只在**首次组合**时生效、且没有 key。于是拖滑块的完整表现是：

1. 页码文字变了、进度也写库了
2. 画面纹丝不动
3. 下一次真实滚动立刻把 `pageIndex` 覆盖回去

当时的作者显然意识到了这件事 —— `ReaderViewModel.goTo(index)` 就是为此写的，
但**零调用点**（`grep goTo` 只有定义）。

### 修法：把「上报」和「请求」分成两条路

```kotlin
data class SeekRequest(val id: Long, val pageIndex: Int)

private val _seek = MutableStateFlow<SeekRequest?>(null)

fun seekTo(index: Int) {
    _seek.value = SeekRequest(++seekId, index)
    _pageIndex.value = index      // 松手到滚动落地之间页码不回跳
    progressSink.tryEmit(index)
}
```

reader 侧消费：

```kotlin
LaunchedEffect(listState, seek?.id) {
    val target = seek?.pageIndex ?: return@LaunchedEffect
    listState.scrollToItem(target)          // 纵向：瞬移
}
LaunchedEffect(pagerState, seek?.id) {
    pagerState.animateScrollToPage(target)  // 翻页：动画
}
```

三个细节：

- **`StateFlow` 而不是 `SharedFlow`**。`SharedFlow` 在「发出时没有收集者」时会丢事件，
  而切模式那一帧正好会重建 reader。`StateFlow` 可重放，新组合出来的 reader 一订阅就收到。
  重放会不会重复滚动？会，但目标是同一个页下标，而新 reader 的 `initialIndex` 恰好就是它，
  等于空操作。
- **`id` 单调递增**，不能拿 `pageIndex` 当 key：「先拖到第 100 页、又拖回第 100 页」
  值相同、意图不同，key 不变就不会再触发。
- **松手才跳**。拖动中只更新面板里本地的 `scrub`（页码跟手），
  每拖过一个像素就滚动一次的话 `LazyColumn` 会疯狂重排、`Pager` 的动画会被反复打断。

纵向用 `scrollToItem`（瞬移）而不是动画：跨几百项做一个滚动动画又慢又没意义。

## 2. 三种阅读方式

`ReaderMode` 从 `{ VERTICAL, HORIZONTAL }` 扩成 `{ VERTICAL, SINGLE, DOUBLE }`
（滑动 / 单页 / 双页）。三段与官方一致 —— 它的分段控件就是
`['vertical','下拉'] ['single','單頁'] ['double','雙頁']`（`office/work/wnacg.js:802897`）。

### 首屏独占的配对

```
spread 0  →  [页 0]          第 1 页单独一屏（当封面）
spread 1  →  [页 1, 页 2]
spread 2  →  [页 3, 页 4]
```

换算收在 `ui/reader/PageSpread.kt`（纯函数，`PageSpreadTest` 钉着
n = 1..20 的往返与边界）。三处下标运算里这里最容易写错：写成 `pageCount / 2` 会少一屏，
`(pageIndex + 1) / 2` 漏掉 `- 1` 会让整本偏移一页，而表现只是「跨页图左右对调」这种
很难一眼看出的毛病。

**`pageIndex` 依然是页下标**，跨页号只在这一层换算。翻页时回报 `firstPageOfSpread(spread)`，
所以从双页切到单页会落在刚才那屏的**左半页**上，而不是跳到别的页。

### 双页共用一套缩放

`ZoomablePage` 原来把 `BoxWithConstraints` + `graphicsLayer` + `pinchAndPan` +
`detectTapGestures` 全塞在一个 composable 里，容器尺寸即单页尺寸 —— 双页没法用
（两页各自缩放的话，`clampOffset` 按半屏算，放大后图像会互相错位）。

拆成 `ZoomableBox`（容器与手势，尺寸由 `modifier` 决定）+ `ZoomablePage` / `ZoomableSpread`
（内容由 `content` 决定），整个跨页共用**一个 `ZoomState`、一层 `graphicsLayer`、
一次 `clampOffset`**。

没有右半页时（首屏、或页数为奇数的末屏）放一个等宽 `Spacer`，让单页保持**半宽左对齐** ——
居中的话单页会比相邻屏大一倍，翻页时很跳。

## 3. 旧名字 `HORIZONTAL` 的迁移

`SINGLE` 是 `HORIZONTAL` 改的名。原来的读法是：

```kotlin
runCatching { ReaderMode.valueOf(raw) }.getOrDefault(VERTICAL)
```

改名之后，存量设备上的 `"HORIZONTAL"` 会解析失败，被**静默重置成上下滚动** ——
用户没动过任何设置，阅读方式却变了，不报错也不崩溃。所以抽了纯函数
`parseReaderMode()` 显式映射，`ReaderModeParseTest` 钉住这条迁移。

## 4. 画面调节

四项：灰度、饱和度、亮度、对比度。全局一套（和阅读模式 / 高速模式同级），
存成一条 JSON（`reader_image_adjust`），默认值 = **删 key**。

### 矩阵合成

```
sat    = saturation × (1 - grayscale)          // 灰度就是把饱和度压到 0
offset = 128 × (1 - contrast) + brightness×255 // 对比度绕中灰缩放，亮度是加性偏移
前三行的 RGB 系数整体 × contrast，偏移列写 offset
```

**没有用 `ColorMatrix.timesAssign`** —— 它的结合顺序看代码不直观（偏移列是「加上去」
而不是「乘进去」），排错时很难判断到底是顺序错了还是公式错了。直接改对角线、直接写偏移列
更不容易搞错：`setToSaturation` 产出的矩阵**每行和为 1**，所以「饱和度矩阵 × 各通道同标量缩放」
就等于「把前三行整体乘上那个标量」，偏移列不受饱和度影响。

默认值 `sat=1, c=1, b=0` 得到**严格单位矩阵**，`ImageAdjustMatrixTest` 第一件事就是断言它 ——
矩阵写错通常只表现为「颜色稍微偏了一点」，肉眼很难发现。

滤镜经 `ReaderPageImage` 透传给 Coil 的 `AsyncImage(colorFilter = ...)`，画在图片自身上，
不影响黑边。调用方 `remember(imageAdjust)` 缓存 `ColorFilter`。

### 面板的两条约定

- **scrim 必须透明**。`ModalBottomSheet` 默认盖一层黑遮罩，用户会按遮罩后的观感调亮度，
  松手一看实际画面是过曝的。调色是看着画面做的事。
- **实时预览与落盘分开**。拖滑杆每帧写 DataStore 是没必要的磁盘写入（DataStore 的写入还是串行的），
  所以 `onValueChange` 只走 `previewImageAdjust` 改内存状态，`onValueChangeFinished` 才 `commitImageAdjust`。

> 官方 App **没有**这套滤镜 —— 核对过它的 i18n 键，只有阅读模式、翻页方向、自动滚动速度、
> 音量键翻页，没有亮度/饱和度之类的条目。所以这里的取值区间是自定的，没有可对齐的外部规格。

## 5. 顶栏的收藏与下载

从 `DetailScreen` 里抽出 `DownloadToggle` / `FavoriteToggle`（`ui/common/AlbumActions.kt`），
两个页面共用 —— 同一件事在两处表现成两样，用户就该怀疑它们是不是同一件事了
（和 `DownloadFormat.statusText` 同一条原则）。详情页原来的两个私有 `AlertDialog`
（体积确认、删除二次确认）一并收进 `DownloadToggle` 内部。

### 元数据从哪来

顶栏标题、收藏、下载都需要 `AlbumEntity`。阅读器**不在加载路径上联网**：

- `localAlbum()` —— 只读本地库。详情页 `recordViewed` 写过，所以
  「详情页 → 阅读器」和「书架继续阅读 → 阅读器」两条常规路径**一次请求都不会多发**
- `albumMeta()` —— 本地没有才按需拉一次详情。只在用户真的点了收藏 / 下载时才走到

⚠️ 收藏这条路**不能降级成写空元数据**：`LibraryDao.observeFavorites()` 是
`favorites JOIN albums` 的**内连接**，`album = null` 会造出一条在书架里根本看不见的收藏 ——
用户点了收藏、去书架找不到，还不报错。拿不到元数据时宁可放弃这次写入。

## 6. 阅读器改成全屏

`AppNavHost` 原来给整个 `NavHost` 加 `padding(inner)`，阅读器也吃到了。
阅读器底色是纯黑，而让出来的那条是 Scaffold 的主题底色 —— 浅色主题下就是一条白带
压在黑阅读器上。

改成只对阅读器这一条路由不加 padding，它自己用 `statusBarsPadding()` /
`navigationBarsPadding()` 处理系统栏，半透明顶栏于是能一直铺到屏幕顶端。

⚠️ **只对阅读器生效**。detail / search / 设置二级页的顶栏都依赖现有 padding，
一起改会让它们的返回键钻到状态栏底下。

## 涉及文件

| 文件 | 改动 |
|---|---|
| `ui/reader/ReaderScreen.kt` | 组装：三个 reader、chrome、面板；接上 seek |
| `ui/reader/ReaderChrome.kt` ★新 | 顶栏 + 底部面板 |
| `ui/reader/ImageAdjustSheet.kt` ★新 | 画面调节面板 |
| `ui/reader/ImageAdjustMatrix.kt` ★新 | `ImageAdjust → ColorMatrix`（纯函数） |
| `ui/reader/PageSpread.kt` ★新 | 双页索引换算（纯函数） |
| `ui/reader/ZoomablePage.kt` | 拆出 `ZoomableBox`；加 `ZoomableSpread` |
| `ui/reader/ReaderViewModel.kt` | seek / 收藏 / 下载 / 元数据 / 画面调节 |
| `ui/common/AlbumActions.kt` ★新 | 共用的收藏与下载开关（含两个确认框） |
| `ui/common/ReaderPageImage.kt` | 加 `colorFilter` 参数 |
| `data/prefs/ImageAdjust.kt` ★新 | 画面调节的数据模型 |
| `data/prefs/SettingsStore.kt` | `ReaderMode` 三态 + `HORIZONTAL` 迁移 + `imageAdjust` |
| `ui/nav/AppNav.kt` | 阅读器不加 Scaffold 内边距 |
| `ui/detail/DetailScreen.kt` | 改用共用的开关，删掉两份私有对话框 |

## 新增单测

- `ui/reader/ImageAdjustMatrixTest.kt` —— 默认值单位矩阵、灰度等价于饱和度 0、
  对比度 128 不动点、亮度偏移量、alpha 行
- `ui/reader/PageSpreadTest.kt` —— n = 1..20 的配对表、往返、末屏单页
- `data/prefs/ReaderModeParseTest.kt` —— `HORIZONTAL → SINGLE` 迁移，垃圾值回落

真机验收清单见 本文末尾的「验收清单」 ——
这次的改动**几乎全靠真机验**：滑块到底动没动、双页排版对不对、调色面板有没有把画面
遮暗，都是渲染层的事，单测碰不到。

## 没做的事

- **音量键翻页**。官方有（「開啟後在閱讀器內音量鍵只用於翻頁」），这次没做 ——
  要拦 `Activity.onKeyDown` 并在离开阅读器时还原，是一个独立改动。
- **翻页方向（从右往左 / 从左往右）**。官方阅读器设置有这一项；本次只做了官方那三段里的
  阅读方式，方向固定按从左往右。
- **自动滚动速度**。同上。


---

## 验收清单

> ⚠️ 这一项**几乎全靠真机**：`PageSpread` 的配对表和 `ImageAdjust` 的矩阵有单测，
> 但「滑块拖完画面到底动没动」「双页排版对不对」「调色面板有没有把画面遮暗」
> 都是渲染层的事，`testDebugUnitTest` 验不出来。B 组（滑块）是重点 ——
> 它是这次改动的起点。

## A. 控制层本身

- [ ] **A1** 进任意作品的阅读器 → 顶部有栏、底部有面板
  - ✅ 顶栏：返回 · 作品标题 · ♡ · ⬇
  - ✅ 底部：进度条 + 页码 · `[滑动│单页│双页]` · `高速` · `画面`
  - ❌ 底部面板被裁掉 / 三个分段挤在一起 → 面板行数或 `weight` 出了问题
- [ ] **A2** 点画面中间
  - ✅ 顶栏和底部面板一起消失 / 再点一起出现
  - ❌ 只消失一半 → 两块的显隐没接同一个状态
- [ ] **A3** 浅色主题下看阅读器顶部
  - ✅ 顶栏是半透明主题色，**它上面（状态栏那一条）也是它**，没有一条浅色横带
  - ❌ 状态栏下露出一条浅灰/白色 → `AppNav` 的 `immersive` 没生效
- [ ] **A4** 底部面板区域
  - ✅ 内容没被系统导航条压住（手势条 / 三键导航都试）
- [ ] **A5** 顶栏标题
  - ✅ 单行、末尾省略号，**不会把顶栏撑成两行**
  - ✅ 长标题也不挤掉右边的 ♡ / ⬇

## B. 进度滑块真的会跳 ← 这一组是重点

以前这是个死控件（页码变、画面不动），现在必须真的跳。

- [ ] **B1** 上下滚动模式，找一本 100 页以上的 → 拖滑块到大约 70% → 松手
  - ✅ 画面**真的滚到那一页**，页码和画面对得上
  - ❌ 只有页码变了、画面没动 → `seekTo` 没接上，或 reader 侧没消费 `seek`
- [ ] **B2** 拖动**过程中**（还没松手）看页码
  - ✅ 页码跟着手指走
  - ❌ 页码只在松手后跳一下 → `scrub` 没接上，或者拖动中被 `pageIndex` 覆盖了
- [ ] **B3** 松手那一瞬间
  - ✅ 页码**不弹回**再去新位置（松手即最终值）
- [ ] **B4** 单页模式重复 B1
  - ✅ 有翻页动画，落到目标页
- [ ] **B5** 双页模式重复 B1
  - ✅ 落到**包含**那一页的跨页上，页码记为那一屏的左半页
- [ ] **B6** 拖到最前 / 最后
  - ✅ 第 1 页 / 最后一页，不越界、不空白
- [ ] **B7** 跳完页后退出阅读器再进来
  - ✅ 停在跳过去的那一页（进度存住了）
- [ ] **B8** 先双指放大某页 → 再拖滑块跳页
  - ✅ 跳过去后**缩放自动复位**（不该带着放大状态到新页）

## C. 三种阅读方式

- [ ] **C0** **仅当设备上存过旧的「左右翻页」**：升级后打开阅读器
  - ✅ 是**单页**模式
  - ❌ 变成了上下滚动 → `parseReaderMode` 的 `HORIZONTAL` 分支没生效
- [ ] **C1** 依次切三档
  - ✅ 高亮跟着走；三档都能用，不是只有两档生效
- [ ] **C2** 在第 50 页切模式（滑动 → 单页 → 双页 → 滑动）
  - ✅ **每次都停在原来的位置附近**，不会跳回第 1 页
  - ❌ 切一次回一次开头 → 共享 `pageIndex` 断了，或 `initialIndex` 没传进去
- [ ] **C3** 双页模式的**首屏**
  - ✅ 只有第 1 页，占**左半屏**，右半屏是空的黑
  - ❌ 第 1 页和第 2 页并排 → 首屏独占没生效
- [ ] **C4** 双页模式往后翻几屏
  - ✅ 依次是 [2,3] [4,5] [6,7]…，左右不串位
- [ ] **C5** 找一本**页数为奇数的**作品 → 双页模式翻到最后一屏
  - ✅ 只剩一页，仍然在**左半屏**（不是居中、不是半宽拉伸）
- [ ] **C6** 找一本**只有一页**的作品（或页数很少的）
  - ✅ 双页模式只有一屏，无崩溃
- [ ] **C7** 双页模式下双指放大
  - ✅ 两页**一起缩放**，不会一页放大一页没动
  - ✅ 放大后拖动，两页**一起平移、不错位**
- [ ] **C8** 双页模式下点左右边缘
  - ✅ 按「屏」翻，不是按页翻

## D. 顶栏的收藏与下载

- [ ] **D1** 点 ♡ → 切到「书架 → 收藏」tab
  - ✅ 这本**在列表里，有封面和标题**
  - ❌ 列表里没有 / 是个空白条目 → `setFavorite` 的 `album` 传了 null
    （`favorites JOIN albums` 是内连接，会直接把这条丢掉）
- [ ] **D2** 再点一次 ♡ → 回书架
  - ✅ 收藏里没了
- [ ] **D3** 点 ⬇ → 去「下载」tab
  - ✅ 这本出现在队列里，**状态是「等待下载」**（不是「下载中」）
  - ✅ 顶栏那个 ⬇ 图标变成高亮
- [ ] **D4** 再点一次 ⬇（此时一个字节都没下）
  - ✅ **直接移除**，不弹任何框
- [ ] **D5** 对一本**页数 > 200** 的作品点 ⬇
  - ✅ 弹体积确认框，文案里的页数和 MB 数对得上
- [ ] **D6** 找一本**已经下完**的作品 → 点 ⬇
  - ✅ 弹「删除已下载的缓存？」，文案是「这本的 N 页会从本机删掉」
  - ❌ 文案说「已下载的 0 页」→ 用了 `doneCount` 而不是 `pageCount`
- [ ] **D7** 详情页的 ♡ / ⬇ 重复 D1–D6
  - ✅ 行为和阅读器里**完全一致**（两边共用 `AlbumActions`）

## E. 画面调节

- [ ] **E1** 点底部「画面」
  - ✅ 弹出面板：灰度 / 饱和度 / 亮度 / 对比度 + 重置
  - ✅ **面板背后的画面没有被遮暗**（不该有一层黑纱盖上来）
  - ❌ 画面明显变暗 → `scrimColor` 没设成透明
- [ ] **E2** 灰度拉满
  - ✅ 画面**立刻**变黑白
  - ✅ 左右数值显示 `100%`
- [ ] **E3** 饱和度拉到 0
  - ✅ 效果和灰度拉满**一样**（去色）
- [ ] **E4** 亮度 / 对比度各拉一下
  - ✅ 亮度整体变亮/变暗；对比度拉高时亮部更亮、暗部更暗，**中灰基本不动**
- [ ] **E5** 点「重置」
  - ✅ 四项回默认，画面**完全恢复原样**
  - ✅ 已经在默认值上时「重置」是**灰的**（点不动）
- [ ] **E6** 调到某个非默认值 → 退出阅读器 → 重进
  - ✅ 设置**还在**
- [ ] **E7** 换一本**别的作品**打开
  - ✅ 设置**也在**（这是全局设置，不是每本单独记）
- [ ] **E8** 调到非默认值后**杀进程**重进
  - ✅ 还在（说明真的落盘了，不只是内存态）
- [ ] **E9** 工作场合模式设为「不出图」→ 进阅读器
  - ✅ 只显示页码占位，**不因为开了画面调节就漏出图**
- [ ] **E10** 开着非默认的画面调节，快速翻几十页
  - ✅ 不卡顿、不闪黑、不重下（`ColorFilter` 应当被 `remember` 住）

## F. 不该被这次改动弄坏的东西 ← 反向验证，同样重要

- [ ] **F1** 上下滚动模式滚到几百页，看图是否正常
  - ✅ 不 OOM、不乱序、`lq` 高速切换仍生效
- [ ] **F2** 高速模式开关
  - ✅ 切到「高速」后图明显更糊、加载更快；关闭后回到原图
- [ ] **F3** 断网进一本**已下载完**的作品
  - ✅ 面板页码旁显示「离线」，能正常读完
- [ ] **F4** 详情页 / 搜索页 / 设置二级页
  - ✅ 顶栏返回键**没有**钻到状态栏底下（`immersive` 只该对阅读器生效）
- [ ] **F5** 从详情页的内容预览九宫格点某一页进阅读器
  - ✅ 落在**点的那一页**上，而不是上次的进度
- [ ] **F6** 阅读器里按系统返回 / 返回手势
  - ✅ 回到详情页（或来时的页面）
- [ ] **F7** 工作场合模式设为「马赛克」→ 进阅读器
  - ✅ 整页糊成马赛克，顶栏标题显示成「作品 #id」

---

## 出问题时往哪看

| 现象 | 大概位置 |
|---|---|
| B 组全红（画面不跳） | `ReaderScreen` 里各 reader 的 `LaunchedEffect(pagerState/listState, seek?.id)`；`ReaderViewModel.seekTo` |
| B2 页码不跟手 | `ReaderBottomPanel` 里的 `scrub` |
| B3 松手页码弹回 | `seekTo` 里那句 `_pageIndex.value = index` 被删了 |
| C2 切模式回开头 | `initialIndex` 参数，或 `ReaderViewModel.load()` 里 `_pageIndex` 与 `ready` 的写入顺序 |
| C3/C5 双页排版错 | `PageSpread.kt` 的三个函数（先用 `PageSpreadTest` 跑一遍） |
| C7 两页错位 | `ZoomableSpread` 是不是给两页各建了一个 `ZoomState` |
| D1 书架里看不见 | `ReaderViewModel.toggleFavorite` 里 `album` 传了 null |
| D6 文案说「0 页」 | `AlbumActions.kt` 的 `ConfirmRemoveDownload` 用了 `doneCount` |
| E1 画面变暗 | `ImageAdjustSheet` 的 `scrimColor` |
| E2–E5 颜色不对 | `ImageAdjustMatrix.kt` 的合成（先跑 `ImageAdjustMatrixTest`） |
| E6/E8 设置丢了 | `SettingsStore.setImageAdjust` —— 注意默认值是**删 key**，非默认才是写 JSON |
| E10 翻页卡顿 | `ReaderScreen` 里 `ColorFilter` 的 `remember(state.imageAdjust)` |
| F4 顶栏钻到状态栏下 | `AppNav` 的 `immersive` 判断（只该匹配 `Routes.READER`） |
