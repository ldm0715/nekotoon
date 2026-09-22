# 首页表头随滚动收起

## 做了什么

首页头部原先固定占两行共 116dp（搜索胶囊 68 + tab 行 48），往下滑也不让位。
现在**跟手收到一行**：

```
展开 (116dp)                        收起 (48dp)
┌───────────────────────────┐      ┌───────────────────────────┐
│ ╭───────────────────╮   ◉ │      │ 推荐 分类 排行  ⌕  ◉      │
│ │ ⌕ 搜索作品        │     │      └───────────────────────────┘
│ ╰───────────────────╯     │
│   推荐    分类    排行     │
└───────────────────────────┘
```

- 锚点：`ui/home/HomeHeader.kt`（新）、`ui/common/ListTopConnection.kt`（新）
- 触发：**按位置** —— 列表不在顶部就收、回到顶部才展开
- 收起后那一行当成一条工具条，两枚键走 32dp 那一档（`ListToolbar` 同款）
- 上一版（`home-search-and-work-mode-toggle.md`）里那枚 48dp 的显示级别键，展开态的
  样子不变，收起态改成 32dp

## 为什么这么做

### 跟手用 M3 官方记账，不自研

参照实现 `AVBox/` 自研过两轮「增量记账」式顶栏、两轮装机 bug，结论写在
`AVBox/skill/avbox-mobile-ui-spec.md` §6.6：

> ⚠️ **不要再自研"增量记账"式滚动状态** —— 根因是"记账"与"列表真实位置"是两套状态，
> 程序性列表复位必然失联。

所以收起量完全由 `TopAppBarDefaults.exitUntilCollapsedScrollBehavior()` 的
`state.heightOffset` 累加，我们只是读它、并把它接到 pager 上。

### ★ 但 M3 看不见「列表到底了」，必须补一条信号

`javap -c` 读 `ExitUntilCollapsedScrollBehavior$nestedScrollConnection$1` 的结论：
它让表头展开的那一支条件是 **`consumed.y >= 0 && available.y > 0`** —— 即
「有一段向下的位移**没人要**」，含义是列表已经到底了。

而 `PullToRefreshModifierNode.onPostScroll` 在 `distanceFraction < 1` 时调
`consumeAvailableOffset(available)`，把这段余量**整个吃掉**。下拉刷新在三个 pane
内部、比表头挂连接的地方更内层，所以表头永远收到 0。

不补这条信号的表现（不是推测）：**滑回顶部表头不回来；继续拽，先弹出下拉刷新的转圈，
拽过约 80dp（PTR 阈值）后表头才展开，而且同时触发了一次刷新。**

补法是两条，缺一不可：

| 信号 | 取在哪 | 管什么 |
|---|---|---|
| 位移 | `.nestedScroll` 挂在 `LazyColumn` / `AlbumGrid` / `AlbumList` 的 `modifier` 上 —— 那位置**已经在 `PullToRefreshBox` 之内** | 跟手展开 |
| 位置 | `snapshotFlow { firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset == 0 }` | 程序性复位后展开 |

⚠️ **只有位移信号不够**：换分类 / 点「更多」跳分类这类**程序性复位**让列表瞬间回到顶部，
一帧滚动位移都不产生，钩子没有东西可收 —— 表头会一直停在收起态。

⚠️ 这不是「自研记账」：记账仍然全是 M3 的，这里只补它拿不到的两个信号。

### ★ 搜索胶囊是**同一个节点**缩过去的

收起态那枚 ⌕ 不是另一枚键 —— 就是那条胶囊。胶囊与圆形键都是
`RoundedCornerShape(percent = 50)`，所以**形状不用变**，只有宽 / 高 / 位置变：
右缘钉住（始终留出「显示级别键 + 8dp」），宽从通栏缩到 32dp、高从 48 缩到 32。

内容左右边距跟着一起收（16dp → 6dp = `(ChipHeight − IconRow) / 2`），缩到 32dp 时
那枚 20dp 的图标正好落在圆心。

⛔ 初版做成了「胶囊向上滑走 + 一枚 ⌕ 从右边划进来」两件不相干的事，用户原话
「我还以为是从上面那个大搜索框变下来的」—— 读起来是有东西划进来，不是搜索框缩成了小键。

## 别踩回去

- ⛔ **不能让 pane 自己变成有状态的共享件**。三个 tab 的滚动 state 全是页内
  `remember`（`RecommendPane.kt` / `AlbumListPane.kt`），`AlbumListPane` 还被搜索页共用。
  上提签名 = 动共享组件 + 三个 pane。信号走 `compositionLocalOf`，默认 `null`，
  搜索页与书架读到 null 时**整个修饰符不加**（不是「挂上去但不生效」）。
- ⚠️ **`onSizeChanged` 必须挂在搜索带的最外层**。放在 `padding` / `height` 之内只能量到
  48dp，而收缩距离要的是这一整条（含上下内边距）的 68dp。`heightOffsetLimit` 由这个
  实测值设置（M3 默认 0 = 表头不动），写出前判等否则每帧都写。
- ⚠️ **`heightOffset` 只能在布局期读**（`Modifier.layout` / `offset` 的 lambda）。
  在组合期读 = 滚动每一帧重组整条表头，而里面是 `PrimaryTabRow`（`SubcomposeLayout`
  + 3 个 tab）。组合期只允许看见一个**量化过**的布尔量
  （`derivedStateOf { -heightOffset > bandPx / 2 }`），它只在跨阈值时通知一次。
- ⚠️ **节点身份全程稳定**：一个 `PrimaryTabRow`、一条胶囊、一枚键，从头用到尾。
  用 `if (collapsed) A else B` 或 `AnimatedContent` 换分支会重建 `PrimaryTabRow`。
  显示级别键**单独一层**（`Box` 的 `TopEnd`）就是为这个 —— 展开时在胶囊右边、
  收起时在 tab 行右边，但始终是同一个节点。
- ⚠️ **tab 行右端让位的速度是收缩的 3 倍**（`progress * 3`）：让位跟不上时，
  tab 行的右端还压在键的 x 范围里，而表头往上收时两者 y 会重叠 —— 圆形键会压住「排行」。
- ⚠️ **`appGlass` 不能挂在可点击的 `Surface` 上** —— 这一条 `ui-design.md` §二 早就写着，
  这次还是踩了，因为**面原先一直是 48dp、MIS 不起作用，把它缩到 32dp 才现出来**。
  M3 `Surface.kt` 里只有**非点击**的那个重载不插 `minimumInteractiveComponentSize()`，
  另外四个（`onClick` / `selected` / `checked` / disable 版）全插。正确顺序照抄
  `IconButtonSurface`：`minimumInteractiveComponentSize()` → 真实尺寸 → `appGlass` →
  `clip` → `clickable`。症状是**两个同心圆**。
- ⚠️ **MIS 把节点撑到 48dp 的同时会把内容居中**，所以可见的圆比节点小一圈、两侧各内缩。
  两枚键的落点都要把这圈补掉，可见的圆才落在页面 16dp 竖线上 —— 同 `AppTopBar`
  取 `Spacing.sm` 的理由（那边是静态的，这边尺寸在动）。
- ⚠️ `HOME_TAB_LABELS` 提在文件级：每次重组现 `map` 一份新列表会换掉 `PrimaryTabRow`
  内容 lambda 的身份、逼它重新 subcompose。

## 已知代价

表头高度每帧变 → `HorizontalPager` 每帧改高 → 里面的 `LazyVerticalGrid` 每帧重测。
这是「腾出空间」的必然代价（M3 的 `Scaffold` 走浮层、不给空间，所以没这个问题）。
**没在真机上量过掉帧**，要量用 release 包 + `JankMonitor`。

## 验收清单

**通过的样子**

- 往下滑：表头连续收成一行，搜索胶囊**连续缩成**小圆键，tab 行从下面滑上来
- 滑回顶部：表头连续展开回来，不用多拽
- 收起态一行是 `[推荐|分类|排行] ⌕ ◉`，三块间距均匀、两端对齐页面 16dp 竖线
- 收起态两枚键同大（32dp）；展开态显示级别键与胶囊同高（48dp）
- 换分类 / 点「更多」跳分类 → 列表回顶后表头**自动展开**
- 在顶部继续下拉 → 表头先展开，然后才轮到下拉刷新的转圈

**失败的样子**

- 搜索键（收起后那个小圆）**重影、两个同心圆** → `appGlass` 又挂到可感知点击的 `Surface`
  上了，或者它是 `modifier` 里的第一项（在 MIS 之外）
- 收起后两个圆**各偏 8dp**、不落在页面 16dp 竖线上 → MIS 的居中量没补
- 滑回顶部表头不回来、要拽一段才回来 → 位移信号的钩子没挂在 `PullToRefreshBox`
  **内容**这一层（挂在表头那一层会被 PTR 吃掉）
- 换完分类表头不回展开 → 位置上报那段没了
- 收起态圆形键压住「排行」→ tab 行右端让位没提前（`progress * 3` 那条）
- 滚动时整条表头重组、掉帧 → 有谁在组合期读了 `heightOffset`
- tab 指示器在展开 / 收起切换时闪一下 → 换了分支、`PrimaryTabRow` 被重建
