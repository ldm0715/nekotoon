# 列表 / 网格视图切换

给分类、排行、搜索、书架**加列表视图**，并把两处占版面过大的筛选控件
收成左上角的小按钮、右上角对称放视图切换键。

## 为什么做

网格卡片一屏能放的东西被卡面尺寸锁死：封面 + 标题（两行）+ 一行分类。
而 `AlbumBrief` 里其实还带着 `pages` / `comments` / `time`，排行接口还额外带
`favs` / `rank`（`docs/api.md` §2.10.4）—— 这些字段在整个 App 里**没有任何出口**。

列表视图把信息密度的问题一次解决：一行 = 缩略图 + 标题 + 类别 +
`24P · 3 评论 · 收藏 2734 · 2024-09-17`。

同时两处筛选控件比内容还抢眼：

- 分类页的选择器是一条**通栏 48dp 假输入框**（`BarButton`），横穿整屏；
- 排行页是一排 **5 个 `FilterChip`**，横占一整行。

## 做了什么

| 位置 | 改动 |
|---|---|
| `ui/common/AlbumList.kt`（新） | `AlbumRow` / `AlbumList` / `defaultAlbumMeta`。几何照抄既有的 `DownloadRow`（56dp 缩略图 + 文字列） |
| `ui/common/ListToolbar.kt`（新） | 左筛选 + 右视图切换。分类 / 排行 / 搜索 / 书架共用 |
| `ui/common/AlbumListPane.kt` | 加 `viewMode` / `metaOf`，成为网格 / 列表的**唯一分派点** |
| `ui/ranking/RankingBoardSheet.kt`（新） | 五个榜单收进底部弹层 |
| `AlbumGrid` / `AlbumList` | 各多一个 `state` 参数（默认仍是内部 `remember`） |
| `SettingsStore` | `AlbumViewMode` 枚举 + 4 个键 |

## 几个刻意的决定

### 高亮色用 `secondaryContainer`，不是 `primaryContainer`

`Colors.kt` 标注得很清楚：「FilterChip 选中态与 NavigationBar indicator 取的就是这个」。
新的筛选按钮接过的正是旧的排行 `FilterChip` 行的位置 —— 用同一个 token，
用户看到的才是**同一套「筛选条件生效中」的视觉语言**。
`primaryContainer` 是设置页选中行的 token，语义不同。

### 筛选按钮的前置图标分页面给

`BrowseScreen` 里记着一条曾经的修正：分类选择器的图标被**特意**从列表图形
（`Icons.Filled.List`）换成 `Icons.Filled.Category`，理由是纯列表图形读不出
「选分类」，还和底栏「书架」撞图标。所以分类页保留 `Category`；
排行页**不传图标**（「周榜」两个字自解释）。

### 榜单弹层不复用 `RouteListItem`

`RouteListItem` 的 KDoc 把自己定义成「**线路类设置项**的统一样式」，
只有 `NetworkSettings` 两个调用点。而且它用的是「左侧 3dp 色条 + 加粗」——
那读作「高亮 / 光标」，不是「这就是当前选中项」；
`CategoryPickerSheet` 尾部那个 `Check` 图标才是这个语义。
混用会把两套单选视觉搅在一起。所以弹层样式**克隆 `CategoryPickerSheet`**：
标题 20dp + `titleMedium`、`bodyLarge`、选中变主色 + 尾部 `Check` 18dp。

### 权重挂在包筛选按钮的 `Box` 上

`Row` 按顺序用**剩余宽度**测量非权重子项。把筛选按钮直接当第一个非权重子项，
一个长分类名（`categoryLabel` 能拼出「寫真& Cosplay · 雜誌&短篇」）就会先按整行宽
测完，留给后面 `IconButton` 的空间被挤没 —— 而 `Modifier.size(48.dp)` 走的是
`constraints.constrain`，是**缩**不是溢出，切换按钮会瘪掉而不是撑出去。

把权重给 `Box` 之后，`IconButton` 作为非权重子项**先**按整行宽测完，永远挤不掉。

### 筛选按钮 32dp 视觉高度，但不自己加 `minimumInteractiveComponentSize`

M3 的可点击 `Surface` 内部已经加了它，自己再加一遍是空操作。
真正要保证的是「外层 `Row` 恰好 48dp 高」：热区扩展到 48dp 时上下各有 8dp 余量，
不会和邻居的触达区叠在一起。**不是**简单的「压到 32dp 就完事」。

## 踩到的坑

### 1. 视图模式是纯展示态，不能跟邻居一样 `pager.refresh()`

`selectCate` / `selectType` / `search` 换的是**数据条件**，所以都要刷。
`setViewMode` 挨着它们，照抄就是白打一个请求。三处 ViewModel 的 KDoc 都写明了。

### 2. 弹层里不能用 `LazyColumn`

`CategoryPickerSheet` 早就记着：本 App 的 `ModalBottomSheet` 给 `LazyColumn` 的是
**无限高约束，会崩**。5 个选项用普通 `Column` 摊开约 270dp，任何屏幕都放得下。

### 3. 滚动 state 挂高之后，换条件必须显式回顶

为了让「切视图不丢位置」，两个 `LazyState` 从组件内部提到了 `AlbumListPane`。
副作用是：以前换分类 / 换关键词时网格整个卸载，`rememberLazyGridState()` 跟着一起没，
位置自然归零；现在它活着，新条件的第一页会被旧的滚动下标顶到中段，
甚至一到位就触发加载更多。

所以补了一次显式归零，挂在 `page.albums.isEmpty()` 上 ——
`refresh()` 清空列表，`pullRefresh()` 保着旧列表原地替换，这个信号刚好区分两者。

用 `requestScrollToItem` 而不是 `scrollToItem`：后者是**挂起的**，
要等一次测量才能生效，而列表此刻正处在加载态、根本没进组合。

### 4. 列表行不能渲染空串 meta，而且空白串要能回落到默认值

`AlbumEntity.toBrief()` 只填 `id/title/cover/category/pages`，`time` / `comments` /
`favs` 全空，`pages` 还可能是 `0`。所以书架的默认 meta 经常是空串 ——
`Text("")` 仍会吃掉一行高度和内边距，必须**整个 `Text` 不渲染**。
规则对齐 `DetailScreen.detailMeta` 的「缺项直接不出现」。

光在渲染处挡一道还不够。原本写的是 `meta ?: defaultAlbumMeta(album)`，
但 **`?:` 只认 `null`** —— 调用方给 `""` 时会**跳过**默认元信息，直接落进渲染判断。
所以先把空白串归一化：

```kotlin
val metaText = meta?.takeIf { it.isNotBlank() } ?: defaultAlbumMeta(album)
```

`metaOf` 参数的契约也随之写死：**返回 `null` 或空白串都表示「我不提供」**，
两种情况都由 `AlbumRow` 回落到 `defaultAlbumMeta`。

### 5. 「0」和「没有」必须分开，可空类型就是那条线

元信息行的字段全是「有就显示、没有就省略」，但**「0」和「没有」是两件事**，
`?: 0` 这种兜底会把「不知道」渲染成事实。三个字段的情况各不相同：

| 字段 | 分类 / 排行 / 搜索（API） | 书架（`AlbumEntity.toBrief()`） |
|---|---|---|
| `comments` | **真实值，0 就是没人评论** → 显示「0 评论」 | 本地库没这一列 → `null` → 不显示 |
| `favs` | 只有排行有；分类 / 搜索是 `null` → 不显示 | `null` → 不显示 |
| `rank` | 同上 | 同上 |

所以 `AlbumBrief.comments` 从 `Int = 0` 改成了 **`Int? = null`** —— 让类型自己承载
「这个值我们有没有」。`favs` / `rank` 本来就是可空的。

⚠️ **`favs` 不能用 `?: 0` 兜底**。分类 / 搜索页拿到的是 `null`（服务端不返回这个字段），
写成 0 就是在一整屏上陈述一个我们并不掌握的数字。有个反证很干净：
排行页的 `favs` 是真实值，而**榜单作品最低也几百，永远不会是 0** ——
也就是说那条兜底在排行页一次都不会触发，100% 落在分类页，且 100% 是假的。

`AlbumList.kt` 全项目**只有一处**读 `comments`（`defaultAlbumMeta`），所以改类型没有波及。

## 几处说法与取舍的边界

### 滚动位置是「近似保留」，不是「位置还原」

网格一行 ≈ 列表三条，两种布局的行高差三倍。把 `firstVisibleItemIndex` 直接搬过去，
只能保证「落在这附近的作品上」，做不到视觉落点一致。KDoc 里写的是「近似 / 大致对应」。

**v1 有意接受这个近似**，两条更"精确"的路都不走：

- 带 `firstVisibleItemScrollOffset` 折算 —— 那个偏移量是按**源条目**的像素量出来的，
  搬到高度差三倍的条目上买不到多少精度；
- 下标映射表 —— 要跟着字号、封面比例、有无排名数字走，维护成本远大于收益。

### 首帧那次 `requestScrollToItem(0)` 是无害的，不跳过

`LaunchedEffect(viewMode)` 首次组合会执行一次，此时两个 state 都是 index 0。
`requestScrollToItem` 不挂起、不动画、不触发滚动，只是把「下次测量从第 0 项开始」
写进 state，而写进去的值就是当前值。加个 `firstRun` 标志去跳过它，
只会给将来的读者多一处要理解、没有实际收益的分支。

### 视图切换是有意的全量重组

`AlbumGrid` / `AlbumList` 是两棵不同的组合树，切换时整个列表子树重建 ——
位置靠 hoisted state 抵掉，用户感知不到代价。**不要**把它「优化」成单棵树
（给 `LazyVerticalGrid` 传 `columns = 1` 再靠行内布局硬撑）：那样网格视图
要么被列表布局的约束绑死，要么得在同一个 item 里塞两套分支，两边排版都会变糊。

### `Eagerly` 的代价是有意取舍

四个 ViewModel 各持一条 DataStore 订阅，即使对应页面从未进入。代价是本地
DataStore 的一条极短 Flow，可忽略；换来的是切页不重新读盘、首帧不跳变。

**不能**改成 `WhileSubscribed`：离开页面订阅就停，再回来要重读一次 DataStore，
而 `stateIn` 的初值 `GRID` 会先发出来、再被持久值纠正 ——
正好制造出「每次切回来视图闪一下」的跳变。
（`ShelfViewModel` 对 Room 那三条用 `WhileSubscribed` 是另一码事：
Room 的 Flow 是**激活查询**，不停会一直跟着库变化重跑。两者别混。）

## 数据粒度

`AlbumBrief` **没有 `author` 和 `tags`**（那两个只在 `AlbumDetail` 上），
所以列表行能显示的字段上限就是：缩略图 / 标题 / 类别 / 页数 / 评论 / 收藏 / 排名 / 时间。
要显示作者得改数据模型或每行额外请求，这一版不做。

## 测试

`./gradlew testDebugUnitTest` 通过（含 `WorkSafeGuardTest`）。
新增的 `AlbumList.kt` 走 `AlbumCover` + `maskedTitle`，**没有**往守卫的
`asyncImageAllowed` 白名单里加名字。

真机验收清单（可勾选，出问题时带定位提示）见
本文末尾的「验收清单」。


---

## 验收清单

> 大部分项靠肉眼判断，只有 G 组（工作场合模式）是**红线**：
> 它出问题不是「不好看」，是内容泄露。

## A. 分类页（首页 → 分类 tab）

- [ ] **A1** 左上角是**小块**「全部分類 ⌄」，浅灰底、**不**高亮；不再是横穿整屏的输入框
- [ ] **A2** 右上有一个方块图标（网格 / 列表切换）
- [ ] **A3** 点筛选 → 弹出 Finder 分栏（左右两栏）→ 选一个二级分类，如 `同人誌 → 漢化`
  - ✅ 按钮变成 `同人誌 · 漢化`，底色**淡蓝**、字**加粗**
  - ❌ 选了分类但按钮长相没变 → 高亮逻辑没生效
- [ ] **A4** 点右上图标切列表
  - ✅ 每行 = 缩略图 + 标题 + 类别 + 元信息行（如 `24P · 0 评论 · 2024-09-17`）
  - ✅ **`0 评论` 要显示出来**（真实的 0），不是省略
  - ❌ 出现 `0 收藏` → **假数据**，分类页服务端根本不返回 `favs`，必须修
  - ❌ 只是封面变大 / 变小，文字没变多 → 列表组件没接上

## B. 排行页

- [ ] **B1** 原来横排的 5 个 chip **消失**，变成左上「周榜 ⌄」，**不高亮**（周榜是默认榜）
- [ ] **B2** 切到「月榜」
  - ✅ 按钮变淡蓝加粗；弹层自动关闭；列表刷新
- [ ] **B3** 切列表视图
  - ✅ 每行**左边多一个排名数字**（1、2、3…）
  - ✅ 元信息里有 `收藏 2734` 这类字段
  - ❌ 没有排名数字 / 没有收藏数 → `rank` / `favs` 没透传

## C. 搜索页

- [ ] **C1** 还没搜时**不应有**工具栏
- [ ] **C2** 搜出结果后，右上出现视图切换键
  - ✅ 左边**没有**筛选按钮 —— 搜索没有可筛的维度（`albums` / `search` 均不支持排序）
  - ❌ 出现一个点了没反应的筛选按钮 → 不该有，那是个死控件

## D. 书架

- [ ] **D1** 收藏 / 浏览记录两个 tab **有**切换键
- [ ] **D2** 缓存下载 tab **没有**切换键（那一列有进度条和操作按钮，网格装不下）
- [ ] **D3** 浏览记录切列表，第二行是 `读到 12/67`
- [ ] **D4** 收藏列表每行第三行要么有内容（如 `24P`）要么**整行不存在**
  - ✅ 各行**行高整齐一致**
  - ❌ 某一条明显高一截 → 渲染了看不见的空行
  - 注：这条不好刻意构造（要一条 `pages = 0` 的收藏），用行高整齐度当代理指标即可

## E. 每页各记各的 ← 最容易出错

- [ ] **E1** 分类切到**列表** → 切排行 tab → **应仍是网格** → 回分类 tab → **应仍是列表**
  - ❌ 一改全改 → 四个 `*_view_mode` 键被合成一个了
- [ ] **E2** 杀掉 App 重进，各页视图设置还在

## F. 滚动位置

- [ ] **F1** 在第 5 页附近切换视图
  - ✅ 落点仍是同一批作品，**允许上下漂几条**
    （既定取舍：网格一行 ≈ 列表三条，行高差三倍，只做 index 近似对齐）
  - ❌ 跳到列表最顶 / 最尾
- [ ] **F2** 在列表中间换一个分类 → **应回到顶部**，不是停在中段
  - ❌ 停在中段、甚至一到位就触发加载下一页 → 归零那段没生效

## G. 工作场合模式 ← 红线，必看

设置 → 显示级别，分别切 `马赛克` 和 `不出图`，每次回列表看：

- [ ] **G1** **列表视图下**每行显示「作品 #id」+ 占位块
  - ❌ 出现真实标题或封面 → 有绕过点，必须修

---

## 出问题时往哪看

| 现象 | 大概位置 |
|---|---|
| E 组：改一页全变了 | `data/prefs/SettingsStore.kt` 的四个 `*_view_mode` 键 |
| G 组：标题 / 封面漏出 | `ui/common/AlbumList.kt` 的 `AlbumRow` 没走 `maskedTitle` / `AlbumCover` |
| F2：换条件不回顶 | `ui/common/AlbumListPane.kt` 里那段 `LaunchedEffect(cleared)` |
| B3：没有排名 / 收藏数 | `AlbumList` 的 `rank` 参数与 `defaultAlbumMeta` |
| A1 / B1：控件还是老样子 | 新版没装上，或 `ListToolbar` 没被接入 |
