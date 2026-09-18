# tab 层改为可拖拽 pager

> 2026-09-18 · 四个底部 tab 从「NavHost 的四个 destination」改成「一个 `HorizontalPager`
> 的四页」，二级页改由 NavHost 叠在上面承载；连带修掉滚动位置丢失与触摸穿透。
>
> 上一阶段的动效基础设施与返回键见
> [`motion-and-back-navigation.md`](./motion-and-back-navigation.md)。
>
> ---
>
> ## ⚠️ 后面的手势归属已经反转 —— 先读这一段
>
> 本文描述时，**外层（四个大 tab）可拖拽、内层（页内 tab）不可拖拽**。
> 2026-09-18 晚些时候反过来了：**外层 `userScrollEnabled = false`，横滑只切页内的 tab**。
> 见 [`inner-tab-swipe.md`](inner-tab-swipe.md)。
>
> 所以读这篇时注意：
>
> - **架构、滚动位置保活、`blockTouches`、`pageChrome`、转场与掉帧那几节全部仍然有效。**
> - 凡是讲「谁抢谁的手势」的地方（**§1.7**、起因里那句「跟手拖拽」、
>   别踩回去第 6 条、验收清单 A4/A5/B3/B4）**都已作废**，文中逐处标了。
> - 「外层可拖拽」当初的动机（内容在隔壁的空间感）现在由**页内 tab** 承担，
>   大 tab 只能点底栏切。

## 起因

四个 tab 是四个独立的 Nav destination，切 tab 就是整个内容区做一次转场 ——
没有「内容在隔壁」的空间感。用户要求改成**跟手拖拽**的横向翻页。

---

## 一、架构

### 1.1 三层叠放

```
Box(fillMaxSize)
├── Scaffold(bottomBar = TabBar)      ① tab 层：明确在最下面
│   └── HorizontalPager(4 页)
├── NavHost(startDestination = shell) ② 二级页：盖住底栏
└── （共享元素浮层，尚未做）
```

`NavHost` 只剩二级页：`detail` / `search` / `reader` / `settings/{section}` / `downloads_page`。
四个 tab 的**路由被删掉了**，`TABS` 里的 `key` 不再是路由，只剩「给 pager 当 key」一个用途。

### 1.2 `Routes.SHELL`：NavHost 的透明空壳 ★

`NavHost` 必须有个 `startDestination`，于是留一个**全屏透明、不渲染任何内容**的空壳。
它同时兼任「当前没有二级页」的判据：`currentRoute == Routes.SHELL` 就是 tab 层。

比 `previousBackStackEntry == null` 可靠 —— 而且 `null`（NavHost 首次组合之前那一帧）
也必须当成 tab 层，否则首帧底栏不显示，会看到它"弹"出来一下。

⚠️ 空壳**不能**加 `pointerInput`：Compose 的命中测试只收集带 pointer input 的节点，
空 `Box` 不在其中，事件才会穿透到下面的 pager 和底栏。

### 1.3 `Routes.DOWNLOADS_PAGE`：影子路由

详情页那行下载状态仍然是 `navigate(DOWNLOADS)` 压在详情之上（返回回到详情）。
但 `DOWNLOADS` 归 pager 了，直接 pop 会退回 tab 层。所以另开一条**只被 push**
的 `downloads_page`，复用同一个 `DownloadsScreen`。

⚠️ 它会与 pager 里那一页**共用同一个 `DownloadsViewModel` 实例**（两处都走
`viewModel(factory = …)`，作用域是 Activity，按类名做 key）。这是**收益不是 bug** ——
多选态两边天然一致。别"修"成两个实例。

### 1.4 `pageChrome()`：二级页必须自己铺底 ★

今天页面的底色来自 `Scaffold(containerColor = surface)`。二级页搬到 Scaffold 之外后，
**不铺底就会透出下面的列表** —— 而且这是最难自查的一类问题：内容一多就看不出来，
只有加载中的空档才露馅。

新建 `ui/nav/PageChrome.kt`：

```kotlin
fun Modifier.pageChrome(): Modifier = this
    .background(MaterialTheme.colorScheme.background)   // 必须在 insets 之前，要出血到状态栏底下
    .windowInsetsPadding(WindowInsets.systemBars)
```

四个二级 destination 全挂上。**阅读器不挂**（它自己铺纯黑 + 自己处理系统栏）。

连带：`AppNav.kt` 里那个 `immersive` 特判可以删了 —— 变量没了，语义由
「所有二级页都不吃 Scaffold 内边距」承担。

### 1.5 `blockTouches()`：触摸穿透 ★

二级页的顶栏（`AppTopBar`）是个普通 `Row`，**本身不是 pointer input 节点** ——
只有它里面那几个图标按钮是。于是点顶栏的空白处时，命中测试在这一层的子树里找不到
节点，会继续往后找，**落到下面 pager 的列表上** —— 在那个位置恰好压着的卡片会被点开。

修法是给 NavHost 覆盖层加一层全屏消费。**但必须是「条件性地加修饰符」，不能是
「条件性地生效」**：

```kotlin
// ✗ 错的：挂在 tab 层时这个节点**依然在命中路径上**，pager 会彻底划不动
fun Modifier.blockTouches(enabled: Boolean) =
    pointerInput(enabled) { if (!enabled) return@pointerInput; awaitEachGesture { … } }
```

一个「永远挂起、什么也不做」的 pointer input 节点**依旧是命中测试的候选**。
这是 Compose 命中测试里很反直觉的一点。

### 1.6 `SettingsViewModel` 必须提升

`SettingsViewModel.init` 有真实副作用，所以全 App 只能有一个实例。早先靠
`navController.getBackStackEntry(Routes.SETTINGS)` 复用主页那一个 ——
settings 现在不是 destination 了，那么写会**直接抛 `IllegalArgumentException`**。

现在在 `AppNavHost` 这一层建一次，pager 第 4 页和设置二级页共用。

### 1.7 内部 tab：**禁用拖拽**的 pager

> ⚠️ **2026-09-18 已反转**：下面这段的理由**不再成立**（外层现在不可拖拽）。
> 内层现在**就是可拖拽的那一层**，`userScrollEnabled = true`。
> 见 [`inner-tab-swipe.md`](inner-tab-swipe.md)。
> 本节仍然有效的只有「不能用裸 `when`」和「`visited` 门禁」两条。

首页（推荐/分类/排行）和书架（收藏/浏览记录/已缓存）原来是裸 `when`。

不能退回 `when`（切走销毁整棵子树、而且外面没有任何 `SaveableStateProvider` 接着，
滚动位置必然丢）；更**不能**用可拖拽的嵌套 pager —— 那会和外层抢横向手势，
结果是「在正文区域横滑永远切不了底部 tab」，正好毁掉这次改造的主诉求。

```kotlin
HorizontalPager(
    state = innerPager,
    userScrollEnabled = false,   // ★ 不消费横向拖拽 —— ⚠️ 现在这里是 true
    beyondViewportPageCount = N - 1,
) { page -> if (page in visited) 内容 else Box(fillMaxSize) }
```

`visited` 门禁不能省：`beyondViewportPageCount` 给满后所有页都会进组合，
没访问过的页只渲染空 `Box` —— 否则 `BrowseViewModel` / `RankingViewModel`
会在**启动时**就被创建、各发一次请求。这个项目的接口是限流敏感的
（见 [`../rate-limit.md`](../rate-limit.md)）。

---

## 二、滚动位置保活 —— 踩了三轮

这一块来回最久，把过程记下来。

### 2.1 第一轮：`when` → pager，指望 pager 自带的 `SaveableStateHolder`

**失败了。** 但当时的测试是**污染的**：`RecommendPane` 的 list state 声明在
`else ->` 分支里，测的是那个已知有问题的页，另外两个页根本没被验。于是得出了
「saveable 恢复不成立」这个错误结论，绕了一大圈。

### 2.2 第二轮：改成「全部常驻 + 访问门禁」，位置靠 `remember` 原生语义

位置确实保住了。但**组合面积炸了**：4 个外层页 × 每页最多 3 个内部页，
同时在组合里的屏从「1 页 + 1 个内部页」变成 **8 屏以上**。

### 2.3 第三轮：缩回最小组合，又想靠 saveable 恢复

又踩了同一个坑的另一半。最终状态是：

| 层 | `beyondViewportPageCount` | 保活方式 |
|---|---|---|
| 外层 tab | `TABS.size - 1`（全部） | 常驻组合，`remember` 原生语义 |
| 内部 tab | `N - 1`（全部）+ `visited` 门禁 | 同上，未访问的只渲染空 `Box` |

### 2.4 ★ 一个必须记住的坑：提前返回会吃掉 `rememberSaveable`

`ShelfTab` 里原本是这样的：

```kotlin
if (rows.isEmpty()) { EmptyBox(emptyText); return }   // ← 提前返回
…
val gridState = rememberSaveable(scrollKey, saver = LazyGridState.Saver) { … }
```

Compose 的位置记忆靠「同一个函数里所有 `remember*` 每次都以相同顺序执行」。
提前返回一旦生效，后面那两个槽位就整段消失，恢复出来的值被直接丢掉 ——
表现就是「切回来永远回到顶部」。

而书架的 `rows` 在数据到达前恰好是空列表（`ShelfViewModel` 用
`WhileSubscribed(5_000)` + `initialValue = emptyList()`），所以这条路径**必然**走到。

**所有滚动 state 都必须在任何提前返回之前无条件声明。**
`RecommendPane` 的 `LazyColumn` 犯的是同一个错的变体（隐式 state 落在分支里）。

### 2.5 `ShelfTab` 的滚动 state 改成 `rememberSaveable`

```kotlin
val gridState = rememberSaveable(scrollKey, saver = LazyGridState.Saver) { LazyGridState() }
```

`rememberSaveable(inputs)` 的语义恰好就是原来要的「换 `scrollKey` = 换分组 = 重建」：
inputs 变了就不恢复旧值。**换分组回顶这个行为没有被改掉。**

---

## 三、切换动画 —— 踩了四轮，其中三轮建立在错误假设上

### 3.1 发现：Compose 自己有个预跳阈值

反编译 `androidx.compose.foundation.pager.PagerStateKt`：

```
79: getFirstVisibleItemIndex
85: Math.abs
88: iconst_3
89: if_icmplt  142          // 距离 < 3 → 直接动画
…
137: LazyLayoutScrollScope.snapToItem(II)V   // 距离 >= 3 → 先【瞬移】预跳
…
186: SuspendAnimationKt.animate              // 再动画剩下的一段
```

`MaxPagesForAnimateScroll = 3`。我们四个 tab 的下标是 0..3，所以
**「首页 ↔ 设置」正好踩到它**：一帧内瞬移 + 组合两三屏。

对照：滑动永远只跨一页、永远不触发这些 —— 这正是
**「滑动流畅、点底栏掉帧」** 的全部原因，不是错觉。

### 3.2 ★ 一个把我带偏很久的错误假设

我一度认定设备是 **120Hz**、帧预算 8.33ms，于是把实测的「中位帧 9ms」
判定为掉帧主因，并围绕「少组合」做了两轮改造。

实测 `adb shell dumpsys display`：

```
mActiveSfDisplayMode = {id=1, vsyncRate=60.00 Hz}
activeMode            = {vsyncRate=60.00 Hz}
```

**这台跑在 60Hz，预算是 16.67ms。** 7–9ms 完全在预算内，帧率从来不是问题。

**教训：先量设备，再谈帧预算。**

### 3.3 试过并撤掉的两条路

| 方案 | 结果 |
|---|---|
| 全部常驻（跳跃时不组合） | 位置保住了，但每帧都背着几屏的测量与绘制 |
| 按「目标页有没有组合好」分横扫 / 淡入淡出 | 建立在 3.2 的错误假设上，且用户明确否掉「两种动画」 |

最终回到**最简的一条**：单一路径、`Motion.tabSwitch(distance)` 按距离给时长
（相邻 240ms，跨 2 页以上 320ms 封顶）。

### 3.4 ⚠️ 未解决：点底栏切 tab 被指掉帧

**这个问题没有解决。** 但下面要说清楚一件事：**仪表上看不出掉帧** —— 已经因为
照着"掉帧"这个描述去优化帧率绕过三轮了，不要再重复。

`dumpsys gfxinfo` 在「反复切 tab」窗口里测到的：

| | 值 | 60Hz 的预算 16.67ms |
|---|---|---|
| Janky frames | 2.5% ~ 5% | 正常 |
| 中位帧 | 7 ~ 9ms | ✅ |
| 90 / 95 分位 | 11~13 / 16ms | ✅（95 分位贴着线） |
| GPU | 3ms 平坦 | 空着 |
| Slow UI thread | 41 / 42 个 janky 帧 | |
| High input latency | 1074 / 1676 ≈ 64% | 见下 |

### 已经排除的假设（★ 别再查这两条）

1. **「设备是 120Hz、预算 8.33ms」** —— 实测 `dumpsys display` 是 **60Hz**。
   见 3.2。

2. **「有东西在不停重绘，UI 线程长期忙」** —— 实测**静止 10 秒产出 0 帧**：

   ```bash
   adb shell dumpsys gfxinfo com.wnacgreader.app reset
   # 什么都不做，屏幕别熄，等 10 秒
   adb shell dumpsys gfxinfo com.wnacgreader.app | head -7
   # → Total frames rendered: 0
   ```

   所以那条 `High input latency ≈ 64%` **不能**读成"长期忙" —— `gfxinfo` 只统计
   **产出过的帧**，静止时不出帧。它描述的其实是「交互产生的那些帧里，
   输入排队等待的比例偏高」，而不是"后台一直在重绘"。

   连带作废的嫌疑名单：`AlbumCover` 的呼吸占位、一直转的
   `CircularProgressIndicator`、`ReaderPageImage` 的 `while(true){delay(1_000)}`
   ticker、`WhileSubscribed` 的 Room 活跃查询 —— **都清白**。

### 还没问清的问题（下一步从这里开始）

仪表正常但用户主观说卡，说明要抓的**不是帧耗时**。先把主观描述问细：

1. 点底栏之后是「等一下才开始动」，还是「一开始动就不顺」？
   —— 前者是起手延迟，去看 `PagerState.animateScrollToPage` 内部的
   `awaitScrollDependencies` 是不是要等一帧才开跑
2. 不顺的是**内容**，还是**底栏**（指示器 / 图标）？
3. **跨页**（首页→设置）比**相邻**（首页→书架）更明显吗？
   —— 若只跨页明显，就还是 `MaxPagesForAnimateScroll = 3` 那一下预跳（见 3.1）

**不要再没问清这三点就去改动画参数或组合面积。**

---

## 四、验证

### 已通过

- `./gradlew assembleDebug` / `testDebugUnitTest`（含 `WorkSafeGuardTest`）
- **冷启动只有 `act=home` 一个请求**（`adb logcat -s Http` 实测）——
  `beyondViewportPageCount` 给满**不会**多出请求：`ShelfViewModel` /
  `DownloadsViewModel` 都没有 `init` 块，只暴露 Room / DataStore 的 Flow；
  有网络副作用的 `SettingsViewModel` 本来就要在这一层建。
- 底栏四个 tab 之间切换的滚动位置保住了
- 返回列表零动画（tab 层不在 NavHost 里，转场够不着它）

### ⚠️ 真机尚未人工确认

清单见 本文末尾的「验收清单」，
其中**触摸穿透**（点二级页顶栏空白处会不会点开下面的卡片）是最需要盯的一条 ——
它是这次改造最大的单点假设。

---

## 五、这次没做的

| 项 | 说明 |
|---|---|
| 共享元素封面飞行 | 详情页进入仍是横向推入，`PageEnter` 的注释里留了口子 |
| 搜索框原地展开 | 仍未做 |
| 底栏跟随二级页收放 | 底栏还是硬切（`if (atTabLevel)`），位移动画没做 |
| **切 tab 掉帧** | 见 3.4，根因未定位 |

## 六、别踩回去

1. **`Routes.SHELL` 的空壳不能加 `pointerInput`** —— 加了下面的 pager 就划不动。
2. **`blockTouches()` 必须条件性地增删修饰符**，不能条件性地生效。
3. **所有滚动 state 在任何提前返回之前无条件声明**（2.4）。
4. **二级页必须挂 `pageChrome()`** —— 不挂会透出下面的列表，而且很难发现。
5. **阅读器不要挂 `pageChrome()`**，它自己铺纯黑。
6. ~~**内部 tab 不能改成可拖拽的 pager**，会和外层抢横向手势。~~
   ⚠️ **2026-09-18 已反转**：现在正是内部可拖拽、外层不可拖拽
   （`userScrollEnabled = false`）。手势归属整个翻过来了，
   见 [`inner-tab-swipe.md`](inner-tab-swipe.md)。
7. **`downloads_page` 与 pager 第 3 页共用 ViewModel 是刻意的**，别拆成两个。
8. **改 `beyondViewportPageCount` 之前先想清楚滚动位置靠什么保活** ——
   这一块来回踩了三轮（第二节）。
9. **谈帧预算之前先量设备的刷新率**（3.2）。


---

## 验收清单

> ⚠️ **A 组是红线**：触摸穿透一旦漏了，用户点二级页顶栏的空白处会**点开下面的书**。
> 这是这次改造最大的单点假设（`blockTouches` + 空壳层不吃事件）。

## A. 触摸穿透 ← 红线

- [ ] **A1** 在**详情页顶栏的空白处**（标题和右侧图标之间）点一下
  - ✅ 什么都不发生
  - ❌ 下面的列表滚了 / 点开了一本书 → `blockTouches` 没生效
- [ ] **A2** 在详情页顶栏区域**左右滑**
  - ✅ 什么都不发生
  - ❌ 底下 pager 横滑了
- [ ] **A3** 在**搜索页**顶部输入框以外的空白处点一下
  - ✅ 什么都不发生
  - ❌ 穿透到下面的列表
- [ ] **A4** 二级页压着时，用横滑手势划底部 tab 所在的区域
  - ✅ 划不动
  - ⚠️ **2026-09-18 起这一条已不是有效判据**：tab 层永远 `userScrollEnabled = false`，
    划不动不再能证明 `blockTouches` 生效。要看穿不穿，只信 A1 / A3 那两条**点击**用例
- [ ] **A5** ~~回到 tab 层，横滑正文区域 → 能划动~~
  ⚠️ **已作废**（2026-09-18）：横滑正文区域现在切的是**页面内**的 tab，
  不再是底部大 tab。见 [`inner-tab-swipe.md`](inner-tab-swipe.md)

## B. tab 切换

- [ ] **B1** 底栏**相邻**切换（首页↔书架、书架↔下载）：有横扫动画
- [ ] **B2** 底栏**跨页**切换（首页↔设置，距离 3）：有横扫动画，不是硬切
- [ ] **B3** ~~手指在正文区域**左右拖动**：内容跟手~~ ⚠️ **已作废**（2026-09-18）：
  正文横滑现在只切页面内的 tab，底部大 tab 滑不动。见 [`inner-tab-swipe.md`](inner-tab-swipe.md)
- [ ] **B4** ~~松手后吸附到正确的一页~~ ⚠️ 同上作废
- [ ] **B5** 非首页 tab 按返回 → **滑回首页**
- [ ] **B6** 首页按返回 → 弹「再返回一次退出」；2 秒内再按 → 退出
- [ ] **B7** 首页「更多」→ 切到分类并选中那个分类
  - 这条依赖 `pendingCateId` 在分类页**首次组合**时被消费，改成 pager 后时机变了

## C. 滚动位置保活

- [ ] **C1** 首页推荐往下滚 → 切底栏到设置 → 切回首页 → **位置还在**
- [ ] **C2** 分类翻到第 5 页 → 排行 → 切回分类 → **位置还在**
- [ ] **C3** 推荐往下滚 → 切分类 → 切回推荐 → **位置还在**
  （这条曾经必丢，原因见改动文档 2.4：提前返回吃掉了 `rememberSaveable`）
- [ ] **C4** 书架收藏翻到中段 → 切「浏览记录」→ 切回收藏 → **位置还在**
- [ ] **C5** 书架收藏翻到中段 → 切底栏「设置」→ 切回书架 → **位置还在**
- [ ] **C6** 书架**换收藏分组** → **必须回到顶部**（这是刻意保留的行为，不能被改掉）
- [ ] **C7** 换一次分组再换回来，滚动位置是新的（不会恢复上一个分组的旧位置）

## D. 二级页不透明底 ← 容易漏

- [ ] **D1** 进详情页，在**数据还没回来的空档**看有没有透出下面的列表
- [ ] **D2** 进搜索页，同样看加载空档
- [ ] **D3** 进设置二级页，同样
- [ ] **D4** 阅读器**全屏纯黑**，顶部状态栏区域不该出现主题色的条

## E. 底栏

- [ ] **E1** 进任意二级页 → 底栏消失
- [ ] **E2** 底栏消失时二级页内容**不跳**（底栏留在 Scaffold 里、靠测量高度给内边距）
- [ ] **E3** 返回后底栏回来，高度/位置正常

## F. 影子路由

- [ ] **F1** 详情页点那行下载状态 → 进下载页
- [ ] **F2** 从那里按返回 → **回到详情页**，不是退回 tab 层
- [ ] **F3** 在下载页进多选模式，返回详情再进来 → 多选态还在
  （两处共用同一个 `DownloadsViewModel` 是有意为之，不是 bug）

## G. 设置

- [ ] **G1** 设置 → 点进任一个二级页 → **不崩溃**
  （原来靠 `getBackStackEntry("settings")` 复用 VM，settings 不再是路由后
   那种写法会直接抛 `IllegalArgumentException`）
- [ ] **G2** 设置 → 二级页 → 返回 → 再进另一个二级页 → 不重复探测线路

## H. 冷启动

- [ ] **H1** 清日志后冷启动，logcat 里 `tag=Http` **只有一条 `act=home`**
  - 常驻组合不应引入任何额外请求（`ShelfViewModel` / `DownloadsViewModel`
    都没有 `init` 块）
  - ❌ 出现 `act=albums` 或 `act=rank` → 内部 tab 的 `visited` 门禁失效，
    `BrowseViewModel` / `RankingViewModel` 被提前创建了

## I. ⚠️ 已知未解决：点底栏切 tab 掉帧

**这一组不是验收项，是待定位问题的复现步骤。**

- [ ] **I1** 什么都不做，让 App 放着 10 秒，然后：

  ```bash
  adb shell dumpsys gfxinfo com.wnacgreader.app reset
  # 静置 10 秒
  adb shell dumpsys gfxinfo com.wnacgreader.app | head -7
  ```

  看 `Total frames rendered`：
  - 几十 → 空闲是静的，问题只在切 tab 时
  - **几百上千 → 有东西在不停重绘** ← 这才是要抓的

- [ ] **I2** 反复切 tab 后看 `Number High input latency` 那一行。上次实测
  **1074 / 1676 ≈ 64%**，是「UI 线程长时间忙」的直接证据

---

## 出问题时往哪看

| 现象 | 大概位置 |
|---|---|
| A 组：点顶栏空白处点开了书 | `ui/nav/PageChrome.kt` 的 `blockTouches()`；或 `Routes.SHELL` 的空壳里被加了 `pointerInput` |
| A5：tab 层划不动 | ⚠️ 该用例已作废（见 `inner-tab-swipe.md`）。触摸穿透只信 A1 / A3 |
| D 组：二级页透出列表 | 那个 destination 没挂 `Modifier.pageChrome()` |
| C 组：位置丢 | 对应页面里滚动 state 是不是**在某个提前返回之后**声明的 |
| H1：启动多请求 | `HomeScreen` / `ShelfScreen` 内部 pager 的 `visited` 门禁 |
| F2：返回没回详情 | `DetailScreen.onOpenDownloads` 应该 `navigate(Routes.DOWNLOADS_PAGE)` |
| G1：进设置二级页崩溃 | `SettingsViewModel` 是不是在 `AppNavHost` 这一层建的 |
