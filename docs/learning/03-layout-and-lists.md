# 03 · 布局与列表

> Compose 里没有 XML 布局，界面结构就是**布局函数的嵌套**。

## 一、三个基础布局

### `Column` —— 竖着排

```kotlin
Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text("第一行")
    Text("第二行")
    Text("第三行")
}
```

### `Row` —— 横着排

```kotlin
Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Text("左")
    Text("中")
    Text("右")
}
```

### `Box` —— 叠放（后画的盖住先画的）

```kotlin
Box {
    Text("底层")
    Text("压在上面", modifier = Modifier.align(Alignment.BottomEnd))
}
```

### `Arrangement` 和 `Alignment` 的区别

新手容易混：

| | 作用在 | 例子 |
|---|---|---|
| `Arrangement` | **子项之间**怎么分布（主轴） | `spacedBy(8.dp)` 等距排列 |
| `Alignment` | **整体**在容器里的位置（交叉轴） | `Alignment.CenterHorizontally` |

```kotlin
Column(
    verticalArrangement = Arrangement.spacedBy(8.dp),  // 主轴（竖）：子项间距
    horizontalAlignment = Alignment.CenterHorizontally // 交叉轴（横）：整体居中
) { ... }
```

`Row` 里反过来：`horizontalArrangement` 是主轴，`verticalAlignment` 是交叉轴。

---

## 二、`Modifier.weight()` —— 按比例分配剩余空间 ★

`weight` 只能在 `Row` / `Column` 内部用，意思是**按权重瓜分剩余空间**。

### 用途一：平分

```kotlin
Row {
    AlbumCard(album1, modifier = Modifier.weight(1f))   // 各占 1/3
    AlbumCard(album2, modifier = Modifier.weight(1f))
    AlbumCard(album3, modifier = Modifier.weight(1f))
}
```

这是本项目 `RecommendPane` 里做 3 列网格的方式：

```kotlin
// 本项目 ui/home/RecommendPane.kt
repeat(COLUMNS) { column ->
    val album = section.items.getOrNull(row * COLUMNS + column)
    if (album != null) {
        AlbumCard(..., modifier = Modifier.weight(1f))
    } else {
        // 数量不足时补占位，保持列宽一致，免得最后一行被拉变形
        Spacer(Modifier.weight(1f))
    }
}
```

> ⚠️ 那个 `Spacer` 不是可有可无的。假设一行 3 个位置只有 2 张卡，
> 不补占位的话两张卡会各占 1/2 宽度，被拉宽得跟上一行对不齐。

### 用途二：把某个子项撑满剩余空间

```kotlin
Row {
    Text("左边固定宽度")
    Spacer(Modifier.weight(1f))     // 撑开，把右边的推到最右
    Text("贴右边")
}
```

或等价地：

```kotlin
Row {
    Text("标题", modifier = Modifier.weight(1f))   // 标题占满，后面的自然贴右
    TextButton(onClick = {}) { Text("更多") }
}
```

---

## 三、尺寸控制

### 常用修饰符

```kotlin
Modifier.fillMaxWidth()      // 宽度占满可用空间
Modifier.fillMaxSize()       // 宽高都占满
Modifier.fillMaxHeight(0.5f) // 高度占一半
Modifier.width(118.dp)       // 固定宽度
Modifier.size(18.dp)         // 宽高都固定
Modifier.heightIn(max = 460.dp)   // 限制最大高度
Modifier.aspectRatio(0.72f)  // 宽高比 = 宽/高，0.72 是竖版封面
```

### `aspectRatio` 怎么算

`aspectRatio = 宽 / 高`：

- `0.72f` → 宽度是高度的 0.72 倍 → **竖版**（书本封面）
- `1f` → 正方形
- `1.5f` → 横版

本项目用它给图片占位，避免加载完布局跳动：

```kotlin
// 本项目 ui/common/AlbumGrid.kt
Surface(
    modifier = Modifier.fillMaxWidth().aspectRatio(COVER_ASPECT),  // 0.72f
) {
    AsyncImage(...)
}
```

### `BoxWithConstraints` —— 需要知道实际尺寸时

一般布局里拿不到「我现在有多宽」。`BoxWithConstraints` 可以在内容里读到：

```kotlin
// 本项目 ui/reader/ZoomablePage.kt
BoxWithConstraints(modifier = modifier.aspectRatio(aspect)) {
    val density = LocalDensity.current
    val containerWidth = with(density) { maxWidth.toPx() }   // 转成像素
    val containerHeight = with(density) { maxHeight.toPx() }
    ...
}
```

注意 `maxWidth` / `maxHeight` 是 `Dp` 类型，要和像素打交道时得用 `LocalDensity` 换算。

---

## 四、滚动容器 ★

### 两个基础滚动容器

```kotlin
Column(Modifier.verticalScroll(rememberScrollState())) {
    // 内容比屏幕高时，可以整体上下滚
}
```

**`Modifier.verticalScroll` 的语义是**：先按 Column/Row 的规则把**所有子项**都布局出来
（不管可不可见），然后整体加一个滚动能力。

### Lazy 系列 —— 只构建可见项

```kotlin
LazyColumn {
    items(albums, key = { it.id }) { album ->
        AlbumCard(album)
    }
}
```

| | `Column` + `verticalScroll` | `LazyColumn` |
|---|---|---|
| 构建多少子项 | **全部** | **只构建可见的** |
| 适合 | 十几项以内的固定内容 | 长列表、无限列表 |
| 子项数量已知 | — | `items(list)` / `item {}` |
| 能不能无限 | 不能 | 能 |

**本项目阅读器必须用 `LazyColumn`** —— 有一本 495 页的样本，
用 `Column` 会把 495 张图全部构建出来，直接 OOM。

Lazy 家族的成员：

- `LazyColumn` —— 竖向列表
- `LazyRow` —— 横向列表
- `LazyVerticalGrid` —— 网格
- `HorizontalPager` —— 分页滑动（阅读器的左右翻页）

### `key` 和 `contentType` 为什么重要

```kotlin
items(
    items = pages,
    key = { it.index },          // 每一项的唯一标识
    contentType = { "page" },    // 这一类的项可以复用同一个结构
) { page -> ... }
```

- **`key`**：告诉 Compose「这一项是谁」。列表增删时它能准确知道哪个是新来的、
  哪个是移动过的，从而复用已有的状态而不是全部重建。
  **不写 key 的话，插一条会导致后面所有项的状态错位。**
- **`contentType`**：同类型的项可以复用 View 结构。项目里如果列表是混合的
  （比如有标题有内容），标上它能让复用更准确。

### `HorizontalPager`

```kotlin
val pagerState = rememberPagerState(
    initialPage = 0,
    pageCount = { pages.size },     // 注意是 lambda，页数可以动态变
)

HorizontalPager(
    state = pagerState,
    beyondViewportPageCount = 1,    // 左右各提前组合 1 页
) { index ->
    val page = pages[index]
    ZoomablePage(page)
}

// 当前页
pagerState.currentPage
```

### ★ 横滑 pager 套横向列表：手势归谁

横向可滚的东西叠在一起就会抢手势，**默认规则是「从里往外让」**：

1. 手指按下 → 最里层那个 `scrollable` 先拿到事件（`Main` 通道从叶子往根走）。
2. 它先滚，**滚到头之后用剩的位移再往上传**给外层 —— 这就是嵌套滚动。
3. 外面那层 pager 于是接着滑。表现就是「横向列表滚到最后一条，整个页面翻走了」。

所以「谁是可滑的那一层」是一个**必须显式选**的设计决定，靠 `userScrollEnabled` 表达：

```kotlin
// 外层（底部大 tab）：只保留程序化切换的动画，不接手势
HorizontalPager(state = outer, userScrollEnabled = false, ...)
    // 内层（页内 tab）：横滑归它
    HorizontalPager(state = inner, userScrollEnabled = true, ...)
```

**反过来配就是经典 bug**：两层都开，谁在里面谁赢，外层永远划不动；
两层都关，横向手势全丢，只剩点击。

### ★ 也可以只让**某一块区域**不把手势交出去

有时候不想要「滚到头就翻页」——比如一排分组胶囊，用户在上面横滑的意图
**只可能是滚胶囊**，不该顺带翻页。这时候在那块区域挂一个
`NestedScrollConnection`，把 `onPostScroll` 里剩下的横向位移吃掉：

```kotlin
override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) =
    Offset(available.x, 0f)      // 横向独吞，纵向放过
```

⚠️ **光堵这一条不够**。横向位移有两个来源：

| 手指落在哪 | 走哪条路 | 光靠 nestedScroll 能挡住吗 |
|---|---|---|
| 可滚子节点上（胶囊、列表） | 子级滚完 → 嵌套滚动往上派发 | ✅ |
| 这一层里没有可滚子节点的地方（内边距、行尾按钮） | 压根不派发嵌套滚动，直接到外层 pager | ❌ 得再挂 `pointerInput` 消费 |

所以完整的做法是**两条一起堵**（本项目是 `Modifier.isolateHorizontalScroll()`，
在 `ui/common/GestureIsolation.kt`）。

反过来注意：只挂 `pointerInput` 也不行 —— 它拦不住**松手之后的惯性**
（fling 不走指针事件，只走嵌套滚动的 `SideEffect` 派发）。

---

## 五、★ 嵌套滚动容器的崩溃陷阱

**这是本项目踩了两次的坑，一定要记住。**

### 现象

```kotlin
Column {
    Text("标题")
    LazyColumn {          // ⚠️ 崩
        items(...) { ... }
    }
}
```

运行时报错（大意）：

```
Vertically scrollable component was measured with an infinity maximum height constraints
```

### 为什么会崩

- `Column` 布局子项时，会给子项一个**高度约束**告诉它「最多能有多高」
- `Column` 自己不知道能有多高时（比如它自己在一个可滚动容器里），
  它会告诉子项：**「你随便多高都行」**（无限大约束）
- 但 `LazyColumn` 需要知道自己的高度才能决定「显示几项、什么时候触发加载更多」
- **无限高 → 它算不出来 → 直接抛异常**

### 三种解法

**解法 1：给 LazyColumn 一个确定的高度（用 `weight`）**

```kotlin
Column(Modifier.fillMaxSize()) {
    Text("标题")
    LazyColumn(Modifier.weight(1f)) {   // ← 占满剩余空间，高度就确定了
        items(...) { ... }
    }
}
```

**解法 2：整页换成一个 `LazyColumn`，把标题也变成一项**

```kotlin
LazyColumn {
    item { Text("标题") }               // 标题作为列表的一项
    items(albums) { AlbumCard(it) }
    item { LoadMoreRow() }
}
```

**解法 3：项数很少时，干脆别用 Lazy——手搭**

本项目首页的每组只有 6 个，就用的是这种：

```kotlin
// 本项目 ui/home/RecommendPane.kt
Column {
    repeat(ROWS) { row ->
        Row {
            repeat(COLUMNS) { ... }
        }
    }
}
```

**怎么选**：

| 情况 | 选 |
|---|---|
| 项数少（< 20）且固定 | 解法 3，手搭 `Column`/`Row` |
| 内容混排、整页可滚 | 解法 2，整页一个 `LazyColumn` |
| 上面有固定内容、下面是长列表 | 解法 1，`weight(1f)` |

> 另一条相关的规则：**两个同方向的滚动容器不要嵌套**。
> `LazyColumn` 里再放一个 `LazyColumn`（同方向）同样会出问题。
> 不同方向可以（`LazyColumn` 里放 `LazyRow` 是常见做法）。

### ★ 反过来：在 `LazyColumn` 的 item 里「占满一屏」

有时候你需要**一屏高**的静态内容（加载中 / 空 / 错误提示），
而它恰好在 `LazyColumn` 的一个 item 里：

```kotlin
// ✗ 崩。LazyColumn 给 item 的高度约束是无限的，`fillMaxSize` 撑到无穷大
LazyColumn {
    item { Box(Modifier.fillMaxSize()) { EmptyView() } }
}

// ✓ LazyItemScope 提供了一个专门干这个的
LazyColumn {
    item { Box(Modifier.fillParentMaxSize()) { EmptyView() } }
}
```

> ⚠️ `fillParentMaxSize()` **不是普通 Modifier** —— 它是 `LazyItemScope` 的成员，
> 只在 `item { }` 的接收者作用域里可见。所以**不能 `import` 它**，
> 写了 `import androidx.compose.foundation.layout.fillParentMaxSize` 会报找不到。

### ★ 「下拉刷新」要求内容是**可滚动**的

`PullToRefreshBox` 是靠 **nested scroll** 收手势的：它挂一个父级
`NestedScrollConnection`，接子级滚动时没消费掉的量。

所以如果内容是**静态 `Box`**（没有滚动来源），**一个事件都不会派发上来，下拉完全没反应**。
上面那个 `fillParentMaxSize` 的写法正好一举两得 —— `LazyColumn` 自带 `scrollable`：

```kotlin
@Composable
fun PullableState(content: @Composable () -> Unit) {
    LazyColumn(Modifier.fillMaxSize()) {
        item { Box(Modifier.fillParentMaxSize()) { content() } }
    }
}
```

> 💡 **这个坑值得记住**：加载失败的时候恰恰是用户最想下拉重试的时候。
> 一开始只给「有内容」的分支包了下拉刷新，结果接口一挂、整页变成错误态，下拉直接失效 ——
> 功能在最需要它的时候消失了。

---

## 六、滚动状态

```kotlin
val listState = rememberLazyListState()

LazyColumn(state = listState) { ... }

// 读当前状态
listState.firstVisibleItemIndex     // 第一个可见项的序号
listState.layoutInfo.visibleItemsInfo   // 可见项的信息

// 滚动到某处
LaunchedEffect(Unit) { listState.scrollToItem(10) }
```

`rememberLazyListState(initialFirstVisibleItemIndex = 42)` 可以指定初始位置 ——
本项目阅读器模式切换时靠它保持位置。

> ⚠️ `initialFirstVisibleItemIndex` **只在首次组合时生效**。本项目两种阅读模式在
> `when` 的不同分支里，切换模式时会被销毁重建，所以「首次」正好等于「刚切过来」。

### ★★ 但它和「异步加载」放在一起就会打架

这是本项目花了不少时间才定位的一个坑。

**场景**：阅读器要「恢复上次读到第几页」。这个页索引是**异步**读出来的
（从数据库查），而 `ReaderContent` 原本的进入条件只是「页列表非空」：

```kotlin
when {
    state.pages.isEmpty() && state.loading -> LoadingBox()
    else -> ReaderContent(...)      // ← 数据一到就进来了
}
```

问题在于状态是**分两次**到达的：

```
t0  页列表到了          → ReaderContent 首次组合，initialFirstVisibleItemIndex = 0（还没恢复值）
t1  进度也从库里读到了   → 但「首次组合」早就过去了，初值参数再也不生效
```

结果：每次都从第 0 页开始，恢复功能形同虚设。

**解法：加一个「都准备好了吗」的门禁。**

```kotlin
data class ReaderUiState(
    val pages: List<ReaderPage> = emptyList(),
    /**
     * 页列表与进度**双双就绪**后才为 true。
     * ReaderContent 只允许在这之后首次组合。
     */
    val ready: Boolean = false,
    ...
)
```

```kotlin
fun load() {
    ...
    // 顺序要紧：pageIndex 先落，state 后落。两者在同一个 continuation 里同步写，
    // Compose 只会看到最终快照，ReaderContent 首次组合时 initialIndex 已经是恢复值。
    _pageIndex.value = restored
    _state.update { it.copy(pages = pages, ready = true) }
}
```

```kotlin
when {
    !state.ready && state.error == null -> LoadingBox()   // ← 门禁
    state.error != null -> ErrorBox(...)
    else -> ReaderContent(...)
}
```

### ★ 顺带一个不一致：`LazyListState` 不纠正越界初值

```kotlin
// VerticalReader
rememberLazyListState(initialFirstVisibleItemIndex = initialIndex)          // ❌ 越界 → 空白
// HorizontalReader
rememberPagerState(initialPage = initialIndex.coerceIn(0, size - 1))       // ✅ 自己夹紧了
```

`PagerState` 会把越界值夹到合法范围，**`LazyListState` 不会** ——
传一个大于 `lastIndex` 的索引会得到一片空白。

恢复的进度对应的是**旧版本**的页数（作品被重新上传过、页数变少）时就会撞上。
两边都要自己 `coerceIn`：

```kotlin
val listState = rememberLazyListState(
    initialFirstVisibleItemIndex = initialIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0)),
)
```

> **通用提醒**：看起来是「同一个概念的两种实现」（列表 / 分页器），
> **边界行为未必一致**。凡是传初值的地方，自己夹紧一次最省事。

---

## 七、列表底部的「加载更多」

本项目把「滚到接近底部时触发加载」做成了网格组件的通用能力：

```kotlin
// 本项目 ui/common/AlbumGrid.kt
if (onLoadMore != null) {
    val shouldLoadMore by remember {
        derivedStateOf {
            val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index
                ?: return@derivedStateOf false
            // 距离底部还有 columns*2 项时就开始加载，用户感觉不到等待
            last >= gridState.layoutInfo.totalItemsCount - columns * 2
        }
    }
    LaunchedEffect(gridState) {
        snapshotFlow { shouldLoadMore }.collect { if (it) onLoadMore() }
    }
}
```

两个知识点：

- **`derivedStateOf`**：`layoutInfo` 每滚一像素都变，直接用会导致每帧重组。
  `derivedStateOf` 只在这一格布尔值真的翻转时才通知。
- **`snapshotFlow`**：把一个 state 变成 `Flow`，这样能用 `collect` 监听变化。
  这里用它是因为「值从 false 变 true 的瞬间」才算一次触发。

⚠️ **调用方必须保证 `onLoadMore` 幂等**（重复调用安全）。
本项目的 `AlbumsPager.loadMore()` 里就有
`if (loading || !hasMore || !loadedOnce) return` 的守卫
（`!loadedOnce` 那一项是防「首屏还没回来就触发加载更多」）。

### ⚠️ 但同一个守卫用在「换条件」上就是 bug

`loadMore` 是**追加**同条件下的下一页，重复调用没意义 —— 早退是对的。

`refresh` 是**用户换了条件**（切分类、换关键词、换榜单）。这时候早退
**等于把用户的操作丢掉**：条件变量已经改了，列表却不重拉，界面停在旧结果上。

本项目就踩过：`AlbumsPager` 两个方法原来都是 `if (_state.value.loading) return`，
于是「点分类 → 恰好上一次请求还在飞 → 直接 return」。请求被限速、首屏迟迟不返回时
最容易撞上（`loading` 长时间为 `true`，怎么点都没反应），表现是
「点了分类但列表永远不变」。

**换条件的正确做法是让旧请求作废**，不是拒绝新请求：

```kotlin
fun refresh() {
    firstPageJob?.cancel()      // 旧请求取消掉，省一次没意义的网络往返
    generation++                // 版本号自增
    _state.value = AlbumsPageState(loading = true)
    load(1, generation)         // 加载时记下版本，返回时对不上就整段丢弃
}
```

两个容易漏的点：

- `CancellationException` 要单独 catch 后**重抛**。`runCatching` 会把取消也当成失败，
  于是被取消的旧请求会写一次 `error`，把新条件的结果顶掉。
- 取消 + 版本号**两道都要**。取消是省流量，版本号才是正确性保证
  （请求可能已经返回、正排在调度队列里等着写状态）。

见 [`changes/category-picker-refresh.md`](../changes/category-picker-refresh.md) —— 那个 `AlbumsPager`
是首页 / 分类 / 搜索 / 排行**四个页面共用**的，所以这条早退影响的远不止分类页。

---

## 八、常见布局组合速查

```kotlin
// 卡片
Surface(shape = shapes.medium, color = colorScheme.surfaceContainerLow) {
    Column(Modifier.padding(14.dp)) { ... }
}

// 图标 + 文字的横排
Row(verticalAlignment = Alignment.CenterVertically) {
    Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
    Text("文字", Modifier.padding(start = 8.dp))
}

// 一行里「左边自适应 + 右边固定」
Row {
    Text("左边", Modifier.weight(1f))
    TextButton(onClick = {}) { Text("更多") }
}

// 标签流式换行（标签长度不一，自动折行）
FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    tags.forEach { FilterChip(selected = false, onClick = {}, label = { Text(it) }) }
}
```

⚠️ `FlowRow` 目前还是实验性 API，需要加注解：

```kotlin
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MyComponent() { ... }
```

---

## 九、本项目里的位置

| 文件 | 看什么 |
|---|---|
| `ui/home/RecommendPane.kt` | 手搭 2×3 网格、`weight` 平分、`Spacer` 补位 |
| `ui/common/AlbumGrid.kt` | `LazyVerticalGrid`、`derivedStateOf` + `snapshotFlow` 加载更多 |
| `ui/common/StateViews.kt` | 最基础的布局组合 |
| `ui/browse/CategoryPickerSheet.kt` | 两栏并排、**显式给定高度**避免无限约束 |
| `ui/settings/SettingsScreen.kt` | 整页一个 `LazyColumn`（解法 2） |
| `ui/reader/ReaderScreen.kt` | `LazyColumn` / `HorizontalPager`、滚动状态 |
| `ui/reader/ZoomablePage.kt` | `BoxWithConstraints` + `aspectRatio` |
| `ui/common/GestureIsolation.kt` | 让一块区域独吞横向手势（**嵌套滚动 + 指针两层一起堵**） |

## 延伸

- [Compose 布局基础](https://developer.android.com/develop/ui/compose/layouts/basics)
- [列表与网格](https://developer.android.com/develop/ui/compose/lists)
