# 收藏分组

> 2026-09-18 · 收藏页加分组：顶部常驻胶囊条快切、带搜索的弹层负责找与管理；
> 长按作品或 ♥ 可加入多个分组。DB v2 → v3。

## 为什么做

书架「收藏」tab 是一维列表：收藏了就只能按 `addedAt` 倒序看全部。收藏上百本之后，
找一本只能靠翻，也没有任何「把这一批归到一起」的手段。

## 做了什么

| 位置 | 改动 |
|---|---|
| `data/db/LibraryEntities.kt` | `FavoriteGroupEntity` + `FavoriteGroupMemberEntity` |
| `data/db/LibraryDao.kt` | 分组段（增删改查 + 成员表）；`setFavorite` 加级联清理 |
| `data/db/LibraryDatabase.kt` | `version = 3`、`MIGRATION_2_3` |
| `data/repo/LibraryRepo.kt` | `FavoriteGroupItem` + `buildGroupItems` / `favoritesInGroup` 两个纯函数；分组读写透传 |
| `ui/shelf/ShelfViewModel.kt` | `selectedGroupId` / `memberships` / `groups`；`favorites` 改成内存过滤 |
| `ui/shelf/ShelfScreen.kt` | 收藏 tab 换成常驻分组条；`ShelfTab` 加 `onAlbumLongClick` 与 `scrollKey` |
| `ui/shelf/FavoriteGroupBar.kt`（新） | 顶部常驻条：`⌕` + 横向滚动胶囊 + 视图切换 |
| `ui/shelf/FavoriteGroupSheet.kt`（新） | 「找分组」弹层：搜索 + 行列表 + 新建/重命名/删除 |
| `ui/common/FavoriteGroupPickerSheet.kt`（新） | 长按作品后的多选弹层 |
| `ui/common/GroupNameDialog.kt`（新） | 取名/改名弹层 + 抽出来的纯函数校验 |
| `ui/common/GroupSheetParts.kt`（新） | 两个弹层共用的卡片、两种行、搜索框、限高、按钮行 |
| `ui/common/AlbumActions.kt` | `FavoriteToggle` 加 `onLongClick` |
| `ui/common/AlbumGrid.kt` / `AlbumList.kt` | 卡片/行加 `onLongClick` |
| `ui/detail/DetailScreen.kt` / `DetailViewModel.kt` | 长按 ♥ 开分组弹层 |
| `ui/reader/ReaderScreen.kt` / `ReaderChrome.kt` / `ReaderViewModel.kt` | 同上 |

---

# 一、数据层

## 1.1 「默认」是**虚拟分组**，不是表里的一行 ★

它就是「全部收藏」这个集合本身：`favorite_groups` 里没有它，
`LibraryRepo.buildGroupItems` 每次都把它合成在第一位，判据是 **`id == null`**。

换来的好处有三处：

- **迁移不用补数据**。两张新表都是纯新增，不需要「给每个用户建一个默认分组」那一趟。
- **不存在「默认分组被删掉」这个状态**。没有那个实体，就没有那个非法态要处理。
- **不需要再加一个「全部」条目**。「默认」本身就是全部，再加一个就是同义词。

代价是「离开默认」这件事只能由取消收藏完成 —— 这其实是对的，它就是同一个动作。

## 1.2 不加外键，改用显式 `@Transaction`

级联删除要靠 `PRAGMA foreign_keys = ON` 才生效，那是 Room 的**隐式运行时行为**。
而本项目单测是纯 JVM、没有 Room / Robolectric 基建 —— 级联哪天失效，没有任何测试会发现。
`LibraryDao` 里那两个显式的 `@Transaction` 方法（`setFavorite` / `setGroups`）是能读的代码，
也和文件里既有的 `recordViewed` / `setFavorite` 是同一套写法。

## 1.3 ⚠️ 取消收藏必须同事务清掉分组归属 ★

```kotlin
deleteFavorite(aid)
deleteMembershipsOfAlbum(aid)   // ← 少了这行就出 bug
```

否则「取消收藏 → 再收藏」会把这本**悄悄放回它原来所有的分组里**，而用户以为早就退出了。
这是本功能唯一一处真正的正确性风险，而且纯 JVM 测试抓不到（没有 Room 基建），
只能真机手测 —— 见验收清单 **B2**。

## 1.4 成员表**不存 `addedAt`**，排序统一走 `favorites.addedAt`

分组列表是收藏列表的子集，同一本作品在「默认」和各个分组里的相对位置因此一致 ——
给它加个分组不会让它在某个列表里突然换位置。

副作用正好是好的：`setGroups` 退化成「全删全插」，顺带绕开了 Room 把空列表展开成
`IN ()` 的语法错（那个坑只在「删掉不在名单里的成员」这种写法下才会踩到）。
`insertMemberships(emptyList())` 是空操作。

## 1.5 筛选在**内存里**做，不另开「按分组查收藏」的 SQL

收藏列表本来就是全量加载的（`ShelfScreen` 把全部 `ShelfRow` 映射成 `AlbumBrief`），
所以分组筛选只是在它上面加一层 `filter`。省掉三条 SQL、一个索引，
更重要的是 `favorites` 用 `combine` 而不是 `flatMapLatest` ——
**换分组只是换一个谓词，不重新订阅查询，也就不会先闪一帧上一组的列表**。

`WhileSubscribed(5_000)` 的理由不变：上游那几条 Room 查询仍然是激活查询，
只在有人订阅时活着。

## 1.6 DB v2 → v3

两张新表，语句从 `app/schemas/.../3.json` 的 `createSql` **逐字抄**（见「踩到的坑」）。

---

# 二、界面分层 ★

这是这个功能返工两次才定下来的部分，也是这次改动里最值得记的一段。

## 2.0 一句话：**三件事，三种形态，不强行长得一样**

| 界面 | 动作 | 形态 | 为什么是这个形态 |
|---|---|---|---|
| 书架顶部 | **快切**（三五个之间来回） | 常驻胶囊条，一行 | 最高频的动作，值不得开弹层；只有一行，不会「铺成一片找不到」 |
| `⌕` 打开的弹层 | **找**（几十个里定位）+ 低频管理 | 卡片里的行 + 搜索 | 打字定位；一条纵向下拉的扫描路径 |
| 长按作品 / ♥ | **多选**（在 N 个里挑几个） | 卡片里的行 + 勾选框 | 整行 52dp 点击区，点不歪 |

三者只共用「分组」这份数据，**交互上并不像**。第一版硬把它们都做成弹层里的胶囊堆，
两边都不好用 —— 胶囊适合「少数、快切」，不适合「几十个里找一个」或「在 N 个里挑几个」。

## 2.1 筛选为什么**常驻在顶部**，而不是收进弹层

换分组是这个页面最高频的动作。收进弹层意味着每次都要「点开 → 找 → 点 → 弹层关闭」
四步，还得先接受一次全屏遮罩。摊在顶上是一步，而且**当前在哪个分组一直看得见**。

```
┌──────────────────────────────────────────────┐
│ ⌕  [默认 12] [本子 5] [待读 3] … ＞     ▦    │  48dp
└──────────────────────────────────────────────┘
```

## 2.2 分组太多时怎么办 ★

横向滚动是 O(n) 的，几十个分组靠滚是找不到的。所以左边那个 `⌕` **不是装饰**：
它打开一张带搜索的完整列表。两者的分工是：

- **常驻条**：在常用的三五个之间快切，不开任何东西
- **弹层**：分组多到条里扫不完时，打字定位；顺带承担新建 / 重命名 / 删除

条还会**自动滚到当前选中的分组**上（`LaunchedEffect(selectedId)`），
所以从弹层里选完回来，条上停的位置本身就是上下文。

⚠️ 自动滚动只拿 `selectedId` 当 key，**不要挂 `groups`** —— 挂上的话建一个新分组
就会把条拽走一次。

## 2.3 顺序按创建时间，**不按使用频率**

「最近用过的排前面」看起来更贴心，但会让胶囊**每次切换都重排** ——
手指刚记住的位置下一次就变了。稳定顺序配自动滚动更可靠。

## 2.4 ⚠️ 行**必须**装进卡片 ★

第一版把行裸铺在弹层底色上，文字飘着，像没写完的 HTML 列表。
`SettingsCard` 的 KDoc 里早就记过这个坑（「无容器的悬浮行 + 细分割线」），
只是当时没意识到它也适用于弹层。

现在两个弹层的行都套在 `AppShapes.Card` 的圆角卡里，
分割线左缩进（`DIVIDER_INSET = 56dp`，和文字对齐，不顶到行首），
最后一行不画线 —— 否则会和卡片自己的下边缘叠成两条。

## 2.5 两个弹层的行长得像，但**不是同一个东西**

- 「找分组」弹层：**单选**，行尾 `Check` 表示当前生效的（同 `RankingBoardSheet`），
  点一行 = 选中并关闭。
- 多选弹层：**多选**，行首 `Checkbox`（`onCheckedChange = null`，整行是唯一点击目标，
  同下载页的多选行），底部有「保存」。

指示物的位置就是它们的区别：`Check` 在尾 = 点完就走，`Checkbox` 在首 = 还要确认。

## 2.6 「默认」在三个地方**长得不一样**，这是对的

| 位置 | 形态 | 理由 |
|---|---|---|
| 常驻条 | 普通胶囊 | 它就是个筛选项（= 不筛），和别的胶囊同一个动作 |
| 「找分组」弹层 | 行，有 `Check`，**没有 `⋯`** | 没有可管理的东西，这个不对称正好说明它动不了 |
| 多选弹层 | **一句说明文字** | 它当不成选项：勾不动也不该被勾，摆成勾选行会在一排可勾的选项里混一个点不下去的 |

## 2.7 ⚠️ 底部两个按钮**都要 `weight(1f)`**

第一版只给「保存」加了权重，结果是一个通栏大按钮旁边挤着一个文字小按钮。
一个是主操作、一个是取消，尺寸差这么远读不出层级，只像没做完。
`DownloadsScreen.SelectionActions` 也是这么摆的。

---

# 三、长按

## 3.1 ⚠️ 必须用「没有 `onClick` 的 Surface + `combinedClickable`」★

M3 的可点击 `Surface` / `IconButton` **没有长按槽位**，而在它们外面再套一层
`combinedClickable` 是**不行的** —— 内层 `clickable` 会先把事件吃掉，
长按要么不触发、要么和点击一起触发两次。

所以 `AlbumCard` / `AlbumRow` / `FavoriteToggle` 都改成：不带 `onClick` 的
`Surface` / `Box` + 自己挂 `combinedClickable`，并且 **`clip` 必须在
`combinedClickable` 之前**，否则方形水波纹会盖在圆角外面。
这条路径 `SearchHistoryBlock.HistoryChip` 已经趟过并真机验过，照抄即可。

⚠️ 往 `AlbumGrid` / `AlbumList` 里透传时写
`onAlbumLongClick?.let { cb -> { cb(album) } }`，
**不要**写 `?.let { { it(album) } }` —— 内层的隐式 `it` 会覆盖外层的，
编译通过但调的是别的对象。

## 3.2 长按的三个落点，都接了

- **作品卡片 / 列表行**（书架收藏 tab）→ 打开多选弹层
- **详情页的 ♥** → 同上
- **阅读器的 ♥** → 同上
- **条上的用户胶囊** → 重命名 / 删除菜单（照 `SearchHistoryBlock`「点重搜、长按删」的惯例）；
  「默认」长按无反应

## 3.3 「＋新建分组」在两个弹层里的时机不一样

- **「找分组」弹层**：建完**立刻落库**，因为它是「即时动作」的弹层（点一行就选中并关闭）。
- **多选弹层**：建的是**待落库**的名字，点「保存」时才和勾选**同一个事务**写入
  （见 `LibraryDao.setGroups`）。这个弹层整体是一次「编辑会话」，有取消键 ——
  取消不该留下半个空分组。

---

# 四、其余刻意的决定

## 4.1 分组名**不脱敏**

工作场合模式那条线划在「API 抓来的内容」上（标题、封面、简介、页图）。
分组名是**用户自己敲的**，不在那条线内。另外两个理由更直接：

- `maskedTitle` 是按 albumId 生成「作品 #id」的，套到分组上会渲染成「分组 #3」 ——
  分组就分不出来了，功能本身就废了；
- 那等于把用户刚输入的字又糊回去给他看。

## 4.2 ⚠️ 弹层里的可滚动区**必须显式限高** ★

`RankingBoardSheet` 的注释把崩溃归咎于 `LazyColumn`，**其实是约束的锅**：
本 App 的 `ModalBottomSheet` 给内容的是**无限高约束**，而 `LazyColumn` 和
`Modifier.verticalScroll` 走的是同一个 `checkScrollableContainerConstraints`
（`require(maxHeight != Infinity)`），两者都会崩。

`GroupSheetParts.GroupScroll` 用 `Modifier.heightIn(max = groupScrollMaxHeight())` 把
约束收住。**`heightIn` 必须写在 `verticalScroll` 之前** —— 调用方传的 modifier
在链最外层，先于内部的可滚动节点测量。

高度上限 0.5 屏（本机约 400dp），一行约 52dp → 一屏约 8 行。
`GROUP_SEARCH_THRESHOLD = 8` 就是从这个数推出来的：从第 8 个分组开始列表才需要滚。

## 4.3 删除正在筛选的那个分组时要退回「默认」

`ShelfViewModel.deleteGroup` 里先重置 `_selectedGroupId`，再删库。
不重置的话列表会一直空着，条上还停在一个已经不存在的分组上。

## 4.4 ⚠️ 换分组必须重建滚动 state

`ShelfScreen.ShelfTab` 里两个 `LazyState` 用的是 `remember(scrollKey)`，
`scrollKey` 在收藏 tab 上传 `selectedGroupId`。

不重建的话，从「默认」（可能几百条）切到某个只有 3 条的分组时，
`firstVisibleItemIndex` 还是旧分组的 —— 新列表一进去就被顶到中段，甚至直接触发加载更多。
同一件事在 `AlbumListPane` 里也是显式回顶处理的。

浏览记录 tab 传 `null`（不重建），所以换视图模式时的位置保持不受影响。

## 4.5 分组名校验是**纯函数**

`GroupNameDialog.groupNameError` 抽出来进 JVM 单测（Compose 侧验不了，同 `TagBlock.fitInLines`）。
拦四种：空 / 超 12 字 / 叫「默认」/ 重名。**「默认2」「默认本」不算保留字** ——
只有完全相等才拦。

---

# 五、返工记录

这个功能的界面改了三版，把每一版的判断错误记下来，免得以后又做回去。

## 第一版：行式列表

**问题**：行裸铺在弹层底色上（没容器），「保存」通栏而「取消」是个小字按钮。

**根因**：把 `RankingBoardSheet` 抄了一半 —— 抄了行的排布，没注意到它整块坐在弹层
自己的表面上、且没有按钮行；也没意识到 `SettingsCard` 那条「行必须有容器」的规矩
同样适用于弹层。按钮那个纯粹是只给一个加了 `weight(1f)`。

## 第二版：胶囊堆（两个弹层都是）

**问题**：被否了 —— 「分组多了找不到」、「胶囊点不准」、「换行参差不齐」。

**根因**：把三件不同的事压给了同一个控件。胶囊适合「少数、快切」，
不适合「几十个里找一个」（二维铺开没有固定扫描路径）或「在 N 个里挑几个」
（32dp 视觉高度、相邻又近，分组名只差一两个字时点歪了看不出来）。

胶囊解决的是**行宽被短名字浪费**的问题，而那个问题只在第一版里存在 ——
换回行式 + 装进卡片之后，它本来就不是问题了。

## 第三版（当前）：按动作分形态

常驻条负责快切（胶囊是对的，那里只有一行、数量少、动作是切换），
弹层负责找与管（行 + 搜索），多选弹层负责挑（行 + 勾选框）。
**同一个控件不必同时擅长三件事。**

另外补上一条第一版的漏项：**阅读器的 ♥ 一开始没给长按**（当时的理由是顶栏是自动隐藏
浮层、长按没有可发现性）。实际上三处 ♥ 用同一个 `FavoriteToggle`，
只给两处接上反而更奇怪 —— 现在三处都接了。

---

# 六、非目标

- **筛选不持久化**。每次进书架都从「默认」开始。视图模式的 DataStore 持久化不动 ——
  两者是两回事。
- **多选弹层里不能重命名 / 删除分组**。那边只负责「勾选 + 顺手新建」，
  管理全在「找分组」弹层（行尾 `⋯`）和条上的长按菜单里。
- **不按「最近使用」排序分组**（理由见 2.3）。

---

# 七、验证

`./gradlew testDebugUnitTest` 通过（159 个，含 `WorkSafeGuardTest`）。
新增 `FavoriteGroupsTest`（11 个，覆盖两个纯函数）与 `GroupNameValidationTest`（7 个）。

两个弹层 + 常驻条都**不出现**任何作品标题，所以守卫的白名单没有变长。

**迁移已真机验过**（清单 A1 ✅）。本机原本就装着一个 v2 的库、带真实数据，
覆盖安装 v3 之后对了一份：

| | 装前（v2） | 装后（v3） |
|---|---|---|
| `user_version` | 2 | **3** |
| `favorite_groups` / `favorite_group_members` | — | 已建 |
| `albums` / `favorites` / `reading_progress` / `browse_history` / `downloads` | 42 / 2 / 20 / 42 / 3 | 一模一样 |

出现 `sqlite_sequence` 说明 `favorite_groups.id` 的 `AUTOINCREMENT` 建对了 ——
那正是最容易抄错的那一句。

真机验收剩下的部分见 [`checklists/favorite-groups.md`](../checklists/favorite-groups.md)。
其中 **B2（取消收藏不留分组归属）** 仍是硬门槛：错了纯 JVM 测试看不出来。

---

# 八、踩到的坑

## Room 的 `PRIMARY KEY` 有两种形状

`autoGenerate = true`（`favorite_groups.id`）会把 `PRIMARY KEY AUTOINCREMENT`
**内联进列定义**且**不再输出**独立的 `PRIMARY KEY(...)` 子句；
`primaryKeys = [...]`（`favorite_group_members`）则生成独立子句。

`MIGRATION_1_2` 里的 `downloads` 是**后一种**（`aid` 不是自增的），照着它抄
`favorite_groups` 会在**首次打开数据库时**抛 `Migration didn't properly handle` ——
编译期发现不了，装机才崩。

规矩还是那条：先改实体 → 跑一次 `./gradlew :app:kspDebugKotlin` →
从 `app/schemas/.../3.json` 的 `createSql` 逐字抄。
