# 06 · 协程与状态流

> 界面线程不能卡，网络请求不能等 —— 这两个约束怎么同时满足。

## 一、先理解问题：主线程不能阻塞

Android 应用启动时会有一个**主线程**（也叫 UI 线程）。它负责：

- 处理用户的点击、滑动
- 执行界面的绘制

**规则：在主线程上做耗时操作，界面就会卡住。**

```kotlin
// ❌ 在主线程同步发网络请求
val response = okHttpClient.newCall(request).execute()   // 界面冻结几百毫秒到几秒
```

而且 Android 会直接抛异常：

```
NetworkOnMainThreadException
```

### 传统解法：手动开线程 + 回调

```kotlin
// 传统写法（本项目不用）
Thread {
    val result = load()
    runOnUiThread { updateUi(result) }   // 还得切回主线程才能改界面
}.start()
```

问题：嵌套回调（回调地狱）、线程泄漏、取消困难、异常难处理。

### Kotlin 的解法：协程（Coroutine）

协程是**「可以暂停的函数」**。写出看起来是同步的代码，实际执行时不阻塞线程：

```kotlin
viewModelScope.launch {
    val result = repo.home()      // 挂起，但主线程没被卡住
    _state.value = result         // 自动回到主线程
}
```

---

## 二、`suspend` 函数

`suspend` 关键字表示「这个函数可能会挂起（暂停）」：

```kotlin
suspend fun home(): HomeData {
    return lines.withLine { base ->
        service.home(apiUrl(base, "home")).unwrap()
    }
}
```

规则：

1. **只能在协程里、或另一个 `suspend` 函数里调用**
2. 挂起时**不阻塞线程** —— 线程去干别的了，恢复时再接着跑
3. 挂起点是**可能抛异常**的地方（网络错误、超时）

### 为什么这个区分很重要

```kotlin
// ❌ 编译不过：普通函数里不能调 suspend
fun load() {
    val data = repo.home()
}

// ✅ 放进协程
fun load() {
    viewModelScope.launch {          // launch 的 lambda 是 suspend 的
        val data = repo.home()
    }
}
```

---

## 三、`CoroutineScope` 与 `launch`

### 作用域（Scope）决定「谁能取消我」

```kotlin
viewModelScope.launch { ... }        // ViewModel 销毁时自动取消
rememberCoroutineScope().launch { }  // 可组合离开时取消
lifecycleScope.launch { ... }        // Activity/Fragment 销毁时取消
```

**永远不要用 `GlobalScope`** —— 它不会被取消，请求返回时界面可能已经没了。

### `launch` vs `async`

```kotlin
// launch：不关心返回值（"发射后不管"）
viewModelScope.launch { repo.home() }

// async：要返回值，用 await() 拿
val a = async { repo.home() }
val b = async { repo.categories() }
val result = a.await() to b.await()    // 两个请求并发跑
```

本项目的并发探测就是这么写的：

```kotlin
// 本项目 data/net/LineManager.kt
private suspend fun probeAll(bases: List<String>): List<ProbeResult> = coroutineScope {
    bases.map { base -> async(Dispatchers.IO) { probe(base) } }.awaitAll()
}
```

这些线路**同时**探测，总耗时等于最慢的那条，而不是逐条相加。
（条数是「内置种子 + 服务端下发/上次记下的」去重后的数量，通常 4~10 条。）

### `coroutineScope { }` 和 `withContext(Dispatchers.IO)`

```kotlin
// coroutineScope { }：创建一个子作用域，等里面所有协程都完成后才返回
coroutineScope {
    list.map { async { ... } }.awaitAll()
}

// withContext：切换线程
withContext(Dispatchers.IO) {
    // 这里是 IO 线程池，适合阻塞式调用（文件、传统网络库）
}
```

**本项目用 `Dispatchers.IO` 的场景**：OkHttp 的 `execute()`（同步阻塞调用）、
文件读写。而 Retrofit 的 `suspend` 函数自己会处理线程，不用包。

---

## 四、`StateFlow` —— 状态的载体

### 它是什么

**一个可以持续观察其值的变化的对象。**

```kotlin
// 私有可变版本（只能内部改）
private val _state = MutableStateFlow(HomeUiState())

// 公开只读版本（外面只能看）
val state: StateFlow<HomeUiState> = _state.asStateFlow()
```

这个「`_xxx` 私有 + `xxx` 公开」的写法是 Android 的**惯例**，
用来表达「状态只由拥有者修改，外部只能观察」。

### 改值

```kotlin
_state.value = newState                     // 直接赋值
_state.update { it.copy(loading = true) }   // 基于「最新值」算新值（推荐）
```

### ★★ 但 `_state.value = _state.value.copy(...)` 是个陷阱

上面两种写法看着差不多，**差别在参数里有没有挂起调用**。

先看这个写法（本项目真的这么写过，然后阅读器永远转圈）：

```kotlin
viewModelScope.launch {
    _state.value = _state.value.copy(
        mode = settings.readerMode.first(),      // ← suspend！
        highSpeed = settings.highSpeed.first(),  // ← suspend！
    )
}
```

看起来是「读出当前状态 → 改两个字段 → 写回」。**实际不是。**

**Kotlin 的求值顺序是「先算接收者，再算参数」**，所以真实执行顺序是：

| 步骤 | 发生了什么 |
|---|---|
| ① | 求值接收者 `_state.value` —— **此刻的对象被捕获下来** |
| ② | 调用 `settings.readerMode.first()` → **挂起 ~70ms** 去读 DataStore |
| ③ | 恢复，对**第 ① 步捕获的那个旧对象**调 `copy(...)` |
| ④ | 写回 —— **把期间别人写进去的东西全盖掉了** |

这 70ms 里如果另一个协程把状态更新成了 `pages=67, ready=true`，
第 ④ 步就会把它打回 `pages=0, ready=false`。

**为什么会「有时正常有时不正常」**：取决于两边的耗时谁长。

| 场景 | 状态写入耗时 | 结果 |
|---|---|---|
| 走网络取数据 | ~500ms | 读 DataStore 那 70ms 早跑完了 → **碰巧正确** |
| 走本地缓存 | ~40ms | 比 DataStore 还快 → **覆盖发生在写入之后** → 打回原形 |

一个**一直存在**的 bug，只有在「另一条路变得足够快」时才暴露出来。

### 正确写法：`update { }`

```kotlin
viewModelScope.launch {
    _state.update { it.copy(
        mode = settings.readerMode.first(),
        highSpeed = settings.highSpeed.first(),
    ) }
}
```

`update { }` 内部是 **CAS 循环**：读最新值 → 算新值 → 尝试写入；
如果写入前值被别人改了，就重来一遍。**不可能基于陈旧值计算**。

⚠️ 注意 `update { it -> ... }` 里的 `it` **是状态对象**，
会把外层 lambda 的 `it` 遮住。像这样写会编译失败：

```kotlin
.onFailure {
    _state.update { it.copy(error = it.friendlyMessage()) }   // ❌ 两个 it 冲突
}
```

显式命名即可：

```kotlin
.onFailure { e ->
    _state.update { s -> s.copy(error = e.friendlyMessage()) }
}
```

### 自检口诀 ★

> **看一眼 `copy(` 的括号里有没有 `suspend` 函数调用。有 → 必须改成 `update`。**

本项目排查时一次性把全部 33 处 `X.value = X.value.copy(...)` 都换成了 `X.update { it.copy(...) }` ——
其中只有少数几处真的有挂起点夹在中间，但两者从代码上不好一眼区分，
统一改成本为零，还能防止以后新增字段时再踩。

---

### 观察

```kotlin
// 在协程里
viewModelScope.launch {
    viewModel.state.collect { state -> ... }   // 每次变化都会执行
}

// 在 Compose 里（推荐）
val state by viewModel.state.collectAsStateWithLifecycle()
```

---

## 五、`collectAsStateWithLifecycle` 为什么必须用它 ★

```kotlin
val state by viewModel.state.collectAsStateWithLifecycle()
```

它做的事：**把 `StateFlow` 变成 Compose 能观察的 `State`，并且在界面不可见时停止收集。**

### 和 `collectAsState()` 的区别

| | 行为 |
|---|---|
| `collectAsState()` | 只要可组合在组合里就一直收集，**哪怕 App 退到后台** |
| `collectAsStateWithLifecycle()` | App 退到后台 → 停止收集；回到前台 → 恢复 |

**为什么重要**：后台还收集意味着后台还在收数据、还在重组、还在耗电。
本项目还有更具体的例子 —— 阅读器的页索引变化会**触发一次防抖的进度落盘**
（写 Room，`PROGRESS_SAVE_DEBOUNCE_MS = 500`），**App 在后台时不该继续写**。

### `initialValue` 参数

对普通的 `Flow`（不是 `StateFlow`），必须给初始值：

```kotlin
val workMode by container.settings.workMode
    .collectAsStateWithLifecycle(initialValue = WorkMode.MOSAIC)
```

⚠️ **初始值的选择有讲究**（和 `CompositionLocal` 默认值同理）：

```kotlin
// DataStore 读出来之前会先用 initialValue，所以它要选"错的那一侧也不危险"的
val workMode by container.settings.workMode
    .collectAsStateWithLifecycle(initialValue = WorkMode.MOSAIC)    // 不是 OFF
```

---

## 六、`runCatching` —— 简洁的错误处理

```kotlin
runCatching { repo.home() }
    .onSuccess { data -> _state.value = HomeUiState(sections = data.sections) }
    .onFailure { e -> _state.value = HomeUiState(error = e.friendlyMessage()) }
```

等价于 `try/catch`，但可以直接链式接后续处理。返回 `Result<T>`。

### ⚠️ `runCatching` 有一个坑

它会捕获**所有** `Throwable`，包括 `CancellationException` ——
而协程取消正是靠抛这个异常实现的。

```kotlin
// ❌ 协程被取消时，runCatching 把 CancellationException 吃掉了，
//    外面的取消逻辑收不到信号
viewModelScope.launch {
    runCatching { longRunningTask() }
}
```

**光「吃掉信号」还不算最糟 —— 真正会出事的是它接着写了状态。**

本项目 [`AlbumsPager`](../../app/src/main/java/com/wnacgreader/app/ui/common/AlbumsPager.kt)
换条件（切分类 / 换关键词）时会 `firstPageJob?.cancel()` 掉上一次请求。
如果那个被取消的请求的 `runCatching` 把它当成普通失败，
就会写一条 `error` 到状态里 —— **把新条件刚拿到的结果顶掉**，
界面显示成「加载失败」。

所以那里显式区分：**取消不是失败，什么都不写。**

```kotlin
try {
    val data = loader(page)
    if (gen != generation) return@launch      // 迟到的旧结果，丢掉
    _state.update { ... }
} catch (e: CancellationException) {
    throw e                                   // ← 取消：重抛，不写状态
} catch (e: Exception) {
    if (gen != generation) return@launch
    _state.update { it.copy(loading = false, error = e.friendlyMessage()) }
}
```

**判断标准：外面有没有「一旦取消就不该有副作用」的要求。**
有就别用 `runCatching`（或者像这里一样换回 `try/catch` 显式重抛）。

> 本项目其余地方的 `runCatching` 包的还是「发出去就等着」的普通请求，
> 没有这个要求，仍然是方便的写法 —— 但要记住它这个行为。
> 哪天某处开始依赖取消信号，那里就得跟着换掉。
> 详见 [`changes/category-picker-refresh.md`](../changes/category-picker-refresh.md)。

---

## 七、把异常翻成人话

原始异常直接显示给用户是没用的：

```
java.net.UnknownHostException: Unable to resolve host "img5.wnacg.download"
```

本项目在 `ui/common/Errors.kt` 里集中转换：

```kotlin
fun Throwable.friendlyMessage(): String = when (this) {
    is ApiException -> when {
        isNotFound -> "作品不存在"
        code == 1 -> "参数错误"
        else -> "接口返回错误（code=$code）"
    }
    is HttpException -> when (code()) {
        404 -> "接口不存在 —— 多半是参数名写错了（搜索参数是 kw 不是 q）"
        in 500..599 -> "服务端错误（HTTP ${code()}）"
        else -> "请求被拒绝（HTTP ${code()}）"
    }
    is UnknownHostException -> "线路域名解析失败，已尝试切换线路"
    is SocketTimeoutException -> "网络超时，请检查线路"
    is IOException -> "网络不可用"
    else -> message ?: this::class.simpleName ?: "未知错误"
}
```

**为什么要集中写**：同一类错误在不同页面应该给同样的说法，
散落在各处会不一致。而且这个函数能单测。

---

## 八、`Flow` 的其他操作符

本项目用到的几个：

```kotlin
// map：转换每个值
val themeMode: Flow<ThemeMode> = context.dataStore.data.map { prefs ->
    runCatching { ThemeMode.valueOf(prefs[Keys.THEME_MODE].orEmpty()) }
        .getOrDefault(ThemeMode.SYSTEM)
}

// stateIn：把冷 Flow 变成热的 StateFlow，并给它一个初始值
val workMode: StateFlow<WorkMode> = container.settings.workMode
    .stateIn(viewModelScope, SharingStarted.Eagerly, WorkMode.MOSAIC)

// distinctUntilChanged：只在值真的变了才发射
snapshotFlow { listState.firstVisibleItemIndex }
    .distinctUntilChanged()
    .collect(onPageChanged)

// first：取第一个值然后结束（挂起函数）
val mode = settings.readerMode.first()
```

`SharingStarted` 的三种：

| 值 | 什么时候开始 |
|---|---|
| `Eagerly` | 立刻开始，不管有没有人订阅 |
| `Lazily` | 第一个订阅者出现时开始 |
| `WhileSubscribed()` | 有订阅者时活跃，全没了就停（最省资源） |

---

## 九、本项目里的位置

| 文件 | 看什么 |
|---|---|
| `data/net/LineManager.kt` | `async` + `awaitAll` 并发探测、`withContext(Dispatchers.IO)` |
| `ui/home/HomeViewModel.kt` | `MutableStateFlow` + `runCatching` 的标准写法 |
| `ui/common/Errors.kt` | 异常 → 用户可读文案 |
| `ui/common/AlbumsPager.kt` | 接收外部 `CoroutineScope` 的复用组件 |
| `MainActivity.kt` | 主题设置流 → 界面 |
| `data/prefs/SettingsStore.kt` | `Flow` + `map` + `stateIn` |

## 延伸

- [Kotlin 协程指南](https://kotlinlang.org/docs/coroutines-guide.html)
- [Android 上的协程](https://developer.android.com/kotlin/coroutines)
- [StateFlow 与 SharedFlow](https://developer.android.com/kotlin/flow/stateflow-and-sharedflow)
