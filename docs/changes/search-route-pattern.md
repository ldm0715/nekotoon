# `navigate()` 传了 route pattern，搜索页预填 `{kw}` 并自动搜了一次

## 背景

从**首页搜索框**进搜索页，输入框里预填着字面量 `{kw}`，
并且**立刻发了一次真实网络搜索**（关键词就是 `{kw}`），
还把这条垃圾记录写进了搜索历史 —— 每次进去多一条。

从**详情页点标签**进搜索页是好的，同一个页面两条路径两种行为。

## 根因

`Routes.SEARCH` 是 **destination 的 route pattern**，不是可导航的路由：

```kotlin
const val SEARCH = "search?kw={kw}"   // {kw} 是占位符
```

首页那条路径把它**直接**交给了 `navigate()`：

```kotlin
onSearchClick = { navController.navigate(Routes.SEARCH) },   // ✗
```

Navigation 把 `search?kw={kw}` 当 URI 解析，query 参数 `kw` 于是取到**字面量** `{kw}`。
这个值**显式存在**，所以

```kotlin
navArgument(Routes.ARG_KW) { defaultValue = "" }    // 只在参数「缺席」时兜底
```

完全不生效。接着：

```
initialQuery = "{kw}"（非空白）
  → SearchScreen 的 LaunchedEffect 判定 isNotBlank() 成立
  → viewModel.search("{kw}")
  → 输入框被写回这个词 + 发请求 + 记进搜索历史
```

## 回归来源

`detail-tag-click-to-search`（`ef6f3d9`）把这个常量从裸路由
（`const val SEARCH = "search"`）改成了带 `?kw={kw}` 的形式，用来支持"带词进搜索页"。
它只改了常量、destination 注册和详情页那条新路径，**漏改了首页那个老调用点**
（blame 显示那一行自 `2764016` 引导提交起就没动过）。

那次自带的设计文档 [`detail-tag-click-to-search.md`](detail-tag-click-to-search.md)
的检查项 **C1** 精确预言了这个失败（「输入框里莫名其妙有个词」），
连怎么定位都写好了 —— 只是**没被执行**。回归就发生在它眼皮底下。

## 改了什么

`ui/nav/AppNav.kt`：

1. 首页那条路径改用 builder：`navigate(Routes.search())`
2. 给 `SEARCH` 常量补 KDoc，标明它是 pattern、不能直接 `navigate()`

`Routes.search()`（`AppNav.kt:140`）本来就在，注释也写明「不传 `kw` 就是首页搜索框那条路径」：

```kotlin
fun search(kw: String? = null) =
    if (kw.isNullOrBlank()) "search" else "search?kw=${Uri.encode(kw)}"
```

`Routes.search()` 返回裸串 `"search"`，Navigation 会匹配到同一个 destination
但**不带** query 参数，`defaultValue = ""` 正常生效，`isNotBlank()` 守住自动搜索。

## 为什么

### 否掉：在 `SearchScreen` 里判断 `initialQuery == "{kw}"`

治标。而且那是**把路由的实现细节泄漏进界面层** —— 界面凭什么知道路由模板长什么样。

### 否掉：去掉 `navArgument` 的 `defaultValue`

`defaultValue` 是对的，问题在调用方传了垃圾值。去掉它反而让"不带参数"这条合法路径失配。

### 否掉：改成 `launchSingleTop` + 共享 flow 传词

大改，且和这次要修的东西无关。

### 没改 `DETAIL` / `READER`

它们**从来**没被 `navigate(pattern)` 过 —— 调用点一直走 `Routes.detail()` / `Routes.reader()`。
所以在常量上一并加注释警示，把这三个一起标成"只配给 `composable(route = …)`"。

## 别踩回去

- **带占位符的路由常量只配给 `composable(route = …)`。** 进页面一律走 builder。
- **新增带参路由时，builder 和常量一起写**，并且**同时检查两件事**：
  调用方用了 builder，且 `composable` 里读了参数。
- **`navArgument` 的 `defaultValue` 只在参数缺席时兜底**，
  它挡不住"调用方显式传进来的垃圾值"。别把它当成校验。
- 已污染的数据要手动清：历史里那些 `{kw}` 是持久化的，**改代码不会清掉**。

## 验收清单

**通过的样子：**

1. 首页点搜索框 → 搜索页**输入框为空**，下面显示搜索历史（如果有）。
2. 进搜索页**不发请求**（logcat tag `Http` 里没有 `act=search`），**不新增**历史记录。
3. 详情页点标签 → 仍然带词进搜索页并自动搜出结果。
4. 标签含 `/`、空格、`&`、`#`（如「空気系☆漢化」「[中国翻訳]」）→ 关键词完整，没被截断。
5. 搜索页手动输入并回车 → 正常出结果。

**失败的样子：**

- 输入框里又有词了 → 调用点又变回了 `navigate(Routes.SEARCH)`。
- 输入框是空的但自动搜了一次 → `defaultValue` 没生效，或 `isNotBlank()` 判断被改。
- 点标签跳过去但没搜 → 走了 `onKeywordChange` 而不是 `viewModel.search`。
- 含 `&` 的标签被截断 → `Uri.encode` 被去掉。
