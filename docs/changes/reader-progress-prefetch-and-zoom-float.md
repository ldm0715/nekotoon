# 阅读器：进度条、尾页、跳页加载、放大浮起

一次改四件事，前三条互相咬合，所以放在一篇里。四个现象：

1. 底栏进度条**按住拖纹丝不动**，只有点击能跳页。
2. 进度条**永远到不了最后一页**（滚到底也只显示 `187 / 188`）。
3. 单页 / 双页模式跳页会**把中间所有页都加载一遍**。
4. 上下滚动模式双指放大是**就地缩放**，图片被裁在列表项那个小盒子里。

---

## 一、进度条拖不动：`blockTouches()` 与 `DragGestureNode` 的冲突 ★

### 现象与排除

按住拖滑块纹丝不动，**点击却完全正常**。同一个 M3 `Slider` 在底栏「画面」弹层里能拖。

关键对照：**区别只在容器**。「画面」弹层是 `ModalBottomSheet`，渲染在**独立 Dialog 窗口**里；
进度条在阅读器底栏，头上压着 `AppNavHost` 的 `blockTouches()`（二级页防点穿的触摸屏障）。

### 根因（读 foundation 1.11.4 源码定位）

M3 的 `Slider` 拖动走 `Modifier.draggable`，那是 `DragGestureNode`。它在**还没跨过 touch slop**
时不做最终判定，而是把决定推迟到 `PointerEventPass.Final`，源码原话（`Draggable.kt`）：

```kotlin
/**
 * This checks 2 cases: 1) A parent consumed in the main pass and this child can only see
 * that consumption during the final pass. 2) The parent actually consumed during the final pass.
 */
if (pass == PointerEventPass.Final && state.verifyConsumptionInFinalPass) {
    if (dragEvent.isConsumed) {
        moveToAwaitGesturePickupState(...)
```

而 `blockTouches()` 每一帧都在 **Main** 通道 `consume()` 掉所有 change：

```kotlin
fun Modifier.blockTouches(): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false).consume()
        do {
            val event = awaitPointerEvent()
            event.changes.forEach { it.consume() }     // ← 这里
        } while (event.changes.any { it.pressed })
    }
}
```

于是每一步都死：

1. **Main（leaf→root）**：Slider 先看到、未被消费 → 判定未过 slop → 置 `verifyConsumptionInFinalPass`；
2. 同一条 Main 通道里，root 的 `blockTouches` 把 change 消费掉；
3. **Final（root→leaf）**：Slider 看到「已被消费」→ 转入 `AwaitGesturePickup`；
4. 而那个状态要 `pointerEvent.changes.fastAll { !it.isConsumed }` 才肯重新捡起手势 ——
   在每帧都消费的 `blockTouches` 面前**永远不成立**。

**拖动因此永远起不来。点击不受影响**，因为 `detectTapGestures` 没有这套 Final 通道判定。

### 修复：进度条自己接管指针

不让 `blockTouches` 动刀（它是 `tab-pager-navigation.md` 里的触摸穿透红线），
改成底栏进度条不用 `Slider`，自绘一个 `PageProgressBar`：

- **在 `Initial` 通道 `consume()`** —— 不读、也不依赖任何人的消费状态，上游做什么都影响不到这一层；
- 按下即响应，不等 touch slop（进度条本来就该「点到哪跳到哪」）；
- 触达区从「轨道那一条」放大成整个 48dp 高的条。

自绘本身又踩了两个坑，都是这一版才发现的：

1. **`.height()` 写在进度条上没用** —— `Modifier.weight(1f)` 默认 `fill = true`，会把子项的
   **十字轴**尺寸钉在 Row 的高度上，而那个高度只由非 weight 的子项（右边那个页码 `Text`，
   约 17dp）决定。进度条自己写的 `.height(48.dp)` 会被 `constraints.constrain` 压回 17dp，
   触达区白白缩水三分之二。**高度必须写在 Row 上**。M3 的 `Slider` 靠
   `minimumInteractiveComponentSize` 绕开了这一点，自绘版没有。
2. **归一化做了两遍。** `scrub` 的语义从「页下标（Float）」改成了「0..1 的比例」，
   但显示那一端还在除以 `total - 1`：`0.5 / 187 ≈ 0.003`，滑块永远贴在左端。
   跳页**依旧是对的**（比例 → 页下标那条路没动），所以症状是
   **「列表跳对了，但滑块不告诉你跳到哪」** —— 很像没跟手，其实是在忠实地显示一个被
   除了两遍的数。

### 被否掉 / 已经被证伪的方向（别再走一遍）

1. **`valueRange` 每次重组新建对象导致 `SliderState` 重建。** 一度认定是它，实测否定：
   `remember(steps, valueRange)` 用的是 `equals`，而 `kotlin.ranges.ClosedFloatRange`
   **是带 `equals`/`hashCode` 的**（`javap` 验过），新对象与旧对象值相等，不会重键。
   旁证：「画面」弹层里唯一在调用处现拼 range 的**饱和度**滑杆一直能拖。
2. **滑块没被命中 / 触达区太小。** 点击能跳页就说明它命中了。
3. **`blockTouches` 抢了手势。** 上一次那轮（见
   `[[wnacgreader-secondary-page-stall-unresolved]]` 的记录）已经用日志验证过它不抢
   **DOWN**。这次的机制不是抢 DOWN —— 是它消费 **MOVE** 之后破坏了子节点的 Final 通道判定。
   两次查的不是同一件事。

---

## 二、进度条到不了最后一页：`firstVisibleItemIndex` 的语义

上下滚动模式用 `listState.firstVisibleItemIndex` 当页码，它的定义是「视口**顶部**落在哪一项」。而页高 ≈ 屏宽 ÷ 0.72 ≈ 1500px、视口高 ≈ 2400px：

```
contentHeight = 188 × 1500 = 282000
maxScroll     = 282000 − 2400 = 279600
末页顶部       = 187 × 1500 = 280500   ← maxScroll 还在它上面
```

滚到底时视口顶部落在**倒数第二页**里，所以最多报到 `187 / 188`。

### 尾页的高度不是随便定的 ★

加一项垫在后面就能修，但**高度必须够**。设末页高 `H`、视口高 `V`、尾页高 `S`，滚到底时视口顶部位于 `内容总高 + S − V`，要它落进末页需要：

```
S ≥ V − H
```

只按「和图片一样高」做（`S = H`）时，只要 `H < V/2`（宽扁的末页）就不成立。所以实际取的是：

```kotlin
max(按末页宽高比算出的页高, 视口高)   // S ≥ V > V − H 恒成立
```

### 三种模式都加

| 模式 | 接法 | 备注 |
|---|---|---|
| 上下滚动 | `LazyColumn` 尾部 `item(key = END_PAGE_KEY)` | 高度用上面的公式 |
| 单页 | `pageCount = { pages.size + 1 }` | `currentPage` 落在尾页时被 `onPageChanged` 的越界守卫丢掉，进度条停在上一个真实页 |
| 双页 | `totalSpreads = spreadCount(pages.size) + 1` | ⚠️ `+1` **只加在 `DoubleReader` 里**，不要改 `PageSpread.kt` —— 那是纯函数、有单测，改了会把「第 N 页属于哪一屏」的换算一起带歪 |

左右翻页的两种模式本来就没有这个问题（`pagerState.currentPage` 是准的），尾页在那里纯粹是「到头了」的视觉交代。

---

## 三、跳页为什么会加载中间所有页

| 模式 | 原来的跳页实现 | 后果 |
|---|---|---|
| 上下滚动 | `scrollToItem()` **瞬移** | 中间页零组合、零请求 ✓ |
| 单页 | `animateScrollToPage()` **动画滚过去** | 中间每页都进视口 → 组合 → 各发一次请求 ✗ |
| 双页 | 同上 | 同上 ✗ |

**加载策略本身没问题**（lazy 容器、组合即请求、滑到哪加载哪）。问题只在跳页用了带动画的滚动：从第 5 页拖到第 200 页，pager 会真的扫过 195 页。

改成 `scrollToPage`（瞬移）。左右点击翻一页的 `step()` **保留动画** —— 只差一页，扫不动多少，动画更顺。

### 进度条现在可以「拖动实时跟手跳」

跳页变瞬移之后，拖动时实时跳的代价只剩目标页那一次组合 + 一次请求，于是可以做。再叠两层节流（`ReaderChrome.kt`）：

- **前沿** `SEEK_THROTTLE_MS = 100` —— 起步立刻有反馈，同时把请求速率压到 10/s 以内。
- **尾沿** `SEEK_SETTLE_MS = 120` —— 手指停住不动时补跳一次。没有它的话，快速拖到最后那几十页会被前沿节流吃掉，松手前画面停在半路。

两层都只是**预览**，落点永远是松手（`onScrubFinished`）那一次精确跳。

### 预热改成三种模式共用、前后各 2 页

抽成 `reader/ReaderPrefetch.kt` 的 `rememberPrefetcher(pages, highSpeed)`，返回 `prefetch(center)`：

| 模式 | `center` 来源 |
|---|---|
| 上下滚动 | `firstVisibleItemIndex` |
| 单页 | `pagerState.currentPage` |
| 双页 | `firstPageOfSpread(spread)` —— 前后各 2 页正好覆盖上一屏 / 下一屏，比自己算跨页边界简单且不会漏 |

原来是**只有上下滚动模式、只向后 2 页**。补上向前是因为进度条现在拖得动了，往回拖和往前拖一样常见，而回头的页往往已经掉出内存缓存。

⚠️ **等价性仍然是命门**（`reader-prefetch-and-jank-monitor.md` 原话）：必须走同一条 `buildWorkSafeRequest`、同样的 `size`、同样的 workMode extras；`localFile != null` 跳过；`imagesSuppressed` 时整条不做。**改任何一边的请求构造，另一边必须跟。**

`beyondViewportPageCount = 1` 保留 —— 那是组合层的提前量，和请求级预热互补，别互相替代。

---

## 四、上下滚动模式放大 → 当前页浮起

### 手法：**把渲染搬上去，手势不动**

`ZoomState` 是每个列表项自己 `remember` 的，浮层看不见它。所以改成 `onZoomChanged` 回调**把 `ZoomState` 实例本身交出去**（原来是交一个 `Boolean`）：

```kotlin
// ZoomablePage.kt — pinchAndPan 里
if (wasZoomed != zoom.isZoomed) onZoomChanged(zoom)
```

`ReaderContent` 拿它当浮层要画的东西，浮层直接**共享同一个实例**：

```kotlin
// 存的是 pages 里的下标而不是 ReaderPage 本身 —— onReload 会整份换掉 pages，
// 攥着一个旧的 ReaderPage 会让浮层用过期 URL 去请求。
var floating by remember { mutableStateOf<Pair<Int, ZoomState>?>(null) }
```

（也因此 `VerticalReader` 的列表从 `items` 改成了 `itemsIndexed`：浮层要用**列表下标**
去 `pages` 里现取那一页，而 `ReaderPage.index` 是「页在作品里的序号」这个业务字段，
两者不保证恒等。）

### 为什么必须共享而不是另起一个

浮层是**新组合出来**的节点，它拿不到用户正在进行的那次捏合 —— Compose 的命中路径在按下那一刻就固定了。如果给浮层另起一个 `ZoomState`，用户捏到一半会**断档**，必须抬手重捏。

共享之后：手势仍然由列表项那个节点持有并持续驱动 `zoom.scale`，浮层只是**换个全屏容器把它画出来**。捏合不断档。

### 位置与退出

浮层在内容层**之后**、两条控制栏**之前** —— 盖住列表，但底栏仍然点得到（「缩放」开关还得够得着）。左右点击不翻页（放大时用户的意图是看细节），中间点击仍然切控制栏。

退出就是**缩回 1x**：`pinchAndPan` 里 `zoom.isZoomed` 变 false → 回调 → `floating = null` → 浮层消失、列表解锁、回到原滚动位置。不需要额外的返回键处理。

### ⚠️ 两份状态又出现了

`zoomed`（外层滚动锁）和 `floating`（要浮起谁）是**两份必须同步的状态** —— 和 `reader-zoom-lock-desync.md` 那个「没有缩放却整本划不动」是同一类病。`ReaderScreen` 里三个 `LaunchedEffect`（`pageIndex` / `zoomEnabled` / `mode`）**每一处都要把它们一起复位**，一个都不能漏。

已知的小偏差（不修）：浮起后的第一段捏合里，内联那个节点仍按**列表项尺寸**做 `clampOffset`，夹取范围偏保守；用户松手再捏时由浮层节点（全屏尺寸）接管。

### 被否掉的方案

**浮层自己挂手势、把捏合「搬」过去。** 会丢掉进行中的手势，缩放断档 —— 见上。

**只让用户重新捏一次**（浮起后从 1x 开始）。等于把「捏合放大」变成「捏合触发一次跳转再捏一次」，多一个动作。

---

## 别踩回去

1. **进度条不要换回 M3 的 `Slider`** —— 它会和 `blockTouches()` 打架（第一节）。真要换，先解决那对冲突。看到的症状是**「只能点、不能拖」**，点正常工作最容易让人以为是触达区或命中测试的问题，别往那边查。
2. **别往「`valueRange` 身份 / `SliderState` 重建」上查** —— 已经用 `javap` 验过 `ClosedFloatRange` 有 `equals`，这条路是死的。
3. **`blockTouches()` 的代价要记住**：它每一帧 consume 所有 change，会破坏**任何**在 `PointerEventPass.Final` 做消费确认的子节点（`DragGestureNode` 就是）。以后再遇到「二级页里某个自绘控件的拖动不灵」，先想这一条。改它之前先看 `tab-pager-navigation.md` 的触摸穿透红线。
4. **`Modifier.weight(1f)` 的十字轴陷阱**：`fill` 默认 `true`，会把子项的高度钉成 Row 的高度，而 Row 的高度**只由非 weight 的子项决定**。子项自己写 `.height(48.dp)` 会被 `constrain` 压回去。想要确定的触达高度，把 `.height()` 写在 **Row** 上（或给 Row `heightIn(min = …)`）。项目里凡是「Row/Column + weight 子项 + 子项自带尺寸」的地方都适用。
5. **归一化值不要在读取端再归一化一次**。进度条的 `scrub` 是 0..1 的比例，`pageIndex` 是页下标 —— 这两个语义只差一个除数，写错时**跳页仍然正确、只有视觉错**，症状会伪装成「不跟手」。改这类来回换算时，把 `fraction → pageIndex → fraction` 在纸上走一遍。
6. **阅读器三种模式的跳页一律瞬移。** 出现 `animateScrollToPage` 就意味着「跳到第 N 页 = 加载中间 N 页」。`step()` 是唯一保留动画的地方，因为它只差一页。
7. **尾页高度是 `max(页高, 视口高)`，不是「和图片一样高」。** 改动它之前先看第二节那个 `S ≥ V − H` 的推导。
8. **`PageSpread.kt` 不动。** 尾页那个 `+1` 只加在 `DoubleReader`。
9. **`zoomed` 和 `floating` 必须一起复位**，三个 `LaunchedEffect` 一个都不能漏。同 `reader-zoom-lock-desync.md`。
10. **预热的等价性**：`rememberPrefetcher` 里的请求构造与 `ZoomablePage` 的显示请求必须一直等价。改一边，另一边跟。

---

## 验收清单

> 三种模式的滑动 / 翻页手感都必须用 **release 包**验 —— debug 会把首帧组合成本放大 2~3 倍，结论不可信（见 `r8-release-and-search-ime.md`）。

### A. 进度条

- [ ] **A1** 按住底栏进度条左右拖
  - ✅ 滑块跟手、页码实时变、列表跟着瞬移过去
  - ❌ 滑块纹丝不动 → 进度条又被换回 M3 `Slider` 了（第一条第 1 点）
  - ❌ **滑块贴在左端不动**，但列表跳对了 → 归一化做了两遍（第一条第 5 点）
  - ❌ 列表不动但页码在变 → 跳页不是瞬移，或者节流把它吃光了
- [ ] **A1b** 手指按在进度条**轨道上下方一点的空白处**拖
  - ✅ 照样能拖（触达区是整个 48dp 高的条）
  - ❌ 拖不动 → `.height()` 又写到进度条上去了，被 `weight(1f)` 压成了十几 dp（第一条第 4 点）
- [ ] **A2** 快速来回猛拖几次
  - ✅ 手指停住后画面跟上滑块位置；松手落在滑块处
  - ❌ 停住后画面卡在半路 → 尾沿那个 `LaunchedEffect` 没了
- [ ] **A3** 点进度条某处（不拖）
  - ✅ 直接跳过去
- [ ] **A4** 拖到最右端
  - ✅ 停在 `N / N`，画面上是尾页
  - ❌ 仍是 `N-1 / N` → 尾页高度不够（第二节）
- [ ] **A5** 阅读器底栏「画面」→ 四个滑杆（灰度 / 饱和度 / 亮度 / 对比度）
  - ✅ 四个都能拖，画面实时跟着变
  - ℹ️ 这四个是 M3 `Slider` 且一直正常 —— 它们在独立 Dialog 窗口里，头上没有 `blockTouches`。**这条是对照组，出事说明动到了别的东西**

### B. 尾页

- [ ] **B1** 上下滚动滑到底
  - ✅ 出现黑底「已经是最后一张了」
- [ ] **B2** 单页模式翻到最后一页再翻一次
  - ✅ 出现尾页；再往前翻能回来
- [ ] **B3** 双页模式翻到最后一屏再翻一次
  - ✅ 尾页**独占一屏**（不是挤在最后一屏的右半边）
- [ ] **B4** 停在尾页时看进度条
  - ✅ 显示 `N / N`
  - ❌ 显示异常数字（如 `189 / 188`）→ `onPageChanged` 的越界守卫被动了

### C. 跳页加载

- [ ] **C1** 单页模式从第 5 页跳到第 200 页（拖进度条）
  - ✅ 立刻到，`adb logcat -s Http` 只看到 198~202 附近的请求
  - ❌ 中间页被逐页加载 → 还留着 `animateScrollToPage`
- [ ] **C2** 双页模式同上
  - ✅ 同上
- [ ] **C3** 快速连续翻页（滑动画模式）
  - ✅ 页图不再是「每页落地都是刚加载出来」
- [ ] **C4** 往回翻几页
  - ✅ 不再每次现等（`PREFETCH_BEHIND` 生效）
- [ ] **C5** 换画质 / 换显示级别后再翻页
  - ✅ 预热照常生效
  - ❌ 预热失效 → `rememberPrefetcher` 的 `remember` key 与返回的 lambda 不同步了
- [ ] **C6** 内存不炸（长列表连翻几十页）
  - ❌ 内存持续涨到 OOM → 预热变成不定长 / 没指定尺寸了

### D. 放大浮起（上下滚动模式）

- [ ] **D1** 双指放大
  - ✅ 当前页**浮起成全屏单页**，缩放**不断档**（手指不用抬起来重捏）
  - ❌ 就地放大、图片还在列表项那个盒子里 → 浮层没接上
  - ❌ 捏到一半断档 → 没共享 `ZoomState`
- [ ] **D2** 浮起后单指拖动 / 双击
  - ✅ 能拖着看细节；双击在 1x / 2x 之间切
- [ ] **D3** 缩回 1x
  - ✅ 浮层自动收回，回到原滚动位置且能继续滚
  - ❌ 收不回来 → `floating` 没在 `onZoomChanged` 里复位
  - ❌ 收回了但划不动 → `zoomed` 没跟着复位
- [ ] **D4** 放大状态下切阅读方式（底栏「滑动 / 单页 / 双页」）
  - ✅ 新模式立刻可滚动 / 可翻页
  - ❌ 整本划不动 → 有一处 `LaunchedEffect` 漏了 `floating = null`
- [ ] **D5** 放大状态下关掉底栏「缩放」开关
  - ✅ 立刻回到 1x、能继续滚
- [ ] **D6** 浮起后点中间
  - ✅ 控制栏显隐正常；底栏的「缩放」开关仍然点得到
- [ ] **D7** 关掉「缩放」开关后双指捏
  - ✅ 什么都不发生（不浮起、不缩放）
