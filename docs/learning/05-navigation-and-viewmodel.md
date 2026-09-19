# 05 · 导航与 ViewModel

> 页面之间怎么跳，以及「界面要的数据谁来管」。

## 一、为什么需要导航库

一个应用有多个页面。你需要：

- 管理**当前在哪个页面**
- 管理**返回栈**（按返回键回到上一个页面）
- 页面之间**传参数**
- 转屏/进程回收后**恢复**到原来的位置

`Navigation Compose` 就是干这个的。

### 核心概念

```
NavController   导航控制器 —— 你通过它来「跳转」「返回」
NavHost         容器 —— 声明「每个路由对应哪个界面」
route           路由 —— 一个字符串标识，如 "home"、"detail/{aid}"
```

---

## 二、最小例子

```kotlin
// 1. 定义路由名（用常量，避免字符串写错）
object Routes {
    const val HOME = "home"
    const val DETAIL = "detail/{aid}"       // {aid} 是占位符

    fun detail(aid: Long) = "detail/$aid"   // 构造实际路径
    const val ARG_AID = "aid"
}

@Composable
fun AppNavHost() {
    // 2. 拿到控制器
    val navController = rememberNavController()

    // 3. 声明每个路由对应哪个界面
    NavHost(navController = navController, startDestination = Routes.HOME) {

        composable(Routes.HOME) {
            HomeScreen(
                onAlbumClick = { navController.navigate(Routes.detail(it.id)) },
            )
        }

        composable(
            route = Routes.DETAIL,
            arguments = listOf(navArgument(Routes.ARG_AID) { type = NavType.LongType }),
        ) { entry ->
            // 4. 从参数里取值
            val aid = entry.arguments?.getLong(Routes.ARG_AID) ?: return@composable
            DetailScreen(aid = aid)
        }
    }
}
```

### 跳转与返回

```kotlin
navController.navigate(Routes.detail(123))   // 跳过去（压入返回栈）
navController.popBackStack()                 // 返回上一页
```

> ⚠️ **页面不应该持有 `NavController`。** 本项目里界面只接收回调
> （`onAlbumClick`、`onBack`），跳转逻辑全部集中在 `AppNav.kt`。
> 这样界面可以独立预览和测试。

---

## 三、传参数

### 简单类型

```kotlin
const val DETAIL = "detail/{aid}"

composable(
    route = Routes.DETAIL,
    arguments = listOf(navArgument("aid") { type = NavType.LongType }),
) { entry ->
    val aid = entry.arguments?.getLong("aid") ?: return@composable
    ...
}
```

`NavType` 支持 `IntType` / `LongType` / `StringType` / `BoolType` / `FloatType` 等。

### ⚠️ `navigate()` 要传**实例路由**，不是 destination 的 route pattern

上面 `Routes.DETAIL` 那个**带占位符的常量**，只用来在 `composable(route = …)` 里**注册**。
`navigate()` 要的是把占位符**换成真实值**之后的串：

```kotlin
const val SEARCH = "search?kw={kw}"          // ← pattern，只能给 composable()
navController.navigate(Routes.SEARCH)        // ✗ kw 取到字面量 "{kw}"
navController.navigate("search?kw=${Uri.encode(word)}")   // ✓ 实例路由
```

**`navigate()` 不会因为占位符没被替换就报错** —— 它把整个串当 URI 解析，
`{kw}` 原样成了参数值。而且这个值**显式存在**，
`navArgument { defaultValue = "" }` **只在参数缺席时**兜底，兜不住它。

症状通常是「页面进得去，但里面的值是错的」—— 比直接崩溃难查得多。
**带参路由一律配一个 builder 函数**（本项目是 `Routes.detail()` / `reader()` / `search()`），
调用方只准用 builder；pattern 常量上一律写注释标明。

完整案例见 [`../changes/search-route-pattern.md`](../changes/search-route-pattern.md)。

### ⚠️ 复杂对象不要直接塞路由

路由本质是**字符串**。传一个对象需要序列化 + URL 编码，很容易出错。

**推荐做法：只传 id，页面自己去取数据。**

```kotlin
// ✅ 只传 aid，详情页自己调接口拿完整数据
navController.navigate(Routes.detail(album.id))

// ❌ 想传整个 AlbumDetail —— 需要序列化、编码、长度限制
```

本项目就是这么做的。好处是：如果 App 被系统杀掉后重建，
只要 id 还在就能重新加载数据。

---

## 四、底部导航

> ### ⚠️ 本节是**通用套路**，本项目现在不这么干
>
> 下面这套「一个 tab 一个 destination + `popUpTo` / `saveState`」是 Navigation 库的
> 标准写法，**本项目已经不用了**：四个 tab 改成了同一个 `HorizontalPager` 的四页，
> 二级页由 NavHost 叠在上面承载（见
> [`../changes/tab-pager-navigation.md`](../changes/tab-pager-navigation.md)）。
>
> 不用它的原因是两条硬伤：
>
> 1. **状态保活靠 `saveState` / `restoreState` 的隐式恢复**，而 pager 的四页常驻组合后
>    `remember` 的原生语义就够用，还顺带把「切走销毁子树」这类问题一并消掉。
> 2. **切 tab 变得没有空间感** —— 那是整个内容区做一次转场，不是"内容在隔壁"的翻页。
>
> 那三个选项的**含义**仍然值得理解（很多 App 就是这么写的），所以下面保留。
> 只是别照着改本项目的代码。

```kotlin
private val TABS = listOf(
    Tab(Routes.HOME, "首页", Icons.Filled.Home),
    Tab(Routes.SHELF, "书架", Icons.Filled.List),
    Tab(Routes.SETTINGS, "设置", Icons.Filled.Settings),
)

Scaffold(
    bottomBar = {
        NavigationBar {
            TABS.forEach { tab ->
                NavigationBarItem(
                    selected = currentRoute == tab.route,
                    onClick = {
                        if (currentRoute != tab.route) {
                            navController.navigate(tab.route) {
                                popUpTo(Routes.HOME) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    },
                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                    label = { Text(tab.label) },
                )
            }
        }
    },
) { inner -> NavHost(...) }
```

### 那三个选项是什么意思 ★

这是底部导航的**标准写法**，少一个就会出现奇怪的行为：

| 选项 | 作用 |
|---|---|
| `popUpTo(Routes.HOME) { saveState = true }` | 跳转前把返回栈清到首页，并且**保存**离开页面的状态 |
| `launchSingleTop = true` | 如果目标页已经在栈顶，**不新建**一个 |
| `restoreState = true` | 回到某个 tab 时**恢复**它上次的状态（滚动位置、选中的 tab 等） |

少了 `saveState`/`restoreState`，切 tab 再切回来会**丢失所有状态**（滚动位置回到顶部、
搜索框清空）。少了 `launchSingleTop`，连点同一个 tab 会往栈里压很多层。

### 二级页不显示底部导航

```kotlin
val showBottomBar = currentRoute in TAB_ROUTES   // 只有三个 tab 显示

Scaffold(
    bottomBar = { if (showBottomBar) NavigationBar { ... } },
)
```

本项目里搜索、详情、阅读器都是二级页，全屏显示且自带返回。

> ⚠️ 本项目的**判据不一样**：它不是"当前路由在 tab 路由表里"，
> 而是 `currentRoute == Routes.SHELL`（那个空壳起始目的地占位，等价于"当前没有二级页"）。
> 而且底栏是**硬切**的（`if (atTabLevel) TabBar(...)`），没有进出动画。

---

## 五、ViewModel —— 界面数据的持有者

### 它解决什么问题

**问题 1：转屏时数据会丢**

```kotlin
@Composable
fun Bad() {
    var albums by remember { mutableStateOf<List<Album>>(emptyList()) }
    LaunchedEffect(Unit) { albums = api.load() }   // 转屏 → 重新请求
}
```

`remember` 在 Activity 重建时不保留。转个屏就重新发一次网络请求，体验很差。

**问题 2：数据加载逻辑混在界面代码里**

请求、错误处理、分页、重试……全写在 `@Composable` 里会非常难读，也没法单测。

### ViewModel 是什么

**一个能跨配置变更（转屏）存活的对象**，用来持有界面状态和业务逻辑。

```kotlin
class HomeViewModel(private val repo: BrowseRepo) : ViewModel() {

    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    fun load() {
        viewModelScope.launch {                    // ← 见下
            runCatching { repo.home() }
                .onSuccess { _state.value = HomeUiState(sections = it.sections) }
                .onFailure { _state.value = HomeUiState(error = it.friendlyMessage()) }
        }
    }
}
```

界面侧：

```kotlin
@Composable
fun HomeScreen(viewModel: HomeViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Text(state.sections.size.toString())
}
```

### 生命周期对照 ★

| 对象 | 什么时候销毁 |
|---|---|
| `remember` 的变量 | 可组合离开组合时 |
| **ViewModel** | **宿主（页面/Activity）真正结束时** |
| Activity | 转屏会销毁重建 |

所以转屏时：Activity 重建了，**但 ViewModel 还在**，数据不丢。

### `viewModelScope`

ViewModel 自带一个协程作用域。**它会在 ViewModel 销毁时自动取消所有协程。**

```kotlin
viewModelScope.launch {
    // ViewModel 销毁时，这里的协程自动取消
    // 不用手动管理生命周期
}
```

**这是必须用它的原因**：如果你用 `GlobalScope` 或 `rememberCoroutineScope()`，
页面关掉后请求还在跑，回来时往一个已经不存在的界面上写数据 —— 可能崩溃。

---

## 六、怎么拿到 ViewModel

### 无参数：一行搞定

```kotlin
val viewModel: HomeViewModel = viewModel()
```

`viewModel()` 是 Compose 提供的函数，它会：

1. 找到当前页面对应的「ViewModel 存储」
2. 有就返回，没有就创建一个
3. 同一个页面里多次调用返回**同一个实例**

### 有参数：需要 Factory ★

ViewModel 的构造函数里如果有参数（比如仓库、aid），系统不知道怎么创建它，
必须给一个 **Factory**：

```kotlin
class DetailViewModel(
    private val repo: DetailRepo,
    private val aid: Long,
) : ViewModel() {

    companion object {
        fun factory(repo: DetailRepo, aid: Long): ViewModelProvider.Factory =
            viewModelFactory {
                initializer { DetailViewModel(repo, aid) }
            }
    }
}
```

用的时候：

```kotlin
val viewModel: DetailViewModel = viewModel(
    factory = DetailViewModel.factory(container.detailRepo, aid),
)
```

把这个 `factory` 写成伴生对象里的静态方法，是这个项目里的惯例 ——
**创建逻辑跟着 ViewModel 走**，调用方不用关心里面需要什么。

### ⚠️ Factory 不要每次重组都传新的

```kotlin
// ✅ factory 是每次调用都新建，但 viewModel() 内部只在"没有实例"时才用它
viewModel(factory = DetailViewModel.factory(repo, aid))
```

`viewModel()` 的语义是「同一个 key 只创建一次」，所以传新 factory 不会重建 VM。
但**如果 `aid` 变了**（比如导航到了另一个详情页），你需要让 key 也变，
否则会拿到上一个页面的 ViewModel。

> 本项目里每个详情页是独立的导航目标，导航库会为它们分配不同的
> `NavBackStackEntry`，所以 `viewModel()` 天然拿到不同的实例。

---

## 七、懒创建 —— 一个有用的副作用

```kotlin
when (tab) {
    HomeTab.RECOMMEND -> RecommendPane(viewModel(factory = ...))
    HomeTab.CATEGORY  -> BrowseScreen(viewModel(factory = ...))
    HomeTab.RANKING   -> RankingScreen(viewModel(factory = ...))
}
```

`viewModel()` 在**第一次执行到那一行时**才创建 VM。
所以在 `when` 分支里写，就意味着「用户切到那个 tab 才会创建它、才发请求」。

而且它会随页面（`NavBackStackEntry`）存活，**切回来不会重新创建、不会重新请求**。

### ⚠️ 由此带来的限制

因为 VM 是懒创建的，**外面拿不到它的实例**。本项目就遇到了：

> 首页「更多」按钮要切到分类 tab 并选中某个分类 —— 但分类 tab 的 VM 那时还不存在。

解法是**用一个待处理值传递**：

```kotlin
// 本项目 ui/home/HomeScreen.kt
var pendingCateId by remember { mutableStateOf<Int?>(null) }

// 点「更多」时
onMore = { section ->
    pendingCateId = section.cate_id
    tabPager.select(HomeTab.CATEGORY.ordinal)
}

// 分类 tab 首次组合时消费掉
HomeTab.CATEGORY -> {
    val browseViewModel: BrowseViewModel = viewModel(factory = ...)
    LaunchedEffect(pendingCateId) {
        pendingCateId?.let {
            browseViewModel.selectCate(it)
            pendingCateId = null
        }
    }
    BrowseScreen(viewModel = browseViewModel)
}
```

这是「懒加载」和「外部想操作它」之间的经典冲突，用 pending 值是比较通用的解法。

---

## 八、★★ 在多个页面之间**共享**一个 ViewModel

`viewModel()` 默认的作用域是**当前目的地**（`NavBackStackEntry`）。
所以下面这种写法会创建**两个互不相干的实例**：

```kotlin
// ✗ 设置主页
composable("settings") {
    SettingsScreen(viewModel(factory = SettingsViewModel.factory(container)))
}

// ✗ 设置的二级页 —— 这是另一个目的地，会**再建一个**
composable("settings/{section}") {
    SettingsDetailScreen(viewModel(factory = SettingsViewModel.factory(container)))
}
```

### 什么时候这会变成 bug

如果 VM 的 `init` 里只有「读一个 Flow」，建几个实例无所谓。
但**只要 `init` 有副作用，重复创建就是重复副作用**。

本项目撞上的就是这种：

```kotlin
class SettingsViewModel(...) : ViewModel() {
    init {
        viewModelScope.launch {
            container.lineManager.refresh()   // ← 探测全部线路，8~10 个网络请求
        }
    }
}
```

于是「进设置 → 点进配色 → 返回 → 点进显示级别」会打好几轮请求。
（这个 `refresh()` 后来被整套删掉了，但**问题模式是通用的**：
任何 `init` 里有网络/IO/注册的 VM 都怕被重复创建。）

### 解法：把作用域提到父目的地

```kotlin
composable(
    route = Routes.SETTINGS_SECTION,
    arguments = listOf(navArgument(ARG_SECTION) { type = NavType.StringType }),
) { entry ->
    // 拿「设置」那一层的 backStackEntry —— 它在返回栈上，所以一定拿得到
    val settingsEntry = remember(entry) {
        navController.getBackStackEntry(Routes.SETTINGS)
    }
    SettingsDetailScreen(
        viewModel = viewModel(settingsEntry, factory = SettingsViewModel.factory(container)),
        ...
    )
}
```

`viewModel(owner, factory)` 的第一个参数就是**作用域**。
传父级的 entry，拿到的就是父级已经建好的那一个实例。

> ⚠️ `getBackStackEntry(route)` 在**目标不在返回栈上时会抛异常**。
> 这里安全是因为二级页一定是在主页之上 push 出来的 —— 但如果你写的是
> 平级跳转（A → B，A 被 pop 掉），就不能这么用。

### 另一种做法：嵌套导航图

官方更「正规」的写法是把这几个目的地包进一个子图，
然后 `navController.getBackStackEntry(子图路由)`：

```kotlin
navigation(route = "settings_graph", startDestination = "settings") {
    composable("settings") { ... }
    composable("settings/{section}") { ... }
}
```

子图里的所有目的地天然共享同一个作用域。本项目**没有**用它，原因是：

- 底栏 tab 的路由是 `"settings"`，包进图之后要重新理顺 tab 的 `popUpTo` / `saveState` 行为
- 而 `getBackStackEntry(父目的地)` 只改一个目的地，不动别处

**结论：能用 `getBackStackEntry` 就先用它，它更小、改动面更窄。**

---

## 九、状态放哪：一个决策表

| 状态 | 放哪 | 例子 |
|---|---|---|
| 纯 UI 临时状态 | `remember` / `rememberSaveable` | 弹层开着吗、当前选中的 tab |
| 需要跨转屏 / 有业务逻辑 | **ViewModel** | 列表数据、加载状态、错误信息 |
| 全局配置（跨页面存活） | 仓库层 + DataStore | 主题模式、工作场合模式 |
| 主题相关 | `CompositionLocal` | 颜色、工作场合模式 |

**判断标准**：这个状态**转屏后该不该保留**？该 → ViewModel 或持久化。

---

## 十、★ 从二级页返回时，`LaunchedEffect` 会**重跑**

这是本项目踩过两次、而且两次的**表层症状完全不同**的一类坑，值得单独记一条。

### 事实

**`LaunchedEffect` 不是「进页跑一次」，是「每次开始组合时跑一次」。**

导航到详情页时，搜索页那个 destination 会**离开组合**（Navigation Compose 只组合可见的条目，
离开时把状态交给 `SaveableStateHolder`）。返回时它是**重新组合**的 ——
所有 `LaunchedEffect` / `remember` 都会重新走一遍初始化。

**而 ViewModel 不会重建。** 它挂在 `NavBackStackEntry` 上，只要条目还在返回栈里就活着。

于是就有了「**组合是新的、ViewModel 是旧的**」这个组合 —— 很多 bug 都从这儿来。

### 症状一：滚动位置被 0 覆盖（`AlbumListPane`）

```kotlin
val gridState = rememberLazyGridState()   // ← 内部是 rememberSaveable
val listState = rememberLazyListState()
LaunchedEffect(viewMode) {
    AlbumViewMode.GRID -> gridState.requestScrollToItem(listState.firstVisibleItemIndex)
}
```

当时写的是「首次组合时两个 state 都是 0，这次执行无害」。**那只在全新组合时成立。**
返回时 `gridState` 已从 `rememberSaveable` 恢复到 12，而 `listState` 是 0 ——
这次「无害」的执行用 0 把 12 覆盖了。症状：**点进详情再返回，列表回到顶部。**

⚠️ 修的时候注意：**不能用「源下标是 0 就跳过」**。切过视图再返回时两边都有下标，
那样仍会拿另一边的旧值覆盖。**只有「区分首次组合」是准的**（一个 `remember` 标志）。

### 症状二：返回时白打一次接口（`SearchScreen`）

```kotlin
LaunchedEffect(initialQuery) {
    if (initialQuery.isNotBlank()) viewModel.search(initialQuery)   // ← 返回时又搜一遍
}
```

注释写的是「每个搜索页都是独立的返回栈条目，ViewModel 也是新实例」——
**后半句是错的**，返回时那个条目还在栈上，VM 还是同一个。于是每次返回都白打一次搜索请求，
而且 `search()` 里的 `pager.refresh()` 会清空列表，把滚动位置也一起打回顶部。

修法是拿 ViewModel 里**已有的**状态当判据（`submitted.isBlank()`），而不是新加一个标志 ——
**VM 里的状态天然跨重新组合存活**，正好和 `LaunchedEffect` 的生命周期互补。

### 口诀

> 写 `LaunchedEffect` 时先问一句：**这件事在「从详情页返回」时重跑一遍，还对吗？**
> 不对的话，判据要么用 VM 里的状态，要么用 `remember`（**不要** `rememberSaveable`）的标志。

> ⚠️ 顺带一条容易记反的：`rememberLazyListState` / `rememberLazyGridState` /
> `rememberScrollState` **内部都是 `rememberSaveable`**（foundation 1.11.4
> `LazyGridState.kt:81`），所以它们比你以为的活得久 ——
> 能跨「离开组合再回来」，但**不会**跨 `NavBackStackEntry` 被真正销毁。

---

## 十一、本项目里的位置

| 文件 | 看什么 |
|---|---|
| `ui/nav/AppNav.kt` | 路由定义、二级页的转场参数、`BackHandler` 的 `enabled` 判据 |
| `ui/common/TabPager.kt` | 页内 tab 的「点 / 滑」双向同步（`index` 只是镜像，pager 才是事实来源） |
| `ui/detail/DetailViewModel.kt` | Factory 的标准写法 |
| `ui/common/AlbumsPager.kt` | 故意**不是** ViewModel 的复用组件（被各 VM 持有） |
| `ui/home/HomeScreen.kt` | 懒创建 VM + pending 值的处理 |
| `ui/search/SearchScreen.kt` | 二级页的返回（`onBack` 回调）；`LaunchedEffect` 在返回时重跑的判据 |

> 📌 **第四节**（底部导航）在本项目里已被 `HorizontalPager` 取代；
> 四个 tab 变成 pager 的四页之后，"页面自己持有状态"这件事见
> [`../changes/tab-pager-navigation.md`](../changes/tab-pager-navigation.md) 第二节。

## 延伸

- [Navigation Compose](https://developer.android.com/develop/ui/compose/navigation)
- [ViewModel 概览](https://developer.android.com/topic/libraries/architecture/viewmodel)
- [界面状态管理](https://developer.android.com/topic/architecture/ui-layer)
