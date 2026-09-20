# 列表封面加「已收藏 / 已缓存 / 加入队列」角标

## 背景

之前本地状态是**看不见的**：分类页 / 搜索页 / 排行榜 / 首页推荐 里的每一张卡片，
看不出「这本我已经收藏了」「这本已经下完了、能断网读」。
唯一能看到的地方是详情页顶栏那两个图标 —— 而那要求你先点进去。

`AlbumBrief` 一个本地状态字段都没有（`favs` 是服务端的**点赞数**，
不是「我收藏了没有」），所以角标的数据只能从 Room 来。

> **2026-09-20 补**：还差一档 —— 「这本我已经**加入下载队列**了」。
> 队列和已缓存**共用右上角同一个位置**（两者互斥：`status != 'DONE'` vs `= 'DONE'`），
> 用两种图标区分。见文末「补记」一节。

## 改了什么

- 新增 `LibraryIds` + `LocalLibraryIds`（`ui/common/LibraryIds.kt`），
  在 `AppNav` 和 `LocalWorkMode` 同一个 `CompositionLocalProvider` 里提供。
- `AlbumCover` 加 `favorite` / `cached` / `queued` / `badgeSize` 参数，
  在封面 `Box` 内右上角画角标。**默认全部不显示**，所以其它调用点一行没改。
- `AlbumCard` / `AlbumRow` 读 `LocalLibraryIds` 并按 `album.id` 命中后传给封面。
- 新增三条只读查询 + repo 封装（见下）。

## 为什么数据源是新写的一条 SQL

**没有复用 `observeFavorites()` / `observeDone()` / `observeQueue()`，这是这次改动里最要紧的一条。**

| 现成的 Flow | 为什么不能直接用 |
|---|---|
| `LibraryRepo.observeFavorites()` | SQL 是 `favorites JOIN albums LEFT JOIN reading_progress LEFT JOIN browse_history`。Room 的失效追踪看的是**语句引用了哪些表** —— 后两张也算，于**每写一次阅读进度它就重新发射一次**。接进列表页的后果是「从阅读器退回列表，整页重组」 |
| `DownloadRepo.observeDone()` | 返回整行实体（title / cover / bytes 全带上），而这里只要一个命中判断。更要命的是 `downloads` 表**每下完一页就写一次** `doneCount`，同样高频发射 |
| `DownloadRepo.observeQueue()` | 同上，而且带 `CASE` 排序、返回整行 |

所以新加：

```sql
SELECT aid FROM favorites                        -- LibraryDao.observeFavoriteIds
SELECT aid FROM downloads WHERE status = 'DONE'  -- DownloadDao.observeDoneIds
SELECT aid FROM downloads WHERE status != 'DONE' -- DownloadDao.observeQueuedIds
```

三条都只读**一张表**，`aid` 也就是主键，代价可以忽略。

repo 那层再包一次 `map { it.toSet() }.distinctUntilChanged()`。
⚠️ `distinctUntilChanged()` 在下载那条上是**必需的，不是优化**：
`downloads` 每下一页写一次，Room 就推一版新 `List`，而映射出的 `Set` 从头到尾没变 ——
不挡掉的话，一本 495 页的书在整个下载过程中会让所有列表卡片的角标重组 495 次。

## 为什么走 `CompositionLocal` 而不是像 `imgDomains` 那样一层层传

`imgDomains` 是**每屏配置**（这一屏用哪几个图片域名），来源各不相同；
本地收藏 / 缓存是**全 App 一份的状态**，和 `LocalWorkMode` 同类，来源只有本地库。

传的话要动三个 Screen + `AlbumListPane` + `AlbumGrid` + `AlbumList` + `ShelfTab` +
`RecommendPane`，还得把 `HomeViewModel` 的 factory 从 `BrowseRepo` 改成整个 `container`。
为一个角标付这些不值。

⚠️ `collectAsStateWithLifecycle` 上面那层 `remember(container) { combine(...) }` 是必须的：
`combine` 每次调用都返回**新的 Flow 实例**，而 `collectAsStateWithLifecycle` 是按 Flow
实例做 key 的 —— 不 remember 的话每次重组都会重启一次收集。

## 角标长什么样

`badgeSize` 的圆 + `Color.Black.copy(alpha = 0.55f)` 底 + 白色图标（`badgeSize * 0.62f`）。

**底那层半透明黑是必须的**：封面是任意一张图，纯白图标压在浅色封面上会消失。
用固定的黑而不是主题色，是因为它压的是**图片**不是界面 ——
深浅色主题下看到的是同一张图，角标就该是同一个样子。

默认 22dp（网格卡片封面约 115dp 宽）；**列表视图的 `AlbumRow` 传 16.dp** ——
缩略图只有 72dp 宽，22dp 的两个角标并排（22+4+22=48dp）会占掉三分之二。

角标**不画空位**：没收藏就不占宽。用占位保持对齐的话，
一张什么都没有的封面右上角会挂一块看不见的空隙，反而更怪。

右上角最多同时出现**两个**：♥（已收藏）在最左，然后是**下载角标**。
下载角标那一个位置由 `cached` 与 `queued` **共用** —— 见「补记」。

## 刻意的取舍

1. **书架「收藏」tab 不显示 ♥ 角标**（走 `showFavoriteBadge = false`）。
   那一列每一本都是收藏过的，♥ 在那里是纯噪声，还会盖住 72dp 缩略图的右上角。
   下载角标不受这个开关管 —— 「这本下没下过」在收藏列里仍然有信息量。
2. **「已缓存」tab 和下载页的封面不加角标**。前者整列都是已缓存、后者整列都是未下完，
   两种都是恒定状态，角标没有信息量。`AlbumCover` 的参数默认关闭，所以这两处没改
   —— **不是**因为对应那一档角标不存在（列表页上是有的，见「补记」）。

## 补记（2026-09-20）：加入队列角标

目标里还有一档从来没画出来过：「这本我**已经加入下载队列**了」。
原来只有 `favorite` / `cached` 两个参数，加进队列的书在列表上**一个标记都没有**。

### 语义直接沿用 DAO 里现成的划分

`DownloadDao.observeQueue()` 的 KDoc 早就把这个心智模型写死了：

> 下载页的队列：**所有还没下完的**。下完的从这一页消失，去书架「已缓存」那一栏 ——
> 队列会自己排空，**这也是「加入队列」这个心智模型的自然结果**。

所以两个集合**互斥且互补**，正好就是「共用右上角一个位置」：

| 集合 | SQL | 角标 |
|---|---|---|
| `cached` | `status = 'DONE'` | ⬇✓ `Icons.Filled.DownloadDone`，「已缓存」 |
| `queued` | `status != 'DONE'` | ⬇ `Icons.Filled.Download`，「已加入队列」 |

⚠️ **`queued` 必须是 `status != 'DONE'` 这个全集，不能收窄成 `IN ('QUEUED', …)`。**
收窄的话 `RUNNING` / `PAUSED` / `FAILED` 的书会落到「两个都不命中」——
而这两个角标共用同一个位置，用户看到的就是**这本书一个标记都没有**，
凭空多出一批「状态不明」的书。

### 改动

- `DownloadDao.observeQueuedIds()` + `DownloadRepo.observeQueuedIds()`
  （同样带 `distinctUntilChanged()`，理由同已缓存那条）。
- `LibraryIds` 加第三个集合；`AppNav` 的 `combine` 从两条 flow 变三条。
- `AlbumCover` 加 `queued` 参数，与 `cached` **同一位置、`else if`**。
- `AlbumCard` / `AlbumRow` 各加一行 `queued = album.id in ids.queued`。

### 已知的观察点

列表视图里角标只有 **16dp**（图标约 10dp），⬇ 与 ⬇✓ 在这一档**可能小到分不出来**。
真分不出来的话，正解是给「加入队列」换一个差异更大的图标（或给角标加色调），
**不是**把它挪到别的位置 —— 两者仍然必须共用一个位置。

## 别踩回去

- **不要把数据源换回 `observeFavorites()` / `observeDone()` / `observeQueue()`。** 理由见上表。
- **不要删 repo 那几处 `distinctUntilChanged()`。** 表现是「下载时整个列表每页闪一下」，
  很难和别的原因区分开。
- **`LocalLibraryIds` 的 `remember(container) { combine(...) }` 不能去掉 `remember`。**
- **角标必须画在 `AlbumCover` 的 `Box` 里。** 让调用方在外面再包一层 Box 的话，
  迟早有一个调用点忘了裁剪或忘了置顶，角标就会跑到封面外面 / 被图盖住。
- **`AlbumCover` 是封面唯一入口，`WorkSafeGuardTest` 会拦新的 `AsyncImage`。**
  加角标不要引入新的图片加载路径。
- **`cached` 与 `queued` 必须 `else if`，不能写成两个 `if`。** 两者本来就互斥，
  拆成两个 `if` 等于在赌数据不会同时成立 —— 真出现会并排挂两个角标、把右上角撑开。
- **`observeQueuedIds()` 的 `where status != 'DONE'` 不能收窄。** 见「补记」。

## 验收清单

**通过的样子：**

1. 分类页 / 搜索页 / 排行榜 / 首页推荐，**网格和列表两种视图**都能看到角标。
2. 没收藏也没下载的书：**右上角什么都没有**（不是空圆圈）。
3. 详情页点 ♥ → 返回列表，那张卡片右上角出现 ♥，不用刷新。
4. **下载角标的三档要分得清**：从没下过 → 什么都没有；**加入了队列**（含暂停、失败）→ ⬇；
   **下完了** → ⬇✓。三者互斥，右上角永远只有一个下载角标。
5. 取消收藏 → ♥ 消失，下载角标还在（两个角标互不影响）。
6. 书架「收藏」tab 没有 ♥；「浏览记录」tab 有 ♥ 和下载角标。
7. 工作场合模式切到「不出图」，封面变成 `#id` 时角标仍在正常位置。
8. 列表视图里两个角标并排时没有超出一张 72dp 缩略图的宽度。
9. 把一本正在下载的书**暂停**、或者让它**失败** → 列表上它仍然是 ⬇（不会变成"什么都没有"）。

**失败的样子：**

- 下载过程中列表频繁闪动 / 掉帧 → repo 层的 `distinctUntilChanged()` 被删了。
- 阅读时从阅读器退回列表，整个列表重组一次 → 数据源换成了 `observeFavorites()`。
- 浅色封面上看不见 ♥ → 半透明黑底被去掉了。
- 角标被封面圆角切掉一角 → 画到了 `Box` 外面，或 `padding(Spacing.xs)` 被删了。
- 列表行的角标大得盖住半个封面 → `AlbumRow` 没传 `badgeSize = 16.dp`。
- 书架「收藏」tab 每张卡都有 ♥ → `showFavoriteBadge = false` 没接上。
- 收藏 / 取消收藏后列表不更新 → `remember(container) { combine(...) }` 的
  `remember` 被去掉，收集被反复重启。
- **某本书右上角一个标记都没有、但它在下载页里明明在** → `observeQueuedIds()` 的 SQL
  被收窄成了 `IN ('QUEUED', …)`，`RUNNING` / `PAUSED` / `FAILED` 掉出了集合。
- **同一本书右上角并排两个下载角标** → `cached` / `queued` 的 `else if` 被改成了两个 `if`。
