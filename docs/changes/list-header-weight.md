# 「下滑到底也看不到最后的内容」：四处 Column 缺 weight 的布局溢出

## 症状

- 搜索页滑到底，最后的行和「加载更多」区域永远出不来；
- 详情页滑到底，最后一行预览缩略图被裁；
- 分类页 / 排行页列表底部被工具条裁掉约 48dp（症状最轻，最晚被发现）。

用户最初的描述是「下滑无法滑动」——**能滚，但滚动区底部一截永远在屏幕外**，
和「完全滚不动」是两种病，别混淆。

## 根因

Compose 的 `Column` 给**非 weight 子项**的是**完整入站高度约束**（不是剩余高度）。
这些页面把「固定高度头部 + `fillMaxSize` 滚动区」做成兄弟节点：

| 页面 | 头部 | 溢出量 |
|---|---|---|
| 搜索 | `OutlinedTextField`（~72dp）+ `ListToolbar`（48dp） | ~120dp |
| 详情 | `AppTopBar`（普通 Row，~56dp） | ~56dp |
| 分类 / 排行 | `ListToolbar`（48dp） | ~48dp |

滚动区拿满全屏高，Column 总高 = 头部 + 全屏，溢出的那截被顶出屏幕：
**滚动区自己能滚，但视口的底部一截永远不可见、不可点。**

这个坑项目里早就记录过两次：

- `ShelfScreen.kt`：「`Column` 给非 weighted 子项的高度约束是『剩余高度之外的全部』，
  `fillMaxSize` 的列表会溢出到屏幕外」——tab 内容必须包在 `Box(weight(1f))` 里；
- `SettingsScreen.kt`：一字不差的同一条注释 + `LazyColumn(Modifier.weight(1f))` 的正确示范。

**一级 tab 四页全对、这四处全错的原因**：底部 pager / 页内 tab 改造时踩过并写下了纪律
（见上），而搜索 / 详情 / 分类 / 排行没被那轮改造碰到，还是 bootstrap 时代的
「头部 + fillMaxSize 内容当兄弟节点」写法。二级页还有个客观诱因：不坐 Scaffold，
自己用 `pageChrome()` + 手搓 `AppTopBar` 拼头部，头部和内容挤在同一个 Column 里，
天然容易漏 weight——但决定性因素是没继承那条纪律，不是层级本身
（分类 / 排行就在页内 tab 里，照样错）。

## 修复（四处同一模式）

- `SearchScreen`：外层 Column 改 `fillMaxSize()`（weight 需要有界的父级才有剩余可分）；
  联想词 `LazyColumn`、空态 `EmptyBox`、结果分支 `AlbumListPane` 各补 `weight(1f)`。
  历史块不动——它自带 `verticalScroll`，在有界约束下自己封顶自己滚；
- `DetailScreen`：`DetailContent` 增加 `modifier` 参数传下去；加载 / 错误 / 内容
  三个分支都补 `weight(1f)`（加载态不给 weight，居中点会偏掉一个顶栏高度）；
- `BrowseScreen`：`ErrorBox` 与 `AlbumListPane` 补 `weight(1f)`；
- `RankingScreen`：外层 Column 补 `fillMaxSize()`，`AlbumListPane` 补 `weight(1f)`。

顺带修订了两处引用旧事实的注释（「外层 Column 是 wrap-content」不再成立）。

## 别踩回去

1. **新页面「固定头部 + 滚动区」结构，滚动区一律 `weight(1f)`** —— 别管头部多矮；
2. **外层 Column 必须 `fillMaxSize()`**（或至少有界）：weight 分的是入站约束的剩余，
   wrap-content 的父级分不出来；
3. `weight` 是 `ColumnScope` 的扩展，**在调用处传 `Modifier.weight(1f)` 就行，
   别为了拿 scope 把内容再套一层 Column**（套层后子项又回到完整约束的老坑）；
4. 加载 / 错误态也要 weight，否则居中点偏移，别以为「反正是临时态」。

## 验收清单

**通过的样子：**

- 搜索滑到底能看到「加载更多」指示和最后一行；详情滑到底最后一行预览完整；
  分类 / 排行底部不再裁半行；
- 搜索空态文案在输入框**以下**的区域居中。

**失败的样子：**

- 又出现「滑到底但最后的内容差一截」→ 有人新增页面时又写了
  `Column { 头部; fillMaxSize 滚动区 }` 的兄弟结构；
- 搜索页联想词 / 历史突然占满全屏或消失 → 外层 Column 被改回 wrap-content；
- 详情页加载圈不在页面中心 → 三分支有一处 weight 被漏。
