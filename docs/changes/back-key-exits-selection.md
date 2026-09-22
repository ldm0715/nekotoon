# 返回键退出多选

## 做了什么

多选态（书架三列 · 下载页）下按返回键 = **退出多选并停在当前 tab**。

在此之前只能点工具条右侧那枚 ✕ —— 返回键走的是 `AppNav` 那条全局逻辑
（非首页 tab 滑回首页 / 首页再按一次退出），多选态留在原地。

## 为什么这么做

### 否掉：把多选状态提升到 `AppNav`

书架的多选是 `ShelfScreen` 里的本地 `remember`，下载页的在 `DownloadsViewModel`，
两套机制。要让 `AppNav` 直接判空就得先统一它们 —— 改动面大，而且把
「弹层 / 临时态归页面本地」那条惯例整个反过来了。

### 否掉：各页自己挂 `BackHandler`，`AppNav` 不动

看着最省事，但会**直接产生新 bug**：

1. tab 层四页**全部常驻组合**（`beyondViewportPageCount = TABS.size - 1`），一旦访问过
   就再也不会销毁 —— 页面级的 `BackHandler` 会一直挂在 `OnBackPressedDispatcher` 上，
   只是 `enabled` 随状态翻转。
2. 书架的 `selecting` 挂在 `remember(tabPager.index)` 上，那是**页内**子 tab；
   切外层 tab（点底栏）**不会**重置它。

两条合起来：「在书架进多选 → 切到下载页 → 按返回」退掉的是书架那个**看不见的**多选态，
下载页毫无反应。

### 采用：`AppNav` 只说「现在轮到谁」，页面自己处理

新增 `LocalActiveTab`（`ui/common/ActiveTab.kt`），由 `AppNav` 在 pager 内容里下发：

```kotlin
val activeHere = page == pagerState.currentPage && atTabLevel
```

两页各挂一个，条件带上前者：

```kotlin
BackHandler(enabled = LocalActiveTab.current && selecting) { exitSelection() }
```

优先级**不靠 `AppNav` 让路**，靠 `OnBackPressedDispatcher` 自己的规则：后注册的先收到。
页面组合晚于 `AppNav` 的 `BackHandler`，所以页面天然优先 —— `AppNav` 那段返回逻辑
（滑回首页 / 双击退出）一个字都不用改，它继续当兜底。

## 别踩回去

- ⚠️ **`LocalActiveTab` 不能省。** 省了就是上面那个「退出看不见的多选态」。
  这不是假设，是「四页常驻」+「`selecting` 挂在页内子 tab」两个事实的必然结果。
- ⚠️ **`atTabLevel` 必须算进去。** 二级页压着时 `AppNav` 会关掉自己的 `BackHandler`
  （`enabled = atTabLevel`），页面这边不判断的话就会反过来抢详情页 / 搜索页 / 阅读器的返回。
- ⚠️ 用 `compositionLocalOf` 而**不是** `staticCompositionLocalOf`：后者一变会让整个
  provider 子树重组，而这里的读写方分处 tab 层与页面内部。
- 目前只有书架与下载页被 provider 包住。**以后哪一页要多选，得回 `AppNav` 把那一页也包上**，
  否则 `LocalActiveTab` 会是默认的 `false`，那个页面的返回键直接不生效。

## 验收清单

**通过的样子**

- 书架三列（收藏 / 浏览记录 / 已缓存）分别进多选 → 按返回：退出多选，**停在书架**，不滑回首页
- 下载页进多选 → 按返回：退出多选，停在下载页
- 退出多选后**再**按返回：恢复原行为（非首页 tab 滑回首页；首页再按一次退出）
- 书架进多选 → 点底栏切到首页 → 按返回：**滑回首页**；再切回书架，多选态还在
- 详情页 / 搜索页 / 阅读器压着时按返回：正常 pop，不受影响

**失败的样子**

- 多选中按返回，直接滑回首页、多选工具条还在 → `BackHandler` 没生效，
  多半是 `LocalActiveTab` 恒为 `false`（检查 `AppNav` 有没有把这一页包进 provider）
- 书架进多选 → 切到下载页 → 按返回，**书架**的多选被退掉了 → `LocalActiveTab` 的条件丢了
  `page == pagerState.currentPage`
- 详情页压着时按返回，详情页没关、反而退掉了 tab 层的多选 → `atTabLevel` 没算进去
