# 「滑几下就滑不动，等一会又好」：`blockTouches()` 每帧消费 MOVE 打死了拖拽手势

## 症状

> 「表现为滑不动」「先能滑，滑几下后才坏」「等一会就又可以了」

**只在二级页 / 阅读器**（详情页、搜索·分类·排行结果、阅读器），一级 tab 正常。
画面**不掉帧**——是**手势根本起不来**。

这个病拖了很久才定位，因为它的形态是
**「快速甩能滑 / 按住停一下再慢慢拖就完全拖不动 / 松手重新甩又能滑」**。
不按这个顺序试，很容易被归到掉帧或网络等待上
（见 `reader-prefetch-and-jank-monitor.md` 与 `r8-release-and-search-ime.md`
反复强调的那条「先分清是哪一半坏了」）。

**最省事的判据**：随便找一页——**按住停 1 秒再慢慢往下拖，拖得动吗？**

## 根因

`ui/nav/PageChrome.kt` 的 `blockTouches()` 挂在 `AppNavHost` 上、覆盖**所有二级页**
（tab 层不挂）。原实现是「按下那一刻起，每一帧 `consume()` 掉所有 change」：

```kotlin
awaitEachGesture {
    awaitFirstDown(requireUnconsumed = false).consume()
    do {
        val event = awaitPointerEvent()
        event.changes.forEach { it.consume() }     // ← 元凶
    } while (event.changes.any { it.pressed })
}
```

**同一段代码在 `reader-progress-prefetch-and-zoom-float.md` 里已经害过一次 M3 `Slider`。**
当时只当成「Slider 的问题」修掉了（进度条改自绘），**没有回头验列表** ——
因为 `ScrollableNode` 看起来和 `DraggableNode` 是两回事。

### 实际上它们是同一个状态机

本机 Compose foundation **1.11.4** 源码（`F:\Android_cache\gradle` 缓存里的 `-sources.jar`）：

| 组件 | 链路 |
|---|---|
| `Modifier.scrollable` | `Scrollable.kt:183` → `ScrollableNode`（`:284-299`） |
| `Modifier.verticalScroll` | `Scroll.kt:356` → `scrollableArea` → `ScrollableAreaNode`（`:304`）在 `onAttach` 里 `delegate(ScrollableNode(...))`（`:332-346`） |
| `LazyColumn` | `LazyList.kt:143` `.scrollableArea(...)` |
| `HorizontalPager` | `LazyLayoutPager.kt:190-199` `.scrollableArea(...)` |
| M3 `Slider` | `Draggable.kt:303-319` `DraggableNode` |

`ScrollableNode` **继承 `DragGestureNode`**（`Scrollable.kt:294`），构造成员里
传给基类的四个参数和 `DraggableNode` **逐字相同**。那条 Final 通道判定的流程因此一模一样：

1. DOWN 之后第一帧位移**没过 touch slop** → 不立即判定，置
   `AwaitTouchSlop.verifyConsumptionInFinalPass = true`（`Draggable.kt:871/879/888`）；
2. Main 通道是 **leaf→root**（`HitPathTracker.kt:446` 在 children 递归 `:283-291` 之后），
   所以它算 slop 时看到的是「未被消费」；**然后**同一帧 Main 末尾，屏障把 change 消费掉；
3. Final 通道（root→leaf，`:464` → `:469`）它再看到 `isConsumed == true` →
   `moveToAwaitGesturePickupState`（`Draggable.kt:913-918`）；
4. `AwaitGesturePickup` 只在「**某一帧所有 change 都未被消费**」时才复位
   （`Draggable.kt:948`；KDoc `:1147-1152`：*once a gesture is lost … until all fingers are up*）
   → 对「每帧都消费」的屏障**永远不成立**。

> ⚠️ **消费标记在同一帧的三个 pass 之间是保留的，而且跨节点共享**：
> `HitPathTracker` 三趟用的是同一个 `PointerEvent`（`:421` / `:460`），
> 每个节点的 change 是浅拷贝、共享 `consumedDelegate`
> （`:541-550` + `PointerEvent.kt:612/622-627/897-902`）。
> **所以「换一条通道消费」救不了 —— 只要消费 MOVE，这条路就必死。**

### 为什么「有时候又能滑」

两条逃生舱，正好解释了症状为什么时好时坏：

1. **第一帧就跨过 touch slop**（快速甩）：Main 上子节点先看到未被消费 →
   `Draggable.kt:882-886` 直接 `consume()` + `moveToDraggingState`；之后
   `processDraggingState` 只在 Main 判定（`:977`），子节点在 Main 上永远先于祖先 → 一路正常。
2. **`startDragImmediately()` 为 true**：`ScrollableNode` 读的是
   `scrollingLogic.shouldScrollImmediately()` = `isScrollInProgress`（`Scrollable.kt:413/934-936`）。
   **列表还在惯性滑动中**时，DOWN 那一帧在 **Initial** 就被消费并直接进 `Dragging`
   （`Draggable.kt:771-795`），**slop 与 Final 判定整段跳过**。

→ 连着甩时每次都落在上一次的惯性里，所以「能滑」；中间一停顿、列表静止，
下一次慢慢拖就「坏」；重新甩一下又「能滑」。用户感知成「滑几下后坏、等一会又好」。

### 顺带排除：那份 atrace 里的调度搁浅是**另一回事**

`atrace_finger.txt`（2026-09-19，104 秒 / 234 万条事件）里主线程确实有
**66 次 >20ms 的 runnable 等待、累计 4521ms、最长 696.9ms**，且当时有 5 个核空闲
（`InputDispatcher` 在 `167146.511262` 唤醒它，`167147.208157` 才上 CPU）。
**那是真的，但它管的是掉帧，不是「滑不动」。**

手势状态机虽然跑在主线程上，但它失败的原因是**逻辑性的**（Final 通道判定），
跟主线程有没有被调度无关。**别拿那份 trace 去解释这个症状。**
（那份 trace 的价值在别处，分析脚本见 `docs/learning/12-testing-debugging.md`。）

## 改动

```kotlin
fun Modifier.blockTouches(): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        // 只消费 DOWN
        awaitFirstDown(requireUnconsumed = false).consume()
    }
}
```

**挡住穿透只需要 DOWN**，两边的理由都成立：

- 下面那些卡片的点击走 `detectTapGestures` → `awaitFirstDown()`，它的
  `requireUnconsumed` 默认是 **`true`**（`TapGestureDetector.kt:131` → `:311-313`），
  DOWN 既已被这一层消费，它们根本拿不到手势；
- 列表的 `DragGestureNode` 认 DOWN 用的是
  `isChangedToDown(requireUnconsumed = false)`（`Draggable.kt:752`），**不看消费标记**
  → 照常进入 slop 判定，MOVE 未被消费就能正常起手。

`awaitEachGesture` 自带 `awaitAllPointersUp()`，所以只消费 DOWN 之后直接返回是安全的。

## 被否掉的方案

- **「把消费搬到 `Initial` 通道」**。消费标记跨 pass 保留，子节点在 Main 上照样看到
  已消费 → 一样死。**任何 pass、任何时机消费 MOVE 都不行。**
- **「把屏障收窄到 `AppTopBar`」**（只给真正有缝隙的那几块 chrome 挂）。方向更正确、
  收益更好（连下面那条「已知取舍」也没了），但**要求先穷举所有缝隙**。
  `PageChrome` 原 KDoc 明确写过「详情页的滚动区、搜索页的列表也有同类缝隙」，
  加上转场期间页面按 `slideInHorizontally { it / 8 }` 偏移会露出边缘 ——
  漏一处就是「点二级页顶栏点开了下面的书」的红线事故。
  **先做最小改动，把风险压在一处。**
- **换成非指针机制做防点穿**（`nestedScroll` 之类）。见 `GestureIsolation.kt:22-47`：
  点击穿透只能在指针层挡，嵌套滚动不参与命中测试。

## 别踩回去

1. **`blockTouches()` 只消费 DOWN。** 看到 `event.changes.forEach { it.consume() }`
   重新出现在这个函数里 → 直接回退。它的症状是 **「甩得动、慢慢拖不动」**，
   不是掉帧、不是网络、不是调度 —— 别往那三个方向查。
2. **`scrollable` / `verticalScroll` / `LazyColumn` / `HorizontalPager` 和 M3 `Slider`
   是同一个 `DragGestureNode`。** 那条 Final 通道判定对它们一视同仁。
   以后在二级页上遇到「某个滚动 / 拖动不灵」，先想这一条。
3. **`PageProgressBar` 不要换回 M3 `Slider`。** 它当初就是被同一个坑逼成自绘的
   （在 `Initial` 通道消费）。坑现在填了，但自绘那版的触达区更大（整个 48dp 条），
   换回去没有任何好处，还要重验一遍。
4. **别再往这个函数里加消费逻辑**（消费 UP、消费多指……）。
   每一次「更保险」的消费，都要在 Final 通道上把上面的推理重走一遍。
5. **`GestureIsolation.kt` 与 `inner-tab-swipe.md` 里有一句是错的**：
   「子级 `scrollable` 先拿到、先消费，我们在根上再 `consume()` 对已消费的 change 是幂等的」
   —— 那只在「祖先**过了 slop 之后**才消费」时成立（`detectHorizontalDragGestures` 属于这种）。
   `blockTouches` 是「每帧无条件」，子级在 slop 阶段**并不消费**，撞的正是 Final 判定。
6. **`reader-progress-prefetch-and-zoom-float.md:58` 那句「点击不受影响，因为
   `detectTapGestures` 没有这套 Final 通道判定」不准确**：它有
   （`TapGestureDetector.kt:390-395`），真正保住点按的是同一函数 `:379-382` 的提前返回
   —— **要求 DOWN 与 UP 之间没有 MOVE 帧**。
   推论：屏障会让「带位移的点按」失败，只放过干净点按。
7. **`docs/changes/` 的索引里那句「触摸穿透只信 A1 / A3」要保持**，
   但要知道它**没有强区分度**：那个位置本来也未必有人消费，
   「什么都没发生」不能单独证明屏障生效（`tab-pager-navigation.md:365` 已经隐约意识到）。

## 已知取舍（本次新引入）—— 2026-09-20 实测**观察不到**

不再消费 MOVE 之后，理论上**在二级页顶栏上竖着拖，会把被盖住的 tab 层列表拖滚动**
（当时看不见，返回才露馅）。横向那半边早就不成立（tab 层 `userScrollEnabled = false`）。

**实测（2026-09-20）：搜索页、详情页各自在顶栏竖着拖，返回后首页列表位置都没变。**
所以这个取舍目前不成立，也就不必为它去收窄屏障（见「被否掉的方案」第二条）。

⚠️ **原因是未解释的**，只记了现象。可能是「只消费 DOWN」同样让下面 tab 层的
`ScrollableNode` 拿不到手势，也可能是命中测试根本到不了那一层 —— 真要依赖这个结论时，
先按上面的步骤重测一遍，别当成已证明的性质。

真出现拖穿的话，正解是**收窄屏障范围**，**不是把 MOVE 加回来**。

## 验收清单

**通过的样子：**

1. **详情页正文：按住停 1 秒，再慢慢往下拖 → 能拖动了** —— 这条是核心判据，
   改动前是「完全不动」；
2. 详情页 / 搜索页 / 分类 / 排行 / 阅读器：**慢拖、快甩、惯性中接手**三种起手方式**都能滑**；
3. 阅读器：上下滚动能滑、左右翻页正常、双指缩放正常、**底栏进度条仍能拖**；
4. **点详情页顶栏空白处 → 什么都不发生**（下面的书不会被点开）；
5. **点搜索页输入框以外的空白处 → 什么都不发生**。

> **2026-09-20 首次实测：① ~ ⑤ 全过。** 核心判据「按住停 1 秒再慢慢拖」已验证能拖动。

**失败的样子：**

- **又变成「快速甩能滑、慢慢拖不动」** → 有人把 MOVE 的消费加回来了（第 1 条）。
  这是**唯一**该看 `PageChrome.kt` 的症状，别往掉帧 / 网络 / 调度方向查。
- **点二级页顶栏空白处点开了下面的书** → 屏障被去掉，或者 `AppNavHost` 上那句
  `Modifier.then(if (atTabLevel) Modifier else Modifier.blockTouches())`
  被改成了「条件性地生效」（`PageChrome` KDoc 里有反例代码）。
- **阅读器底栏进度条拖不动了** → 有人把它换回了 M3 `Slider`（第 3 条）。
- **在二级页顶栏竖着拖、返回后首页列表位置变了** → 见「已知取舍」，
  按那节的办法收窄屏障，别加消费。
