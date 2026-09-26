# 列表重复 key 闪退（看漫画时崩）

**日期**：2026-09-26 ｜ **阶段**：0.4.0 用户报告「缓存到上限之后闪退」

## 症状

用户在**阅读器里看漫画**时闪退，自己的判断是「缓存占用到了上限」。同一天只有这一次崩溃，
卸载重装后没能复现。

从设备取到的记录（`adb logcat -b crash -d`，`dumpsys dropbox` 里有同样的原文）：

```
FATAL EXCEPTION: main
Process: com.nekotoon.app, PID: 30788
java.lang.IllegalArgumentException: Key "386780" was already used.
    If you are using LazyColumn/Row please make sure you provide a unique key for each item.
```

`Process-Runtime: 5408012`（进程已经跑了 90 分钟）、`Foreground: Yes`。

## 定位

release 堆栈是 R8 混淆过的，光看没有意义。**用 `app/build/outputs/mapping/release/mapping.txt`
反查类名**，关键两帧：

```
androidx.compose.foundation.lazy.grid.LazyGridKt$rememberLazyGridMeasurePolicy$1$1  → fz1
com.nekotoon.app.ui.common.AlbumListPaneKt$$ExternalSyntheticLambda3                → o6
```

于是两件事立刻确定：

- 抛异常的是 **`LazyVerticalGrid`**，不是 `LazyColumn`（阅读器里只有后者）
- 调用它的是 **`AlbumListPane`**（分类 / 排行 / 搜索三页共用的列表宿主）

⚠️ **`mapping.txt` 是 release 崩溃的唯一取证手段**，构建产物别顺手清掉。

### 为什么「缓存满了」是假线索

图片磁盘缓存写满**由 Coil 内部的 `DiskLruCache` 静默 LRU 淘汰**，应用层一行相关逻辑都没有：
上限只在冷启动喂给 `ImageLoader` 一次（`AppContainer`），之后没有任何地方读回来比较。
写满时既不提示、也不停止、更不会崩。全仓 grep `缓存已满` / `CacheFull` 零命中。

所以时间上的巧合而已，真正的原因在别处。

## 根因

`AlbumsPager.load()` 合并分页结果时**没有去重**：

```kotlin
albums = if (page == 1) data.list else prev.albums + data.list,
```

分页接口在「翻页期间有新作品插入」时，页边界会整体后移，同一本在相邻两页各出现一次。
而列表拿 `id` 当 `LazyVerticalGrid` 的 key —— 重复一次就是整个页面崩掉。

**这是全 App 唯一能产生重复作品的地方**：`albums` 的写入点只有 `AlbumsPager` 这一处，
其余列表（书架三列、下载队列）都来自 Room，`aid` 是主键，构造上不可能重复。

## 为什么是在阅读器里崩的

阅读器里没有 `LazyGrid`，但**分类和排行是首页的 tab**，而首页属于常驻的 tab 层
（`beyondViewportPageCount = TABS.size - 1`）。阅读器压在它上面，它**仍在组合树里、
仍会被重新测量**（`ReaderScreen` 的注释写着「阅读器下面压着的是 tab 层，它原地不动」）。

于是阅读过程中的任何一次重组 —— 点收藏、下载进度落库、或一次迟到的翻页结果落地 ——
都会让底下那张网格 measure 一次，撞上重复 key 就崩。

⚠️ 这也解释了为什么「用户根本没在列表页操作，却崩在阅读器里」。**tab 层常驻是有意的
（切 tab 不能掉帧），代价就是它底下的页面任何时刻都可能被 invalidate。**

## 修复

`AlbumsPager` 加一个私有的合并函数，两处写入点（`load` / `pullRefresh`）都改用它：

```kotlin
private fun mergeDistinct(first: List<AlbumBrief>, second: List<AlbumBrief>): List<AlbumBrief> {
    val byId = LinkedHashMap<Long, AlbumBrief>(first.size + second.size)
    first.forEach { byId[it.id] = it }
    second.forEach { byId[it.id] = it }
    return byId.values.toList()
}
```

`LinkedHashMap` 重复 `put` 只换值、不动位置，正好是要的两条：**顺序保持首次出现，
同一本的元数据取后出现的那份**（较新）。第一页也过一遍 —— 服务端在同一页里重发一次照样会崩。

`computeHasMore` 仍用原始的 `data.list` / `data.count`，它与页码有关，不受去重影响。

**顺带**：`RecommendPane` 的推荐区块 key 原来是 `cate_id-title`，两个同名区块会以完全
相同的方式崩，改成 `itemsIndexed` + 下标前缀。

### 不做

- **不在 `AlbumGrid` / `AlbumList` 里兜底去重** —— 数据源唯一（`AlbumsPager`），
  去重放源头，符合「同一件事只有一个实现点」。
- **不动书架那两列** —— 数据来自 Room 主键，不可能重复。

## 回归保护

这次**没法复现**：服务端是否重发重复条目不可控。所以真正的保护是单测，
`AlbumsPagerTest` 加了一条「下一页返回重复作品时按 id 去重」。

⚠️ 单测用的是 `AlbumsPager(this)` + `yield()` 那套现成基建，别为它引 mock 框架。

## 教训

**凡是把业务字段当 Lazy key 的地方，都要保证它唯一。** 现在全 App 用业务字段做 key 的
只剩三处，且各自都成立：`AlbumGrid` / `AlbumList` 的 `album.id`（源头已去重）、
`CachedTab` 的 `aid`（Room 主键）、阅读器的 `page.index`（`mapIndexed` / `scanOf` 的
`LinkedHashMap`，都天然唯一）。

排查这类「只有 release 崩、堆栈全是 `zp1.a`」的问题，流程是：
**`logcat -b crash` 拿原始堆栈 → 用 `mapping.txt` 反查类名 → 看是哪一类 Lazy 容器。**

相关：[[search-facet-filter]]（同一个 `AlbumsPager`）、[[category-picker-refresh]]（同一个类）、[[tab-pager-navigation]]（tab 层常驻的由来）
