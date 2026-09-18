# 横滑只切页面内的 tab，大 tab 不再可滑

## 背景

[`tab-pager-navigation.md`](tab-pager-navigation.md) 那次把四个大 tab 做成了可跟手拖拽的
`HorizontalPager`，代价是**页面内的 tab 必须禁掉拖拽** —— 两个横向可滚的 pager 嵌套会互相抢
手势，谁在里面谁赢，外面那个就永远划不动。

现在这个取舍反过来：**横滑只切页面内的 tab，大 tab 只能点底栏切**。
大 tab 那一层的切换动画（横扫、距离决定时长）**全部保留**，一点没动。

## 改了什么

本质是**把两个 pager 的可滑动性对调**：

| | 改前 | 改后 |
|---|---|---|
| 外层（首页/书架/下载/设置） | `userScrollEnabled = atTabLevel` | `userScrollEnabled = false` |
| 内层（首页三个 tab、书架三个 tab） | `userScrollEnabled = false` | `userScrollEnabled = true` |

内层的 pager 本来就存在（当初为了"切走不销毁子树、滚动位置靠 `remember` 原生语义保住"
才引入的），所以这次不是新建载体，只是把闸门开给另一头。

新增两个共享件：

- **`ui/common/TabPager.kt`** —— `rememberTabPager(tabCount)`。首页和书架原本是两份逐行
  相同的协调逻辑（`tabIndex` + `visited` + `LaunchedEffect(tab)` + `switchTo`），
  这次要加的**反向同步**有一条绝不能两边走样的规则（见下），所以抽出来。
- **`ui/common/GestureIsolation.kt`** —— `Modifier.isolateHorizontalScroll()`。
  给「横向可滚的子块」用，把那块区域的横向手势圈住，不外泄给外层 pager。
  目前只有收藏页的分组条一个调用点。

## 为什么

### 反向同步是这次真正的新东西

以前是**单向**的：`tabIndex` 是唯一事实来源，`LaunchedEffect(tabIndex)` 把 pager 推过去。
pager 不能拖，所以不需要反过来。

现在 pager 能拖了，`snapshotFlow { pager.currentPage }` 就得把 tab 行的选中态和
`visited` 门禁一起带回来。于是 `index` 变成**只读镜像**：点 tab 时它立刻改（让高亮即时跟上，
内容是随后滑过去的），手滑时它跟着 pager 走。**再也不许有别的地方写它** ——
两套真相源正是这个文件原来那句注释警告过的事。

### ⚠️ 程序化切换途中的「中间页」不是「访问过的页」

这是这次最容易踩的一个坑。

内层是 3 个 tab，下标 0..2。点「推荐 → 排行」距离 2，
`animateScrollToPage` 会**真的滑过中间的「分类」页**，`currentPage` 短暂等于 1。

如果反向同步无条件跟着 `currentPage` 走，`visited` 就会把 1 登记进去 ——
`BrowseViewModel` 被创建、`category_tree` 被打一次，而用户**只是路过**。
`visited` 门禁存在的全部意义就是防这个（启动时不要建 ViewModel 发请求，见 `docs/rate-limit.md`）。

拦法是 `switchJob`：`select()` 里同步存下这次切换的 job，collector 遇到
`switchJob?.isActive == true` 整个跳过。同步赋值（不在 `launch` 里面）是关键 ——
不存在「collector 先看到中间页、再看到 flag」的竞态。

### 为什么 `visited` 和 `index` 从 `pager.currentPage` 起，不是从 0 起

`rememberPagerState` 内部是 `rememberSaveable`，进程被杀重建时它**已经恢复到正确的页**。
镜像从 0 起的话，恢复之后 tab 行高亮和内容对不上，而且当前那一页会被当成「没访问过」
而渲染成空 `Box`。

### 分组条为什么要显式圈住手势

收藏页顶部的分组胶囊是横向滚动的 `LazyRow`。内层 pager 一旦可滑，默认的**嵌套滚动**
就会在胶囊滚到头之后把用剩的位移交给 pager —— 表现是「滚到最后一条，页面自己翻到了
下一个 tab」。这不是想要的：**手指落在分组条上，就只滚分组。**

`isolateHorizontalScroll()` 同时堵两条路，缺一条都会漏：

1. **嵌套滚动**（子级滚动的剩余位移 + 松手后的惯性）→ `nestedScroll` 的 `onPostScroll` 吃掉。
2. **指针事件**（手指落在这一层里没有滚动子节点的地方：左右内边距、行尾那几个
   `IconButton`）→ `pointerInput` 吃掉。这种情况压根不触发嵌套滚动派发，只有指针层能挡。

它不会把子级自己的滚动堵死：`Main` 通道的派发是从最里层往根走的（同 `blockTouches`），
子级 `scrollable` 先拿到、先消费；我们在根上再 `consume()` 对已消费的 change 是幂等的。

## 别踩回去

1. **`index` 只有一个写入口。** 点 tab 走 `TabPager.select()`，手滑走 collector。
   在页面里再写一次 = 两套真相源。
2. **`visited` 的登记必须跳过程序化切换的中间页**，理由见上。改动那段 collector 之前
   先想清楚「路过」和「访问」的区别。
3. **新增横向可滚的子块时，记得挂 `isolateHorizontalScroll()`**，否则滚到头会误翻页。
4. **别把外层 pager 删掉。** 它已经不接手势了，但仍然负责两件事：切 tab 的动画
   （`switchTo` / 返回键滑回首页）和常驻组合带来的滚动位置保活。
5. **`beyondViewportPageCount` 仍然不能改小**（内外都是），理由见
   [`tab-pager-navigation.md`](tab-pager-navigation.md) 第二节。
6. [`tab-pager-navigation.md`](tab-pager-navigation.md) 结尾那份验收清单里的
   **A4 / A5 / B3 / B4 已经作废**（它们描述的是"横滑切大 tab"），文中已标注。

## 已知风险

**拖动中途组合内容可能有顿挫。** 目标页的 ViewModel 在 `currentPage` 翻转（拖动过半）时
才创建，而那正发生在拖动过程中 —— `HomeScreen` 原来那句「先登记再切：目标页要在动画开始前
就组合好，否则顿挫会落在动画中途」说的就是这个。这是「拖过一半就加载」这个选择的固有代价
（换来的是滑过去那一页不会是空白）。

**如果真机上确实顿**，退路是改成在 `settledPage` 上登记：松手才组合，代价是松手前那一页是空的。

## 验收清单

**通过的样子：**

1. 首页正文区域**左右滑** → 切换的是**页内**三个 tab（推荐/分类/排行），tab 行高亮跟着走。
2. 书架正文区域左右滑 → 同样，切换收藏/浏览记录/已缓存。
3. 底部四个 tab **怎么滑都不动**。
4. 点底栏切 tab → 仍然有横扫动画（相邻约 240ms，跨页封顶 320ms）。
5. 非首页 tab 按返回 → 仍然**滑回首页**。
6. 收藏页：**在分组胶囊条上横滑只滚胶囊**，滚到最后一条继续滑**不会翻页**；
   在胶囊下面的列表上横滑才翻页。
7. 切走再切回来，列表滚动位置仍在（内外各一层都要试）。
8. 冷启动只有首页的请求；**滑到「排行」不应先把「分类」拉起来**（logcat tag `Http` 看 `act=`）。

**失败的样子：**

- 底栏还能滑 → `AppNav` 里 `userScrollEnabled` 又被改回了 `atTabLevel`。
- 正文区域滑不动 → 内层 pager 的 `userScrollEnabled` 没打开，或者被外层吃掉了。
- 滑过去那一页是空白，松手才出内容 → 反过来，是 `visited` 登记得太晚。
- 点「排行」之后 logcat 里出现 `act=category_tree` → 中间页的拦截失效了。
- 在分组条上滑到最后一条后页面翻走了 → `FavoriteGroupBar` 上的
  `isolateHorizontalScroll()` 被删了。
- tab 行高亮和内容对不上 → 有人在 `TabPager` 之外写了 `index`。
