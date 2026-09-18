# 02 · Compose 基础

> Jetpack Compose 是 Android 现在的 UI 写法：**用 Kotlin 代码描述界面**，
> 而不是写 XML 布局文件。

## 一、和传统写法（XML）的根本区别

### 传统写法：命令式

你拿到一个 XML 里定义的 `TextView` 对象，然后**命令**它改变：

```kotlin
// 传统 View 系统（本项目不用）
val textView = findViewById<TextView>(R.id.title)
textView.text = "新标题"     // 手动改
textView.visibility = View.GONE
```

状态和界面是**两份东西**，你得手动保证它们一致。改漏一处，界面就不对。

### Compose：声明式

你只描述**「在这个状态下，界面长什么样」**：

```kotlin
@Composable
fun Title(state: HomeUiState) {
    Text(text = state.title)      // 描述，不是命令
}
```

状态变了，Compose 自己重新执行这个函数、算出新的界面。**你不需要手动改任何控件。**

| | 传统 View | Compose |
|---|---|---|
| 界面定义 | XML 文件 | Kotlin 函数 |
| 更新方式 | 手动 `setText` / `setVisibility` | 改状态，框架自动重画 |
| 逻辑复用 | 继承 / 工具类 | **把函数组合起来** |
| 预览 | 布局编辑器 | `@Preview` 注解 |

---

## 二、`@Composable` 是什么

```kotlin
@Composable
fun AlbumCard(album: AlbumBrief, onClick: () -> Unit) {
    Column {
        AsyncImage(model = album.cover, contentDescription = null)
        Text(text = album.title)
    }
}
```

加了 `@Composable` 注解的函数叫**可组合函数**，规则：

1. **只能在另一个 `@Composable` 里调用** —— 普通函数里调不了
2. 名字用**大写开头**（因为它在概念上像「一个组件」）
3. **不应该有返回值**（它描述界面，不产生数据）—— 少数例外是返回布局测量结果
4. **尽量没有副作用** —— 不要在函数体里发网络请求、写文件
5. **可能被执行很多次** —— 见下面的「重组」

### 函数就是组件

Compose 里没有「自定义控件」这种概念，**写个函数就是**。所以「抽组件」变成了
「抽函数」，非常轻量：

```kotlin
// 本项目 ui/common/StateViews.kt 就是这么来的
@Composable
fun LoadingBox(modifier: Modifier = Modifier) { ... }

@Composable
fun ErrorBox(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) { ... }
```

三个页面都用同一套加载/错误/空状态，因为它们是三个函数，直接用就行。

---

## 三、重组（Recomposition）★

这是 Compose 最核心、也最容易踩坑的概念。

### 它是什么

**当状态改变时，Compose 会重新执行受影响的那部分可组合函数。**

```kotlin
@Composable
fun Counter() {
    var count by remember { mutableStateOf(0) }
    Column {
        Text("点了 $count 次")          // count 变了 → 这段重新执行
        Button(onClick = { count++ }) { Text("+1") }
    }
}
```

点按钮 → `count` 变 → Compose 发现 `Text` 用到了 `count` → 只重新执行 `Text` 那部分。
**不是整个界面推倒重来。**

### 由此推出的两个重要事实 ★

**事实 1：可组合函数会被执行很多次，不要放副作用**

```kotlin
@Composable
fun Bad() {
    // ❌ 每次重组都会发一次请求
    api.loadSomething()
    Text("...")
}
```

正确做法是放进 `LaunchedEffect`（见下）。

**事实 2：函数里的普通局部变量，重组时会丢**

```kotlin
@Composable
fun Bad() {
    var count = 0          // ❌ 每次重组都重置成 0
    Button(onClick = { count++ }) { ... }
}
```

要跨重组保留，必须用 `remember`。

### 为什么有时「重组了但界面没变」

如果函数的**所有参数都没变**，Compose 会跳过它（这叫「跳过」优化）。
所以自定义组件时，参数用 `data class` 定义能让比较更准确。

---

## 四、状态与 `remember`

### 状态是什么

**状态 = 会随时间变化、且变化后应该引起界面更新的数据。**

```kotlin
val count = mutableStateOf(0)     // 创建
count.value = 1                   // 改（这会触发用到它的地方重组）
val current = count.value         // 读
```

`mutableStateOf` 返回的对象是**可观察的** —— Compose 会记录「谁读了它」，
它一变就重新执行那些地方。

### `by` 委托写法

`.value` 写起来太啰嗦，Kotlin 的委托让它可以省掉：

```kotlin
var count by remember { mutableStateOf(0) }
count = 1        // 相当于 count.value = 1
```

需要 `import androidx.compose.runtime.getValue` 和 `setValue`。

### `remember` —— 跨重组保存

```kotlin
// ❌ 重组后又是 0
var count = 0

// ✅ 第一次组合时创建，之后重组都拿到同一个
var count by remember { mutableStateOf(0) }
```

`remember` 的语义是：**记住第一次组合时算出来的值，之后重组直接复用**。

### ⚠️ `remember` 只能缓存「状态」，不能缓存「派生值」★

上面那句话有个后果：**如果算出来的值依赖参数，参数变了它也**不**会重算。**

```kotlin
// ❌ 从 tree 算出来的派生结果被缓存了
var activeTopId by remember {
    mutableIntStateOf(tree.firstOrNull { it.owns(selectedId) }?.id ?: -1)
}
```

`tree` 是网络来的，第一次组合时还是空的 → 算出 `-1`。
等数据到了，**重组确实发生了，但 `remember` 只会在缓存里返回 `-1`**，
不重算 —— 界面永久空白。

判据很简单：

| 缓存的东西 | 该不该 `remember` |
|---|---|
| 用户点过什么、弹层开没开（**输入**） | ✅ 该。初值就该是「还没有」 |
| 从参数推导出来的结果（**输出**） | ❌ 不该。直接算，或用 `derivedStateOf` |

**本项目的坑**（`ui/browse/CategoryPickerSheet.kt`）：分类树是异步来的，
弹层可能在它到达之前就打开 —— 正常网速下窗口很小，**限速时窗口大开**。

改法是**存「用户点过哪个」，把结果变成每次重组都重算的普通表达式**：

```kotlin
var browsedTopId by remember { mutableStateOf<Int?>(null) }   // 输入
val activeTop = tree.firstOrNull { it.id == browsedTopId }    // 输出：每次重组都算
    ?: tree.firstOrNull { it.owns(selectedCateId) }
    ?: tree.firstOrNull()
```

⚠️ **注意不是「加 key」**。`remember(tree) { … }` 也能修好这个 bug，
但树一刷新就会把用户的浏览位置重置掉。**存「输入」比给「输出」挑 key 更稳**。

代价是派生值每次重组都重算。够便宜就直接算；真的贵才上 `derivedStateOf`
（它自己会做相等性比对，值没变就不触发下游重组）。

### `remember` 和 `rememberSaveable` 的区别 ★

| | 活多久 |
|---|---|
| `remember` | 只要这个可组合还在，就一直记着。**但 Activity 被销毁重建就没了** |
| `rememberSaveable` | 额外把值存进系统状态，**屏幕旋转、进程被回收后重建都能恢复** |

什么时候用哪个：

- 纯 UI 临时状态（比如「弹层现在开着吗」）→ `remember` 也行，但 `rememberSaveable` 更稳
- 用户能看到的状态（输入的搜索词、当前 tab）→ **用 `rememberSaveable`**，
  否则转屏就丢

⚠️ **本项目的坑**：`rememberSaveable` 底层是把值塞进 Android 的 `Bundle`，
所以**只支持能放进 Bundle 的类型**（基本类型、String、Parcelable、Serializable 等）。

```kotlin
// ❌ 可空的 Int 能不能存？不确定，别赌
var expanded by rememberSaveable { mutableStateOf<Int?>(null) }

// ✅ 用一个不可能出现的值当「没有」的哨兵
var expandedId by rememberSaveable { mutableIntStateOf(-1) }
```

同理，`enum` 虽然是 `Serializable`，能不用它就不用它 —— 存**序号**或**名字**更稳：

```kotlin
// 通用做法：存序号，读的时候再还原
var tabIndex by rememberSaveable { mutableIntStateOf(0) }
val tab = HomeTab.entries[tabIndex]
```

> ⚠️ 本项目 `ui/home/HomeScreen.kt` **已经不是这么写的了**（2026-09-18 起）：
> 页内 tab 的当前页由 `rememberTabPager(...)` 统一管，而 `PagerState` 本身就是
> `rememberSaveable` 的，页面里不再另存一份序号。上面这段只作为写法示例。

### `mutableIntStateOf` / `mutableFloatStateOf`

`mutableStateOf(0)` 会把 `Int` 装箱成 `Integer` 对象。对于频繁变化的数值，
Compose 提供了专用版本，避免装箱开销：

```kotlin
var count by remember { mutableIntStateOf(0) }      // 比 mutableStateOf(0) 好
var scale by remember { mutableFloatStateOf(1f) }
```

---

## 五、`LaunchedEffect` —— 在有副作用时

### 它解决什么

「界面出现时需要去做一件事（发请求、开定时器）」，但**不能直接写在函数体里**
（重组会重复执行）。

```kotlin
@Composable
fun ReaderScreen(viewModel: ReaderViewModel) {
    // key 不变就不会重跑；key 变了会取消上一次、重新启动
    LaunchedEffect(viewModel) {
        viewModel.load()      // 挂起函数可以在这里调
    }
}
```

### `key` 的语义非常重要 ★

```kotlin
LaunchedEffect(pageIndex) { ... }   // pageIndex 每次变都重跑
LaunchedEffect(Unit) { ... }        // 只跑一次（这个可组合首次进组合时）
```

它做的事是：**key 变了 → 取消上一个协程 → 用新 key 重新启动一个**。
所以它天然适合「参数变了就重新加载」这种场景。

本项目的一个例子（`ui/reader/ZoomablePage.kt` 的调用方）：

```kotlin
// 翻页时把「当前页被放大了」这个标记复位
LaunchedEffect(pageIndex) { zoomed = false }
```

### 别用 `LaunchedEffect` 做「派生状态」

如果只是「根据 A 算出 B」，不要用 `LaunchedEffect`，直接在组合里算：

```kotlin
// ❌ 绕了一圈
var b by remember { mutableStateOf("") }
LaunchedEffect(a) { b = a.uppercase() }

// ✅ 直接算
val b = a.uppercase()
```

---

## 六、状态提升（State Hoisting）

### 问题

组件自己管状态，外面就用不了、也改不了：

```kotlin
@Composable
fun BadSearchBar() {
    var text by remember { mutableStateOf("") }   // 外面拿不到这个 text
    TextField(value = text, onValueChange = { text = it })
}
```

### 解法：把状态提到调用方

**状态往下传，事件往上传。**

```kotlin
@Composable
fun SearchBar(
    value: String,               // ← 状态传进来
    onValueChange: (String) -> Unit,  // → 事件传出去
) {
    TextField(value = value, onValueChange = onValueChange)
}

// 调用方持有状态
@Composable
fun Screen() {
    var keyword by rememberSaveable { mutableStateOf("") }
    SearchBar(value = keyword, onValueChange = { keyword = it })
}
```

好处：组件变成**无状态**的，可以随便复用、好测试、能被预览。

**判断标准**：如果一个可组合里用了 `remember`，问问自己「外面需要知道/改变它吗」，
需要就提升出去。

### 命名惯例

- 状态参数：`value`、`checked`、`expanded`
- 事件参数：`onValueChange`、`onClick`、`onDismiss`
- 默认值：可选参数给默认值，方便调用

---

## 七、`derivedStateOf` —— 从别的状态算出来的状态

有时候你想「基于 A 计算出 B，但只在 B 真的变了才重组」：

```kotlin
// 本项目 ui/common/AlbumGrid.kt
val shouldLoadMore by remember {
    derivedStateOf {
        val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index
            ?: return@derivedStateOf false
        last >= gridState.layoutInfo.totalItemsCount - columns * 2
    }
}
```

为什么不能直接写 `val shouldLoadMore = gridState.layoutInfo...`？

因为 `layoutInfo` **每滚一像素都会变**，直接读会导致每一帧都重组。
`derivedStateOf` 会缓存计算结果，**只有当布尔值从 false 变 true 时才通知**。

> 简单规则：**如果计算结果是个高频变化的源 → 低频率的结果，用 `derivedStateOf`。**

---

## 八、给可组合函数传样式：`Modifier`

Compose 里没有 `style` 属性，改用 `Modifier` —— 一条**链式调用**：

```kotlin
Text(
    text = "标题",
    modifier = Modifier
        .fillMaxWidth()          // 占满宽度
        .padding(16.dp)          // 内边距
        .background(Color.White) // 背景
)
```

### 三条重要规则

**1. 顺序有意义** —— 修饰符是从左到右依次应用的：

```kotlin
Modifier.padding(16.dp).background(Color.Red)  // 先留白，再画红底 → 红底不含留白
Modifier.background(Color.Red).padding(16.dp)  // 先画红底，再留白 → 红底含留白
```

**2. 可组合函数应该接受一个 `modifier` 参数，并传给它的根节点**

```kotlin
@Composable
fun AlbumCard(
    album: AlbumBrief,
    modifier: Modifier = Modifier,   // 惯例：叫 modifier，默认 Modifier（空）
) {
    Column(modifier = modifier) {    // 传给根布局，让调用方决定它怎么被摆放
        ...
    }
}
```

这样调用方才能 `AlbumCard(album, modifier = Modifier.weight(1f))`。
**本项目所有自定义组件的最后一个参数都是它。**

**3. 单位用 `dp`（密度无关像素）**

```kotlin
16.dp      // 在 1x 屏上是 16 物理像素，3x 屏上是 48 像素 —— 视觉大小一致
16.sp      // 字号专用，会跟随用户在系统里设置的字体大小缩放
```

---

## 九、本项目的第一个例子

`MainActivity.kt` 是整个界面的入口：

```kotlin
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {                    // ← 从这里开始，后面全是 Compose
            WnacgReaderTheme {
                AppNavHost(container)
            }
        }
    }
}
```

`setContent { }` 是 Compose 和传统 Android 的**交界点** ——
括号里就是整个界面。

---

## 十、本项目里的位置

| 文件 | 看什么 |
|---|---|
| `MainActivity.kt` | `setContent` 的入口 |
| `ui/common/StateViews.kt` | 最简单的可组合函数（三态组件） |
| `ui/common/AlbumGrid.kt` | `derivedStateOf`、`Modifier` 链、`rememberSaveable` |
| `ui/home/HomeScreen.kt` | 状态提升、`rememberSaveable` 存序号 |
| `ui/reader/ZoomablePage.kt` | `LaunchedEffect` 复位状态 |

## 延伸

- [Compose 思维模型](https://developer.android.com/develop/ui/compose/mental-model)
- [状态与重组](https://developer.android.com/develop/ui/compose/state)
