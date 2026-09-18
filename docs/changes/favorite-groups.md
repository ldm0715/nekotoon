# 收藏分组

> 2026-09-18 · 收藏页加分组筛选，长按作品或 ♥ 可加入多个分组；DB v2 → v3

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
| `ui/shelf/ShelfScreen.kt` | 收藏 tab 左侧筛选按钮；`ShelfTab` 加 `onAlbumLongClick` 与 `scrollKey` |
| `ui/shelf/FavoriteGroupSheet.kt`（新） | 筛选 + 管理的弹层 |
| `ui/common/FavoriteGroupPickerSheet.kt`（新） | 长按作品后的多选弹层 |
| `ui/common/GroupNameDialog.kt`（新） | 取名/改名弹层 + 抽出来的纯函数校验 |
| `ui/common/GroupSheetParts.kt`（新） | 两个弹层共用的标题、分割线、搜索框、胶囊、限高、按钮行 |
| `ui/common/AlbumActions.kt` | `FavoriteToggle` 加 `onLongClick` |
| `ui/common/AlbumGrid.kt` / `AlbumList.kt` | 卡片/行加 `onLongClick` |
| `ui/detail/DetailScreen.kt` / `DetailViewModel.kt` | 长按 ♥ 开分组弹层 |
| `ui/reader/ReaderScreen.kt` / `ReaderChrome.kt` / `ReaderViewModel.kt` | 同上 |

---

## 刻意的决定

### 1. 「默认」是**虚拟分组**，不是表里的一行 ★

它就是「全部收藏」这个集合本身：`favorite_groups` 里没有它，
`LibraryRepo.buildGroupItems` 每次都把它合成在第一位，判据是 **`id == null`**。

换来的好处是三处：

- **迁移不用补数据**。两张新表都是纯新增，不需要「给每个用户建一个默认分组」那一趟。
- **不存在「默认分组被删掉」这个状态**。没有那个实体，就没有那个非法态要处理。
- **不需要再加一个「全部」条目**。「默认」本身就是全部，再加一个就是同义词。

代价是「离开默认」这件事只能由取消收藏完成 —— 这其实是对的，它就是同一个动作。

### 2. 不加外键，改用显式 `@Transaction`

级联删除要靠 `PRAGMA foreign_keys = ON` 才生效，那是 Room 的**隐式运行时行为**。
而本项目单测是纯 JVM、没有 Room / Robolectric 基建 —— 级联哪天失效，没有任何测试会发现。
`LibraryDao` 里那两个显式的 `@Transaction` 方法（`setFavorite` / `setGroups`）是能读的代码，
也和文件里既有的 `recordViewed` / `setFavorite` 是同一套写法。

### 3. ⚠️ 取消收藏必须同事务清掉分组归属 ★

```kotlin
deleteFavorite(aid)
deleteMembershipsOfAlbum(aid)   // ← 少了这行就出 bug
```

否则「取消收藏 → 再收藏」会把这本**悄悄放回它原来所有的分组里**，而用户以为早就退出了。
这是本功能唯一一处真正的正确性风险，而且纯 JVM 测试抓不到它（没有 Room 基建），
只能真机手测 —— 见验收清单 **B2**。

### 4. 成员表**不存 `addedAt`**，排序统一走 `favorites.addedAt`

分组列表是收藏列表的子集，同一本作品在「默认」和各个分组里的相对位置因此一致 ——
给它加个分组不会让它在某个列表里突然换位置。

副作用正好是好的：`setGroups` 退化成「全删全插」，顺带绕开了 Room 把空列表展开成
`IN ()` 的语法错（那个坑只在「删掉不在名单里的成员」这种写法下才会踩到）。
`insertMemberships(emptyList())` 是空操作。

### 5. 筛选在**内存里**做，不另开「按分组查收藏」的 SQL

收藏列表本来就是全量加载的（`ShelfScreen` 把全部 `ShelfRow` 映射成 `AlbumBrief`），
所以分组筛选只是在它上面加一层 `filter`。省掉三条 SQL、一个索引，
更重要的是 `favorites` 用 `combine` 而不是 `flatMapLatest` ——
**换分组只是换一个谓词，不重新订阅查询，也就不会先闪一帧上一组的列表**。

`WhileSubscribed(5_000)` 的理由不变：上游那几条 Room 查询仍然是激活查询，
只在有人订阅时活着。

### 6. ⚠️ 长按必须用「没有 `onClick` 的 Surface + `combinedClickable`」★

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

### 7. 分组名**不脱敏**

工作场合模式那条线划在「API 抓来的内容」上（标题、封面、简介、页图）。
分组名是**用户自己敲的**，不在那条线内。另外两个理由更直接：

- `maskedTitle` 是按 albumId 生成「作品 #id」的，套到分组上会渲染成「分组 #3」 ——
  分组就分不出来了，功能本身就废了；
- 那等于把用户刚输入的字又糊回去给他看。

### 8. ⚠️ 弹层里的可滚动区**必须显式限高** ★

`RankingBoardSheet` 的注释把崩溃归咎于 `LazyColumn`，**其实是约束的锅**：
本 App 的 `ModalBottomSheet` 给内容的是**无限高约束**，而 `LazyColumn` 和
`Modifier.verticalScroll` 走的是同一个 `checkScrollableContainerConstraints`
（`require(maxHeight != Infinity)`），两者都会崩。

`Modifier.heightIn(max = groupScrollMaxHeight())` 把约束收住即可，
**且必须写在 `verticalScroll` 之前**（调用方传的 modifier 在链最外层，
先于内部的可滚动节点测量）。

用 `heightIn` 而不是 `CategoryPickerSheet` 那种写死的 `height`：短列表就该是短弹层。

### 9. 分组用**可换行的胶囊堆**，不是一行一个

分组名是一两个词的东西（「本子」「待读」「还没看」），一行摆一个太浪费：
20 个分组要滚三屏，而且名字短、行又宽，视觉上全是空。

胶囊的几何直接沿用 `ListToolbar.ChipButton`（视觉 32dp / 触达 48dp /
`AppShapes.Chip` / `labelLarge`），和 App 里另外两处胶囊堆（搜索历史、详情页标签）
是同一副长相。选中态用 `secondaryContainer` —— 全 App 的「条件生效中」token。

胶囊宽度上限 240dp，**是从 `MAX_GROUP_NAME`（12 个字）倒推的**：
12 个汉字在 `labelLarge` 下约 168dp，加上勾选图标、计数和左右内边距刚好 230dp 出头。
上限之外就换行 —— 长名字占满一整行是对的，不该为了塞下第二个而把它截断。

数量只出现在**筛选弹层**：多选弹层里勾一下就过期了，而它又不是选择时需要的信息。

搜索框的出现阈值也随之从 8 提到 **12**：胶囊堆一屏约放得下 20 个，
但「扫」的成本随数量涨得比「滚」快，12 个约三行，还是一眼能扫完。

### 10. 分组的管理入口是**长按胶囊**

照 `SearchHistoryBlock` 的惯例（那边是「点重搜、长按删单条」）。给每个胶囊尾巴
挂个 `⋯` 会让它宽一截，而且紧挨着「点一下 = 选中」的触达区，手指一偏就从筛选
变成管理 —— 而管理里有删除。

菜单用 `DropdownMenu`（全 App 第一个），每个胶囊各包一层 `Box` 当锚点 ——
整堆共用一个锚点的话，20 个胶囊时菜单会飘在离手指很远的地方。

### 11. 「默认」在两个弹层里**长得不一样**，这是对的

- **筛选弹层**：它是个**选项**（= 不筛），和其他胶囊是同一个动作 → 也是胶囊，
  只是长按弹不出菜单（没有可管理的东西）。
- **多选弹层**：它当不成选项 —— 勾不动、也不该被勾。摆成胶囊会在一排可点选的
  分组里混一个点不下去的，而且它的「选中」含义和别的分组根本不同 →
  拆成一句说明文字，胶囊区就是纯粹的可选分组。

### 12. ⚠️ 底部两个按钮**都要 `weight(1f)`**

第一版只给「保存」加了权重，结果是一个通栏大按钮旁边挤着一个文字小按钮。
一个是主操作、一个是取消，尺寸差这么远读不出层级，只像没做完。
`DownloadsScreen.SelectionActions` 也是这么摆的。

### 13. 「＋新建分组」在两个弹层里的时机不一样

- **筛选弹层**：建完**立刻落库**，因为它是「即时动作」的弹层（点一下就选中并关闭）。
- **多选弹层**：建的是**待落库**的名字，点「保存」时才和勾选**同一个事务**写入。
  这个弹层整体是一次「编辑会话」，有取消键 —— 取消不该留下半个空分组。

### 14. 删掉正在筛选的那个分组时要退回「默认」

`ShelfViewModel.deleteGroup` 里先重置 `_selectedGroupId`，再删库。
不重置的话列表会一直空着，筛选按钮上还挂着一个已经不存在的名字。

### 15. ⚠️ 换分组必须重建滚动 state

`ShelfScreen.ShelfTab` 里两个 `LazyState` 用的是 `remember(scrollKey)`，
`scrollKey` 在收藏 tab 上传 `selectedGroupId`。

不重建的话，从「默认」（可能几百条）切到某个只有 3 条的分组时，
`firstVisibleItemIndex` 还是旧分组的 —— 新列表一进去就被顶到中段，甚至直接触发加载更多。
同一件事在 `AlbumListPane` 里也是显式回顶处理的。

浏览记录 tab 传 `null`（不重建），所以换视图模式时的位置保持不受影响。

---

## 非目标

- **筛选不持久化**。每次进书架都从「默认」开始。视图模式的 DataStore 持久化不动 ——
  两者是两回事。
- **多选弹层里不能重命名 / 删除分组**。那边只负责「勾选 + 顺手新建」，
  管理全在筛选弹层的长按菜单里。

---

## 返工记录：第一版的分组弹层

第一版做出来被否了，三处问题都记在这儿，免得以后又做回去：

| 问题 | 根因 | 改法 |
|---|---|---|
| 分组一行一个，名字短、行宽，全是空 | 照抄了 `RankingBoardSheet` 的行式列表，没意识到分组名比榜单名短得多、数量却可能多得多 | 换成可换行的胶囊堆（§9） |
| 「保存」通栏、「取消」是个小字按钮，读不出层级 | 只给「保存」加了 `weight(1f)` | 两个都加（§12） |
| 搜索框贴着分割线 | `GroupSearchField` 自己只带下边距，上边距指望调用方补，而调用方没补 | 弹层正文抽成 `GroupSheetBody`，统一 `vertical = 16dp` + 子项 `spacedBy(md)` |

还有一条不算「丑」但算漏的：**阅读器的 ♥ 一开始没给长按**（当时的理由是顶栏是
自动隐藏浮层、长按没有可发现性）。实际上三处 ♥ 用同一个 `FavoriteToggle`，
只给两处接上反而更奇怪 —— 现在三处都接了。

---

## 踩到的坑

### Room 的 `PRIMARY KEY` 有两种形状

`autoGenerate = true`（`favorite_groups.id`）会把 `PRIMARY KEY AUTOINCREMENT`
**内联进列定义**且**不再输出**独立的 `PRIMARY KEY(...)` 子句；
`primaryKeys = [...]`（`favorite_group_members`）则生成独立子句。

`MIGRATION_1_2` 里的 `downloads` 是**后一种**（`aid` 不是自增的），照着它抄
`favorite_groups` 会在**首次打开数据库时**抛 `Migration didn't properly handle` ——
编译期发现不了，装机才崩。

规矩还是那条：先改实体 → 跑一次 `./gradlew :app:kspDebugKotlin` →
从 `app/schemas/.../3.json` 的 `createSql` 逐字抄。

### 验证

`./gradlew testDebugUnitTest` 通过（159 个，含 `WorkSafeGuardTest`）。
新增 `FavoriteGroupsTest`（11 个，覆盖两个纯函数）与 `GroupNameValidationTest`（7 个）。

两个弹层文件里**不出现**任何作品标题，所以守卫的白名单没有变长。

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
