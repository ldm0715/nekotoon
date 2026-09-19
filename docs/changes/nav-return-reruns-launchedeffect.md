# 「搜索结果点进详情再返回，列表回到顶部」：`LaunchedEffect` 在返回时重跑

## 症状

> 「搜索页面点击进去看之后出来又回到顶部了」

搜索页搜出结果、往下滑一段、点进一本作品、返回 —— **列表回到顶部**。

⚠️ **只有搜索页有**：分类 / 排行用同一个组件、同一套代码，却没有这个症状。
这一点很容易把人带偏（「同一个组件别处没问题」→ 以为不是组件的问题）。

## 根因

两条**独立的**路径，症状一样，而且都是同一个前提错了。

### 前提：`LaunchedEffect` 不是「进页跑一次」

搜索页是 NavHost 里的一个 destination。导航到详情页时，搜索页**离开组合**
（Navigation Compose 只组合可见的条目，状态交给 `SaveableStateHolder`）；
返回时它是**重新组合**的 —— `LaunchedEffect` 在每次开始组合时都会启动。
**而 ViewModel 挂在 `NavBackStackEntry` 上，没有被重建。**

两处的注释都写着「一次进页只跑一次，因为 ViewModel 也是新实例」——
**返回时那条不成立**。

### 路径一：视图对齐 effect 用 0 覆盖了恢复好的下标

`ui/common/AlbumListPane.kt`：

```kotlin
val gridState = rememberLazyGridState()
val listState = rememberLazyListState()
LaunchedEffect(viewMode) {
    AlbumViewMode.GRID -> gridState.requestScrollToItem(listState.firstVisibleItemIndex)
}
```

原注释：「首次组合时两个 state 都是 index 0，`requestScrollToItem(0)` 写进去的就是当前值，
**接受这次无害执行**，不加 firstRun 标志去跳过。」

**这个前提只在「全新组合」时成立。** `rememberLazyGridState()` 内部是
`rememberSaveable`（foundation 1.11.4 `LazyGridState.kt:81`），所以返回时会先恢复旧下标：

| | 返回后恢复到的 index |
|---|---|
| `gridState`（当前在用的） | **12**（用户刚才翻到的地方） |
| `listState`（这轮没用过） | 0 |

那次「无害」的对齐一跑，就用 `listState` 的 0 把 `gridState` 恢复好的 12 覆盖了。

**分类 / 排行为什么没事**：它们是 tab 层、四个页面常驻组合
（`AppNav` 里 `beyondViewportPageCount = TABS.size - 1`），从不经历保存 / 恢复 ——
所以那个 effect 对它们**真的**只跑一次。

### 路径二：`?kw=` 进入时，返回会白搜一遍

`ui/search/SearchScreen.kt`：

```kotlin
LaunchedEffect(initialQuery) {
    if (initialQuery.isNotBlank()) viewModel.search(initialQuery)
}
```

从作品详情页点标签走 `search?kw=xxx` 进来时 `initialQuery` 非空，返回时又跑一遍
`viewModel.search()` → `pager.refresh()` → **清空 albums** →
连带触发 `AlbumListPane` 里那条「换条件就归零」的分支 → 同样回到顶部。

**而且这是一次白打的搜索请求** —— 本项目的 429 就是这么攒出来的（见
[`probe-pacing-and-cooldown.md`](./probe-pacing-and-cooldown.md)）。

## 改动

**两处都改成「区分首次组合」，判据优先用 ViewModel 里已有的状态。**

```kotlin
// AlbumListPane：remember 标志（不要 rememberSaveable —— 那会跨返回存活，等于没加）
val alignmentSettled = remember { mutableStateOf(false) }
LaunchedEffect(viewMode) {
    if (!alignmentSettled.value) { alignmentSettled.value = true; return@LaunchedEffect }
    when (viewMode) { /* 原逻辑 */ }
}
```

```kotlin
// SearchScreen：`submitted` 就是「这次进页已经搜过什么」的记录，跟着 VM 活
LaunchedEffect(initialQuery) {
    if (initialQuery.isNotBlank() && viewModel.submitted.value.isBlank()) {
        viewModel.search(initialQuery)
    }
}
```

### 被否掉的修法

**「源下标是 0 就跳过对齐」。** 看着更简单，但在
「切过视图 + 两边都恢复了下标」的情况下（网格恢复 12、列表恢复 20，当前是网格）
仍然会拿列表的 20 覆盖网格的 12。**只有「区分首次组合」是准的。**

## 别踩回去

1. **写 `LaunchedEffect` 时先问一句：这件事在「从详情页返回」时重跑一遍，还对吗？**
   不对的话，判据要么用 **ViewModel 里的状态**（天然跨重新组合存活），
   要么用 `remember` 标志 —— **绝不能是 `rememberSaveable`**，那会跨返回存活、等于没加。
2. **`rememberLazyListState` / `rememberLazyGridState` / `rememberScrollState` 内部都是
   `rememberSaveable`**。它们比你以为的活得久：能跨「离开组合再回来」。
   写任何「初始化时归零 / 对齐」的逻辑之前，先想一遍恢复后的值是什么。
3. **`AlbumListPane` 是分类 / 排行 / 搜索三处共用的。**
   「别处没症状」不能推出「组件没问题」—— 这里恰恰相反，另外两处的正常
   是因为它们**常驻组合**，而不是因为代码对。
4. **`viewMode` 那条对齐只在真的切换视图时才需要跑。** 看到有人把 firstRun 标志删掉
   想「反正首次跑一次无害」，直接回退 —— 那个判断已经错过一次了。

## 验收清单

**通过的样子：**

1. 搜索页搜出结果 → 往下滑一段 → 点进一本 → **返回后列表停在原处**；
2. 结果列表往下滑 → 点右上角**切视图**（网格 ⇄ 列表）→ 位置**近似保留**
   （落在同一本书附近；本轮修复不影响这条原有功能）；
3. **换关键词重新搜 → 回到顶部**（这是有意的「换条件必须回顶」）；
4. 从详情页点**标签**进搜索（走 `?kw=`）→ 点进一本 → 返回 →
   位置保留，且**不重打搜索接口**；
5. 分类页 / 排行页滚动正常、切视图正常。

**失败的样子：**

- **又出现「进详情再返回列表回顶部」，且只有搜索页** → 有人把 `AlbumListPane` 的
  firstRun 标志删了（第 1、4 条），或把 `SearchScreen` 的 `submitted.isBlank()` 判据去掉了。
- **切视图后位置乱跳 / 落到完全无关的位置** → 对齐全被 firstRun 挡掉了
  （标志从 `remember` 换成了 `rememberSaveable`，或者被写成了「只跑一次」）。
- **换关键词搜索后没回顶** → 「换条件必须回顶」那条分支（`cleared`）被动了。
- **返回搜索页时后台又多一条 `act=search` 请求**（`ReqCount` / `Http` 日志可见）
  → `?kw=` 那条判据失效了。
