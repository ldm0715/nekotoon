# 音量键翻页

**日期**：2026-09-26

## 要它做什么

在阅读器里用音量键翻页 —— 单手握持时拇指够不到屏幕中部的翻页区。

幅度**不给用户调**，由阅读方式决定：上下滚动推一屏（留一成重叠）、单页翻一页、双页翻一屏。
设置里只有一个开关，住「设置 → 阅读设置 → 翻页」。

## 三个约束（都不是读代码能一眼看出来的）

### 1. 只能从 `Activity.onKeyDown` 拦，Compose 收不到

`Modifier.onKeyEvent` 只在**节点持有焦点**时才被调用，而阅读器里没有任何可获焦节点 ——
全 App 唯一的 `FocusRequester` 在搜索框（`SearchBar`）。要让它工作得先给阅读器塞一个
`focusable()` + 进屏 `requestFocus()`，还得处理和 `ModalBottomSheet` 抢焦点后的重夺。

所以挂 `MainActivity.onKeyDown`。顺带三件事自然成立：

- `blockTouches()` / `pointerInput` 处理的是 `PointerEvent`，**不会吃掉按键**；
- `AppLockGate` / `ProxyGate` 是**替换**语义，锁着时阅读器根本不存在，不用在按键里判锁屏；
- `ModalBottomSheet` 是独立 window，开着时按键到不了 Activity —— 弹层里音量键照常调音量，
  这正是想要的。

发起方（Activity）与处理方（阅读器的 VM）互相看不见，中间借 `ui/reader/VolumeKeys` 这个
小单例传一声（形态同 `JankMonitor`）。**用「回调在不在」表示「阅读器在不在前台」**，
省掉一个要记得清的布尔标志 —— 代价是 `ReaderViewModel.onCleared` 里必须注销，
忘了的症状是「退出阅读器后音量键一直调不动音量」。

### 2. 现成的 `seekTo` 不能用 —— 双页模式下会退化

`ReaderViewModel.seekTo` 是唯一的程序性跳页入口，但它按**页下标**工作：

| 模式 | `seekTo(pageIndex + 1)` 的实际效果 |
|---|---|
| 单页 | 下一页 ✓ |
| 双页 | **落在同一个跨页上 = 按了没反应**（`spreadOf` 把相邻两页并成一个） |
| 纵向 | 「瞬移到下一张图的顶部」，不是滚一屏 |

「一屏」在这三种模式里是三件不同的事，只有各自的 reader 知道。所以新增一条
**「翻一屏」请求通道**（`TurnRequest` + `_turn` + `turnId`，照 `SeekRequest` 那三点式），
由它们各自消费：

- 纵向：`listState.scrollBy(viewport * 0.9f * delta)` —— 视口高现取
  `listState.layoutInfo.viewportSize.height`（`AutoScroll` 也是这么拿的）；
  `scrollBy` 到底时返回 ≤0，自己就是终点，不用额外判界。
- 单页 / 双页：复用点击翻页那枚 private 扩展 `PagerState.step(scope, delta, lastIndex)`，
  语义与点击完全一致。

⚠️ 没有走「回调冒泡」：那要把三个 scroll state 提升到 `ReaderContent`，
而它们现在各自住在自己的 composable 里。

### 3. 方向不要自己算

`AutoScroll.kt:73-78` 已经写死了这条：`reverseLayout` 已经把 RTL 对齐，
**`currentPage + 1` 恒等于「下一页」**。音量键的 `±1` 同理，不按 `ReaderDirection` 翻符号。

## ★ 方向：装机实测反过来了

最初的实现是「音量 + = 往后翻」（照多数阅读器的惯例）。**装机实测用户报方向反了**，
参照物是滑动模式的手感 —— 上面那个键对应「视口往上走」，也就是看到前面的内容。

现在：**音量 + → 往回翻，音量 − → 往后翻**。

映射写在 `MainActivity.onKeyDown` 一处，**三种模式共用**。这是有意的：方向语义不该按模式分裂，
否则同一颗键在滑动模式下和在单页模式下含义相反。注释里照实写了「一开始写反了」，
免得下一个人看着符号觉得不对劲又改回去。

## 长按

系统会以 `repeatCount` 递增重复调用 `onKeyDown`（约 50ms 一次，取决于设置），
所以长按天然连续翻 —— 但**必须节流**：不节流按住一秒能翻二十屏，看不住。
`TURN_THROTTLE_MS = 120`（≈ 每秒 8 次）。节流掉的那次**也吃掉**，
否则长按连翻时音量会被一起调下去。

开关关着时 handler 返回 `false` 放行 —— ⚠️ **必须放行**，返回 `true` 的话音量键被吃掉
却什么都不做，用户会觉得「关了这个开关反而调不了音量」。

## 不做

- **幅度不可调**：它是「设一次就不动」的偏好，给一个多数人不会动的档位选择不划算。
- **不在阅读器弹层加这个开关**：同另外四项默认值，住设置页。
- **不引入 Compose 焦点 / `onKeyEvent`**：见上面第 1 条。
- **不动 `AppNav` 的 `BackHandler`**：它 `enabled = atTabLevel`，阅读器在前台时是关的。
- **不写单测**：这次全是接线，没有值得测的纯函数（项目规矩：纯函数才写 JVM 单测）。

## 相关的既有教训

- `ReaderSettingsSheet` 那个弹层里，阅读方式 / 画质 / 方向 / 自动滚动速度四项是**会话态**，
  弹层里改的不落盘（见 `frontend.md` §四）。音量键翻页不同 —— 它是**默认值**，落盘，
  同 `readerZoom`（全项目唯一另一个「布尔 + 落盘」的阅读设置）。
