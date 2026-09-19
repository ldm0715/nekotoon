# 阅读器「没有缩放却整本划不动」：缩放锁与缩放真值的失同步

## 症状

阅读器在**画面明显没有放大**的情况下，滚动 / 翻页永久失效——
上下滚动模式划不动，左右 / 双页模式翻不了页。没有报错、没有占位，
就是「整本死了」。恢复只能靠瞎蒙（再捏一下、或把缩放开关关掉）。

## 根因：锁和真值是两份状态，生命周期没对齐

- **锁**：`ReaderContent` 里的 `var zoomed`，控制外层
  `LazyColumn` / `HorizontalPager` 的 `userScrollEnabled = !zoomed`；
- **真值**：每个 item 自己 `remember { ZoomState() }` 的 `scale`，
  `pinchAndPan` 用 `handling = twoFingers || zoom.isZoomed` 决定吃不吃单指拖动。

两者必须同步——「真值说没缩放但锁还开着」就是整本划不动且毫无可见原因。
实测有两条失同步路径：

1. **放大状态下切阅读模式**。`setMode` 只改 `mode` 不动 `pageIndex`，而解锁 effect
   是 `LaunchedEffect(pageIndex) { zoomed = false }` —— key 不变不重跑。模式一换，
   item 子树重建、所有 `ZoomState` 归零，但 `zoomed = true` 原样带进新模式：
   页面是未缩放的，滚动 / 翻页却永久关着。
2. **缩放开关关掉再打开**。关掉时 `zoomed` 复位了（`LaunchedEffect(state.zoomEnabled)`），
   但各 item 的 `zoom.scale` 还留着旧值。再打开后：图像按残值放大显示，
   `pinchAndPan` 的 `handling` 照着 `isZoomed = true` 吃掉**所有单指拖动**，
   而外层锁又是开着的——「图变回放大的、而且整本划不动」。

## 修复（两处，各自堵一条路）

- `ReaderScreen.kt`：补 `LaunchedEffect(state.mode) { zoomed = false }`；
- `ZoomablePage.kt`：`ZoomableBox` 内补
  `LaunchedEffect(zoomEnabled) { if (!zoomEnabled) zoom.reset() }` ——
  关掉开关时把缩放**真值**一并归零，不留残值等下次打开复活
  （原来那行「强制按 1 倍渲染」保留作双保险，只管渲染管不到手势判据）。

顺带：此修复与「`scale > 1f` 配 `isZoomed > 1.01f` 阈值不一致导致整本划不动」
（见 `reader-chrome-and-zoom.md`）是**同一类病的两次发作**——
「要不要吃拖动」和「要不要上锁」必须用同一个判据、同一份状态。

## 别踩回去

1. **`zoomed`（锁）与 `ZoomState.scale`（真值）是两份状态**。动它们任何一个的
   生命周期（key 集、重置时机、作用域）都要把另一个考虑进去；
   长远方向是把锁收进单一来源，但在那之前两处 effect 一个都不能删；
2. `setMode` **不要**顺手去改 `pageIndex` 来触发重置——那会把阅读位置动掉，
   解锁必须由锁自己负责；
3. `pinchAndPan` 的 `handling` 判据和 `onZoomChanged` 上报**必须同源**
   （`zoom.isZoomed`），别再写出两个差一点的阈值。

## 验收清单

**通过的样子：**

1. 双指放大后**切模式**（上下 / 单页 / 双页）：新模式立即可翻 / 可滚；
2. 双指放大后**关掉缩放开关再打开**：图从头像 1 倍开始，单指滑动照常；
3. 放大状态下双击复位、捏合回 1 倍，滚动立即恢复（原有行为不回归）。

**失败的样子：**

- 页面没放大但划不动 → 两份状态又失同步了，先查有没有人动过那三个
  `LaunchedEffect` 的 key；
- 放大后图能被拖出屏幕 / 拖到某个方向卡住 → `clampOffset` 拿到了 0
  （`size` 被提前存成局部变量了，见 `ZoomablePage` 的注释）；
- 翻回看过的页闪一下转圈 → 有人动了 `imageLoader` 的
  `interceptorCoroutineContext`（内存缓存同步命中的前提，见
  `reader-perf-regression-and-placeholder.md`）。
