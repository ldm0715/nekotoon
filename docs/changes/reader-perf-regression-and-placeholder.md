# 阅读器卡顿的二次修复：撤掉错误的线程搬家 + 页码常驻占位

这一篇修正的是 [`reader-image-pipeline-off-main.md`](reader-image-pipeline-off-main.md)。
**那篇的根因判断是错的，它的修改本身就是回归的来源。** 先读那一篇的「已被推翻」横幅，
再看这里。

## 症状（两轮）

1. 进阅读器会卡住，即便图已经加载出来
2. 滑动过程会卡住
3. 用户反馈：**上一轮改完之后，情况比改之前更糟**

## 一、被证伪的前提

`reader-image-pipeline-off-main.md` 写道：

> `EngineInterceptor` 里是 `withContext(request.fetcherCoroutineContext) { fetcher.fetch() }` ——
> **拦截器、fetcher、decoder 三段各自一个上下文，而三段的默认值都是 `Main.immediate`**

Coil 3.5.0 `coil-core/src/commonMain/kotlin/coil3/request/ImageRequest.kt` 的 `Defaults` 原文：

```kotlin
class Defaults(
    val fileSystem: FileSystem = defaultFileSystem(),
    val interceptorCoroutineContext: CoroutineContext = EmptyCoroutineContext,
    val fetcherCoroutineContext: CoroutineContext = ioCoroutineDispatcher(),
    val decoderCoroutineContext: CoroutineContext = ioCoroutineDispatcher(),
    ...
```

于是 `18cc6a4` 那三行的真实效果是：

| 那一行 | 实际效果 |
|---|---|
| `.fetcherCoroutineContext(Dispatchers.IO)` | **空操作** —— 默认已经是 IO |
| `.decoderCoroutineContext(Dispatchers.Default)` | IO → Default，无实质差别 |
| `.interceptorCoroutineContext(Dispatchers.Default)` | **唯一真正生效的改动，且是有害的那个** |

### 为什么 interceptor 那一段**必须**留在主线程

`interceptorCoroutineContext` 默认是 `EmptyCoroutineContext`，于是继承 ImageLoader
作用域的 `Main.immediate`。这是 Coil **刻意**的设计，不是疏忽：

`EngineInterceptor` 里的**内存缓存查询**跑在这一段。只有留在 `Main.immediate` 上，
内存命中才能在**同一帧同步返回**，`AsyncImage` 直接进 `Success`、**不经过 `Loading` 态**。

挪到 `Dispatchers.Default` 之后，每个请求（**包括纯内存缓存命中**）都要走
Main → Default → Main 两次线程跳转。后果是**每一页滚进视口都会先闪过一次 Loading 态**。

### 这一条和 `e199c6a` 叠加成了回归

`e199c6a`（「页图加等待提示」）往 Loading 态里放了两样**持续占用主线程**的东西：

- `CircularProgressIndicator` —— M3 不确定态 = **无限动画**，在场就每帧重绘
- `LaunchedEffect { while (true) { delay(1_000); waitedSeconds += 1 } }` ——
  每秒重组一次含 `AsyncImage` 的整个 `ReaderPageImage`

改之前，已解码过的页滚回来是同步命中、压根不进 Loading 态，这两样都不会被创建。
改之后**每一页都要创建再销毁一遍**。**这就是「改完更糟」的机制。**

### 顺带证伪的第二条

原文说「最容易致命的是拦截器，因为 `ThrottleInterceptor` 里是阻塞的
`Semaphore.acquire()`」。**不成立。** `ThrottleInterceptor` 是 **OkHttp 的 application
interceptor**（`HttpClients` 里 `addInterceptor` 传进去的），经 `Call.enqueue` 跑在
OkHttp 自己的线程池上，**从来没有**跑在 Coil 的 interceptor 上下文里。

## 二、页码改成常驻占位

### 需求

用户原话：

> 需要对应的黑屏位置需要有页码，然后这些是默认占位的，即便图片没传，
> 这些格子也已经建好。这样即便图片没加载，但是有了位置只需要等图片出来即可

### 改成什么

| 层 | 内容 | 什么时候在 |
|---|---|---|
| 第一层（常驻） | `第 N 页` | 只要 `!loaded`，**无条件** |
| 第二层（叠加） | 转圈 + `图片较大，请稍候` / `已等待 {s} 秒…` | 只在 `started && 超过 2 秒` |

和 `reader-page-placeholder.md` 那版「三级互斥」的区别：**页码不再是一档，而是底**。
等待提示是**叠在页码下面**的第二层，不取代页码。

格子的尺寸早就由调用方预分配好了（上下滚动是 `ZoomablePage` 的 `aspectRatio(w/h)`，
单页 / 双页是整屏），所以图没到时那是一块**尺寸正确的纯黑**，位置不会因为图到了而跳。
三种阅读方式共用 `ReaderPageImage` 这一段，行为一致。

### 为什么转圈必须延后到 2 秒

不是观感偏好，是**性能要求**。见上面「叠加成了回归」那一节 ——
`CircularProgressIndicator` 是无限动画、秒数每秒重组一次子树。
一上来就挂的话，正常速度翻过去、以及内存缓存命中的页全都要白白创建再销毁一遍。
延后到 2 秒，**只有真的等久了的页**才付这个成本。

### 顺带修掉计时器空转

计时器的条件是 `!waitHint || loaded`，也就是**只有图出来了才停**。但
`!started` 那一档只写页码、**根本不读 `waitedSeconds`** —— 让一个每秒重组
整棵子树的协程空转，纯亏。现在条件加上 `!started`（且 `started` 进 key）。

## 三、去掉每页的 `BoxWithConstraints`

`ZoomablePage.kt` 的 `ZoomableBox` 原来是 `BoxWithConstraints`，**只为了把容器宽高
喂给 `ZoomState.clampOffset`**。

`BoxWithConstraints` 是 `SubcomposeLayout` —— 在 `LazyColumn` / `HorizontalPager`
的 item 里，它的**子组合发生在 measure 阶段**：每滚进一页就要在当帧同步组合一次
整页内容（`AsyncImage`、文本、动画全在里面）。快速滑动时这笔钱每页都要付。

而那两个数根本不用它来取：`PointerInputScope` 自带 `size`，同文件的 `onTap`
早就在用 `size.width` 分左中右三个点击区了。换成普通 `Box`。

⚠️ `size` 要**在手势里现读**，不能在 `awaitEachGesture` 之前先存成局部变量 ——
`pointerInput` 的块在节点 attach 时就启动，那时可能还没测量过，`size` 会是 0。

## 四、进场层不再开整屏离屏缓冲

`ReaderScreen` 进场动画给整屏 `graphicsLayer` 设了 `alpha`，默认的 `Auto` 合成策略
会在 `alpha < 1` 时开一个**整屏离屏缓冲** —— 而这一层底下压着的正是阅读器的整个列表，
那笔开销恰好撞在列表首次 measure + 首批解码的那几帧上。

改成 `CompositingStrategy.ModulateAlpha`（逐绘制指令乘 alpha）。能这么换的前提是
**内容互不重叠**：阅读器一屏就是一张（双页模式并排两张）页图，不存在重叠处叠色的问题。

## 五、`localPageCount` 的 stat 次数

`DownloadRepo.localPageCount` 原来用的是 `FileFilter` 重载：

```kotlin
dir.listFiles { f -> f.isFile && 名字匹配 && f.length() > 0 }
```

两个重载长得几乎一样，代价差一倍：

| 重载 | 过滤器拿到什么 | 每个条目的 `stat` 次数 |
|---|---|---|
| `listFiles { f -> … }` = `FileFilter` | `File` | `isFile` 1 次 + `length()` 1 次 |
| `listFiles { _, name -> … }` = `FilenameFilter` | 目录 + 名字**字符串** | **0 次** |

于是**目录下每一个条目**（含 `meta.json`、`.part`、其它杂文件）都吃两次 `stat`。
一本 495 页的书约 990 次。改成 `FilenameFilter`（按名字先筛，0 次 `stat`），
只有活下来的 `page_*.img` 才 `length()` 一次。

⚠️ **`length() > 0` 不能省** —— `DownloadRepoTest` 有一条用例钉住了「0 字节 = 没下完」。
写入路径（`.part` → `renameTo`，且 0 字节直接删）按理产不出 0 字节的 `.img`，
但那条检查防的是**写入路径之外**的来源（备份恢复、外部工具），
正是「磁盘才是唯一事实来源」这条原则要覆盖的情形。

> 这一条是**推断，尚未验证**。见下面「还没结案的部分」。

## 六、加载阶段耗时日志

`ReaderViewModel.load()` 在 `ready` 落地处打一行：

```
aid=385414 就绪：本地扫描 1840ms、取页共 1850ms、495 页、来源 LOCAL、落在第 12 页
```

`adb logcat -s ReaderLoad`

**这行日志别删。** `ready` 之前界面是 `LoadingBox`，**压根没有东西可滑** ——
「进阅读器卡了两秒才能滑动」和「这段耗时太长」是同一件事，但**根因完全不同**：
本地扫描慢、网络慢、还是真的掉帧，三者修法互不相干。理由同 `RequestCounter`
的存在理由：**「改动有没有效果只能靠感觉」是这个项目反复踩的坑。**

## 测量方法论：两个把人带偏的指标

这一轮最大的教训是**先量再改**，而量的时候有两个坑：

### `dumpsys gfxinfo` 的 `Number High input latency` 不可信

它报 **4549 / 5955 帧**（≈ 每帧都慢），但同一份输出里 `Janky frames` 只有
**3.85%**，而 `Janky frames (legacy)` 报 **32.34%** —— 差值全是这个计数器灌进去的。

上一轮就是被它带偏的。**别再用它判断「输入延迟」**，看 `Janky frames` 和直方图。

### Choreographer 的阈值是 30 帧

`Skipped N frames` 只在掉帧超过 30 帧（约 500ms）时才打印。
实测应用侧**零条**这个日志、直方图里最慢一帧 **250ms**、300ms 以上**零帧** ——
也就是说**根本不存在 2 秒的主线程阻塞**。

拿这两个数一卡，「主线程被堵死」这个假设当场出局，不用再猜。

### 请求侧的现成证据

`HttpClients` 的 `debugLogging = true` 是写死的，`Http` / `ReqCount` 标签在打每个请求。
**一整轮操作零条请求**，直接排除了「网络慢」。

## 别踩回去

1. **不要动 `imageLoader` 的三个 `*CoroutineContext`。** 一个都别加，也一个都别删 ——
   默认值就是对的。尤其 `interceptorCoroutineContext`：它不是「为了编排请求」，
   它是**内存缓存能同步命中**的前提。
2. **不要往 Loading 态里加无限动画或每秒重组的东西**，除非它延后出现。
   `Canvas.drawBitmap` 要等所有绘制指令跑完才回报，但 `CircularProgressIndicator`
   在场就是每帧重绘。
3. **lazy item 里不要用 `BoxWithConstraints` / 任何 `SubcomposeLayout`**，
   子组合会落到 measure 阶段。要尺寸就用 `PointerInputScope.size` /
   `Layout` 的 `measurables` / `onSizeChanged`。
4. **`ModulateAlpha` 的前提是内容不重叠。** 哪天阅读器变成允许两页交叠
   （比如共享元素转场），这里要改回 `Auto`。
5. **别删 `ReaderLoad` 那行日志**，理由见上。
6. `reader-page-placeholder.md` 和 `reader-image-pipeline-off-main.md` 的
   **正文结论都已被本篇取代**，只当历史读。

## 验收清单

**通过的样子：**

1. 进阅读器 → 立刻能滑，不用等图。
2. 快速连续滑动 → **始终跟手**，不再「图在转就滑不动」。
3. 每个没出图的格子都是**尺寸正确的一块黑 + 「第 N 页」**，三种模式（滑动 / 单页 /
   双页）都是。图到了页码就消失，位置不跳。
4. 正常速度翻页时**几乎看不到转圈**；只有真的等超过 2 秒的页才出现
   「图片较大，请稍候」，8 秒后转「已等待 N 秒」。
5. 看过的页滚回来 → **直接就是图**，不闪 Loading（这是 interceptor 上下文没被挪走的证据）。
6. 双指放大到最大后四个方向拖到底，图**不能被拖出屏幕**；双击放大 / 复位正常；
   底栏关掉「缩放」后外层滚动不被锁死。

**失败的样子：**

- 又变成「图在加载就卡」 → 三个 `*CoroutineContext` 被人加回来了。
- 翻回看过的页还要闪一下转圈 → 同上，内存缓存不再同步命中。
- 一整屏都在转圈 → 转圈的延后条件（`waitedSeconds >= WAIT_HINT_GRACE_SECONDS`）被去掉了。
- 详情页预览九宫格出现文字 / 转圈 → `waitHint` 的关断被破坏了。
- 滚动时列表「跳一下」 → 占位尺寸算错了（`ZoomablePage` 的 `aspectRatio` 兜底 `0.72f`）。
- 放大后图能被拖出屏幕 / 拖到某个方向就卡住 → `clampOffset` 拿到了错误的宽高
  （有人把 `size` 提前存成局部变量，拿到了 0）。

## 还没结案的部分

用户验收时反馈：滑动卡顿和页码占位**已修复**，但**第一次进入仍会卡约 2 秒**。

上面「五、`localPageCount` 的 stat 次数」是针对这一条改的，但**只是推断，没有验证**：

- 已排除：主线程阻塞（零条 `Skipped frames`、最慢一帧 250ms）、网络（零条请求）
- 推断：零请求说明走的是本地路径，`load()` 的耗时就在 `readMeta`（解析含 N 组
  `dims` 的 JSON）+ `localPageCount`（约 990 次 `stat`，冷 dentry 缓存下可到秒级，
  **第二次就快** —— 正好对上「第一次进入」）
- **缺的那一步**：`ReaderLoad` 那行日志的实测值。三种结果对应三个方向：

| 实测 | 结论 |
|---|---|
| 本地扫描占大头 | 推断成立，2× 的收益不够的话再谈要不要去掉大小检查（要改那条测试，属产品决定） |
| 扫描很快、总耗时也很快 | 推断错了，2 秒在别处，得重查 |
| 来源是 `NETWORK` | 那本不是本地的，方向完全不对 |

**下一轮动手前，先要这行日志。**
