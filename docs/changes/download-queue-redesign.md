# 下载系统重构：任务队列 + 独立下载页

> 前情：[`phase-6-downloads-offline.md`](phase-6-downloads-offline.md) 把下载做通了（WorkManager
> 整本下载、应用私有目录、断网阅读）。这一篇改的是**它长在界面的样子**，以及
> 「加入队列」和「开始下载」在语义上的分离。

## 为什么要改

下载的**引擎**（`DownloadScheduler` / `DownloadWorker` / `DownloadRepo` 三层）从一开始就是对的，
问题全在 UI。三处具体的混乱：

1. **详情页那个下载按钮是个状态机。** `DownloadBlock` 一个 `SecondaryButton` 扛了
   6 种文案（`下载整本` / `排队中…（点按暂停）` / `下载中 x / y（点按暂停）` /
   `继续下载（x / y）` / `已下载 N 页 · 去书架看` / `重试下载`），外加进度条、
   一个「取消下载」文字按钮、和失败原因。它和「开始阅读」并排，尺寸还一样大 ——
   用户看不出该点哪个。
2. **书架第三 tab 把两件事混在一个列表里。** 「缓存下载」同时装着「下到 37% 的任务」
   和「已经下完、点开就能读的内容」。同一个列表，点一下的行为看状态而定。
3. **没有排队。** 点下载就立刻 `enqueue` 进 WorkManager 开跑，用户既不能「先攒一批再下」，
   也没法控制同时下几本 —— 而 `HttpClients.DOWNLOAD_MAX_CONCURRENT` 只有 2，
   多出来的全堵在信号量上。

## 改成了什么

职责拆成三块，一处一个：

| 位置 | 职责 |
|---|---|
| 详情页右上角小图标 | 纯开关：在队列里没有 / 加进去 / 移出来。不显示进度。 |
| 底部导航新增「下载」tab | **队列**：只列未下完的，带全部开始 / 全部暂停和多选批量操作 |
| 书架第三 tab（改名「已缓存」） | 只列下完的，纯浏览 + 单条删除 |

核心语义变化：**加入队列 ≠ 立刻下载**。加入只写一行 `PAUSED` 记录，用户到下载页点「开始」才真跑。

### 下载页为什么没有分栏

第一版做的时候给下载页加了「已下载 / 未下载」两个筛选按钮，写到一半发现是多余的：
**这一页就是队列，队列里只该有待下载的东西。** 下完的从队列消失、进书架的「已缓存」——
两边数据源正好互补（`observeQueue()` 是 `status != 'DONE'`，`observeDone()` 是 `= 'DONE'`），
不重不漏。留着分栏等于给自己出一个永远空一半的选择题。

所以 `DownloadFilter` / `applyFilter` 那一套没进最终版。筛选按钮腾出来的位置正好给了
「全部开始 / 全部暂停」—— 它们管整条队列，和列表项的层级不一样，塞进头部块会和标题抢。

顺带，多选里那个「加入下载队列」也跟着改名成「开始下载」：队列里每一条**本来就在队列里**，
「加入队列」在那儿是句废话。

---

## 一、状态语义：复用 `PAUSED`，不加枚举值

「等待下载」和「已暂停」对用户是同一句话 —— 都表示「它没在跑，等你发话」。
所以**不新增 `WAITING`**，直接让 `PAUSED` 承担两种来源：

- 用户刚在详情页点了「加入队列」，一个字节都没下
- 跑到一半被暂停（或者被系统回收）

`QUEUED` 的含义随之收紧：**它不再是「已入队」，而是「已开始、等 WorkManager 调度或等并发坑位」**。
`CANCELLED` 不再产生新值（枚举留着是为了老数据）。

> ⚠️ **「加枚举值不需要 DB 迁移」是对的，但别因此就觉得可以随便加。**
> 列是 TEXT，Room 存 `enum.name`，schema 里没有白名单 —— 加值确实不用 `Migration`。
> 真正不能加的理由是：**用户降级回旧版本时 `valueOf("WAITING")` 会抛异常，
> Room 那条 `Flow` 直接崩**。`DownloadStatus` 的 KDoc 按这个理由写的。

### 不用 `markQueued`

原来的 `DownloadRepo.markQueued` 是**整行重建的 upsert**，拿它做「加入队列」会把一本
`DONE` 的书打回 `QUEUED`、`bytes` 归 0 —— 它随即从书架的「已缓存」里消失，而文件还在磁盘上。

新加的三条 DAO 方法都是**只改需要的列的条件 UPDATE**：

| 方法 | 条件 | 用途 |
|---|---|---|
| `markPendingIfIdle` | `NOT IN ('DONE','QUEUED','RUNNING')` | 加入队列。已下载的跳过这条就是实现处 |
| `markQueuedById` | `IN ('PAUSED','FAILED','CANCELLED')` | 单本开始 |
| `requeueAllPending` | `IN ('PAUSED','FAILED','CANCELLED')` | 全部开始 |

「已下载的直接跳过」**落在 DAO 的条件里，不在 UI 判断里** —— UI 判断到写入之间
状态会变，那种过期结论正是旧代码出问题的路子。

---

## 二、并发准入：`pump` + 内存坑位

WorkManager 对每个 unique work 是并发跑起来的（每 aid 一个），所以并发上限得在应用层加。

```
pump():  while 没占满 MAX_CONCURRENT:
             从 DB 取一条 QUEUED（跳过已在 inFlight 的）
             先写进 inFlight，再 enqueueUniqueWork
```

`MAX_CONCURRENT = 1` —— **严格串行，一本下完才轮到下一本**。这是产品语义不是性能取舍：
「队列」就该一条一条过，同时跑几本会让「排队中」这个状态变得没有意义，用户看不出轮到谁了。

别和 `HttpClients.DOWNLOAD_MAX_CONCURRENT`（2）搞混：那边是**每个请求**的 permit 上限，
提取自官方 `dl_conc_v1`，是照抄的安全天花板；这边是**同时几本**。串行时那个信号量
只用得到一半，这是刻意的 —— 它是天花板，不是指标。

Worker 跑完（`Result.retry()` 除外）回调 `onWorkerFinished` 让出坑位，让位后补下一个。

### 三个必须踩对的点

**① 写状态和 `pump` 必须在同一个协程里顺序执行。**
拆成两条 `launch` 的话，`pump` 可能读到写之前的 DB，「已开始」的项永远没人给它入队 ——
**整条队列永久卡死，且没有任何报错**。所以 `pump` 是 `suspend` 而不是自己 `launch`。

**② `pump` 的临界区必须整体加锁。**
`repo.queued()` 是 suspend，`if (占满) → 挑 → 占位` 之间是读-改-写：两次并发 pump
（Worker 收尾 + 用户点开始）会各自读到空位、各自塞一本，`MAX_CONCURRENT` 直接失效。
用 `Mutex.withLock { 读 → 挑 → 先占位 → 再 enqueue }` 把整段包住。

**③ 所有取消路径都要 `await` 落地。**
`ExistingWorkPolicy.KEEP` 看到「已有未完成的工作」就把新请求丢掉。而
`cancelUniqueWork` 是**异步**的 —— 用户「暂停」后立刻点「开始」时，上一次的 cancel
可能还没落到 WorkManager 的库里，KEEP 就把新请求丢了。结果是 DB 写着「排队中」
但没有任何 work、坑位还被占着，**整条队列停摆**。
`cancelAndAwait` 等 `Operation.result` 完成之后，KEEP 看到的就是 `CANCELLED`，不会再挡。

### 已知的取舍：`inFlight` 是内存态

冷启动它必空（WorkManager 那边可能还有没跑完的），`Result.retry()` 期间坑位也不放
（放了会再放进来一本）。两条路径都可能瞬时超额 1 本 —— 可接受，因为真正的限流
在 HTTP 层的信号量上，多跑一本只是排在信号量后面。这个定位写进了 `DownloadScheduler` 的类注释。

---

## 三、修掉的既存 bug

改的过程中翻出三个和本次重构无关、但会被它放大的问题：

**① `isStopped` 早退走不到归位分支。**
`DownloadWorker` 原来在页循环里有 `if (isStopped) return Result.failure()`。这条直接
`return` 会跳过 `CancellationException` 分支，**状态永远停在 `RUNNING`**。
改之前只有冷启动的 `requeueUnfinished` 能救回来；改之后 `pump` 只捞 `QUEUED`、
`requeueAllPending` 只覆盖 `PAUSED/FAILED/CANCELLED`，这一本会**彻底卡住**。
现在改成先 `markPausedQuietly(aid)` 再返回。

**② 暂停对 `QUEUED` 不生效。**
`markPaused` 原本走的是「只认 `RUNNING`」的原子 UPDATE。但 `QUEUED` 表示
「已交给 WorkManager、还没轮到跑」—— 用户看到的是「排队中」，点暂停就该停下来。
不改的话这一条原地不动，而调度侧已经把它 cancel 了，接着 `pump` 又把它捞回来重新入队 ——
**表现为「点了暂停没反应」而且来回反复**。

于是拆成两个方法，这是本次唯一一处刻意的方法重名：

| 方法 | 条件 | 谁调 |
|---|---|---|
| `markPausedIfActive` | `IN ('QUEUED','RUNNING')` | 用户点暂停（`DownloadScheduler.pause`） |
| `markPausedIfRunning` | `= 'RUNNING'` | Worker 被停掉时的归位（**异步**） |

后者只认 `RUNNING` 是因为它的写入是异步的：可能在用户刚点完「开始」（状态已经是
`QUEUED`）之后才落到库里，那时无条件写 `PAUSED` 会把用户的操作吃掉。

**③ 删除正在下载的项会让记录和目录「复活」。**
`DownloadRepo.deleteLocal` 只删目录 + 删行。Worker 还在循环里的时候删，它下一张图会
`mkdirs()` 把目录重建出来；而走到最后那步 `markDone` 是 **upsert** —— 整行复活成
一本「已完成」的书，文件却是不全的。
现在两条防线：`DownloadScheduler.remove` **先 cancel 再删**，`run()` 的页循环里
每页查一次 `downloads.get(aid) == null`。

**④ 退避重试期间 UI 谎报「下载中」。**
`Result.retry()` 的退避起步 30 秒，这期间状态一直挂着 `RUNNING` 而实际什么都没跑。
现在 `retryLater()` 先把状态写回 `QUEUED` 再返回。

---

## 四、启动顺序：`bootstrapDownloads` 不能进 `AppContainer.init`

`App.onCreate` 里构造容器的 `init{}` 会**立刻**执行，而 `initWorkManager()` 在后面。
manifest 移除了 `androidx.startup` 的 `WorkManagerInitializer`（见 `App.kt` 的注释），
所以构造容器时 `WorkManager.getInstance(...)` 会抛 `IllegalStateException`。

改之前启动路径完全不碰 WorkManager，**这是本次新引入的坑**。所以：
`AppContainer.init{}` 里那条 `requeueUnfinished` 挪进新的 `bootstrapDownloads()`，
由 `App.onCreate` 在 `initWorkManager()` **之后**调用，两步在同一个 `launch` 里顺序执行。

---

## 五、多选的选中集：靠求交而不是靠自觉

`DownloadsUiState.selected` **永远是 `queue` 的子集**，在 `combine` 里按当前队列求交。

不这样做的话：选中项自己**下完了、从队列里消失**之后，那个 aid 还留在集合里却看不见了 ——
「删除」会删掉**屏幕外**的条目。这是这类界面最容易出的事故，而求交让它
**在构造上不可能发生**，比在「条目消失时删一次」更难写错。

删除对话框的名单同理：用**打开对话框那一刻的快照**，不读当前选中集 ——
对话框开着的时候某一条可能正好下完消失了，那样确认删除的对象会和对话框上写的不是一批。

`DownloadStatus.canStart`（`PAUSED` / `FAILED` / `CANCELLED`）是界面用来决定
「开始下载」按钮禁不禁用的，**必须和 `DownloadDao.markQueuedById` 的 `WHERE` 条件一致** ——
那处在 SQL 字符串里，编译器管不着。`DownloadStatusTest` 把这一组状态钉住了：
加新状态时它红，那时该做的是回三个 SQL 里确认新状态归哪边，而不是改断言。

---

## 六、已知的边界

- **删掉正在下载的项，可能留下一个没有 DB 记录的目录。** `cancelAndAwait` 等的是
  WorkManager 的库更新为 `CANCELLED`，此时 Worker 的协程可能还在 `fetchPage` 里，
  所以它仍有机会 `mkdirs()`。后果是几百 KB 的不可见残留，**不是正确性问题**
  （下次重新下这本时 `localPageCount` 会把它们认作已下好的页，等于续传）。
  做冷启动孤儿清理能兜住，但那样也会清掉「DB 被重建、文件还在」这种可续传的情况，
  代价不划算，不做。
- **`inFlight` 是软上限**，见上面「已知的取舍」。
- **翻页后 `PAUSED` 不再画进度条**（除非已经下了一部分）—— 它没在动，画一条停住的条
  会让人以为卡住了。

---

## 未做

- **`ui/downloads/` 真的单独建包了**（原来并进 `ui/shelf/` 的第三个 tab）。
  现在它是底部导航的第四个 tab，留在 `ui/shelf/` 名不副实。
- 没加通知 / 前台 Service。下载仍然只在应用内可见，退到后台靠 WorkManager 自己跑完。
- 没有冷启动孤儿目录清理（理由见上）。


---

## 验收清单

> ⚠️ 这一项**几乎全靠真机**：是否真的严格串行、删除后记录会不会复活、
> 冷启动能不能续跑，单测只能覆盖到 `pickToStart` 这个纯函数。
> B / D / G 三组是重点。

## A. 详情页那个开关

- [ ] **A1** 随便打开一本没下载过的作品详情页
  - ✅ 右上角是**两个**图标：下载（描边箭头）+ 收藏（心）
  - ✅ 下载图标是**灰的**（`onSurfaceVariant`），不是主色
- [ ] **A2** 点下载图标（选一本 200 页以内的，别触发体积确认）
  - ✅ 图标**立刻**变成实心对勾、变主色
  - ✅ 图标下方/内容区出现一行「已加入下载队列 · 等待下载 ›」
- [ ] **A3** ← 这一条是本次改动的核心
  - ✅ 观察一会儿，**进度没有任何变化**，通知栏也没有东西
  - ✅ 去「下载」页看，这本在队列里，状态是「等待下载」，**进度是 0**
  - ❌ 它自己开始下了 → `addToQueue` 里混进了 `enqueue`，或者 DAO 的
    `markPendingIfIdle` 把状态写成了 `QUEUED`
- [ ] **A4** 点那行状态文字
  - ✅ 跳到「下载」tab（底部导航第 3 个），**能按返回键回到详情页**
  - ❌ 返回键回到了首页 → `AppNav` 里误抄了底栏的 `popUpTo(HOME)`
- [ ] **A5** 回详情页，点已经变实心的下载图标（**这本一个字节都还没下**）
  - ✅ **不弹**任何对话框，直接移除，图标变回描边
  - ❌ 弹了「会删掉全部页图」→ 那个分支的条件没写 `doneCount == 0`
- [ ] **A6** 找一本 **200 页以上**的作品，点下载图标
  - ✅ 弹出体积确认，标题是「加入下载队列？」，确认按钮是「加入队列」
- [ ] **A7** 已经**下完**的书，点那个实心图标
  - ✅ 弹「删除已下载的缓存？」，正文说「这本的 N 页会从本机删掉」
  - ✅ 取消之后什么也没发生；确认之后书架「已缓存」里也没了

---

## B. 严格串行 ← 这一组是重点

先准备 **4 本以上**没下载过的书，全部加进队列（详情页点图标即可）。

- [ ] **B1** 进「下载」页 → 点「全部开始」
  - ✅ 4 本都从「等待下载」变成「排队中」
- [ ] **B2** 等十几秒，看列表
  - ✅ **同时只有 1 本是「下载中」**，其余停在「排队中」
  - ❌ 有 2 本以上在「下载中」→ `DownloadScheduler.MAX_CONCURRENT` 不是 1，
    或者 `pickToStart` 没算对空位
  - ❌ 一本「下载中」都没有、全都「排队中」且长时间不动 → `onWorkerFinished`
    没回调，坑位泄漏了
- [ ] **B3** ← 队列特性：一本下完自动接上下一本
  - 盯着一本下到完成
  - ✅ 它从列表消失的**同时**，原本第一本「排队中」的变成「下载中」
  - ✅ 整个过程**从头到尾只有一本来回换**，不会有两本同时在下
  - ❌ 下完了之后队列就停住了 → `onWorkerFinished` → `pump` 那条链断了
- [ ] **B4** 暂停那本「下载中」的
  - ✅ 它变「等待下载」
  - ✅ **下一本「排队中」的应该在几秒内自动变成「下载中」**
  - ❌ 没有新的跑起来 → `pause` 里漏了 `releaseSlot` 或 pump
- [ ] **B5** 点「全部暂停」
  - ✅ 所有「下载中」和「排队中」都变「等待下载」，**进度条消失**（除非已经下了一部分）
  - ✅ 等几秒看进度文字，**不再变化**（真的停了，不是只改了显示）
- [ ] **B6** ← 「暂停后立刻开始」的竞态
  - ✅ 对某一本快速连点「暂停 → 开始 → 暂停 → 开始」，来回三四次
  - ✅ **结尾是「下载中」或「排队中」，并且它真的在动**（进度会涨）
  - ❌ 停在「排队中」但进度永远不涨 → `cancelAndAwait` 的 await 没生效，
    或者 `markQueuedById` 的条件把 `QUEUED` 排除了

---

## C. 队列的排空与多选

- [ ] **C1** 下载页顶部工具条
  - ✅ 左边是「全部开始」「全部暂停」两个胶囊按钮，右边是多选图标 ——
    **中间没有筛选按钮**
  - ✅ 两个胶囊都**没有下拉箭头**（`▾`）
  - ❌ 带箭头 → `ChipButton` 的 `showArrow` 传成了 true
- [ ] **C2** ← 队列会排空
  - 让一本下到快完成（挑本页数少的），盯住列表
  - ✅ 它下完后**从这一页消失**，不是变成「已完成」留在原地
  - ✅ 同时书架 →「已缓存」里出现了它
  - ❌ 还留在下载页 → DAO 的 `observeQueue` 条件写成了 `!= 'DONE'` 之外的东西
- [ ] **C3** 点右上角多选图标
  - ✅ 进入多选：工具条变成「已选 0 项 + 全选 + ✕」，列表每行左边出现勾选框，
    底部浮出「开始下载」「删除」；**「全部开始 / 全部暂停」先让位消失**
- [ ] **C4** 点几行（**点行本身**，不是点勾选框）
  - ✅ 每点一下选中数 +1，整行底色变 `secondaryContainer`
- [ ] **C5** ← 选中项下完了
  - 勾选一条**正在下载**的 → 等它下完
  - ✅ 它从队列消失，「已选 N 项」的 N 跟着**减 1**
  - ✅ 此时点「删除」**只删剩下那些**，不会去删已经下了的那本
  - ❌ 删掉了书架「已缓存」里那本 → 求交没生效（`DownloadsViewModel.state`）
- [ ] **C6** 「全选」→「取消全选」来回点
  - ✅ 「已选 N 项」跟着变，N = 当前队列条目数
- [ ] **C7** 全选之后看「开始下载」
  - ✅ 队列里**全是「排队中 / 下载中」**时，按钮是**灰的**
  - ❌ 能点 → `canStart` 或 `startableCount` 没把 `QUEUED`/`RUNNING` 排除
  - ✅ 队列里**有「等待下载 / 失败」**的时，按钮可点
- [ ] **C8** 混选（一条「排队中」+ 一条「等待下载」）→ 点「开始下载」
  - ✅ 只有那条「等待下载」变成「排队中」（如果坑位够，几秒后变「下载中」）
  - ✅ 原来那条「排队中」**不受影响**，不会重新排队 / 进度不倒退

---

## D. 删除 ← 这一组是重点

- [ ] **D1** 单条删除：随便点一行的「删除」
  - ✅ 弹「删除这条下载？」，带书名和「移出队列…删了要重新下」
  - ✅ 取消 → 什么也没发生
- [ ] **D2** ← 删一本**正在下载**的
  - ✅ 确认后它从列表消失
  - ✅ **等 30 秒以上，它不会自己冒回来**
  - ❌ 冒回来且状态是「已完成」→ `markDone` 的 upsert 把它复活了，
    说明 `cancelAndAwait` 或页循环里那个 `get(aid) == null` 判空没生效
  - ✅ 去书架「已缓存」，也**没有**它
- [ ] **D3** 用 `adb shell` 确认目录真的没了（可选但很有说服力）
  ```bash
  adb shell run-as com.wnacgreader.app ls files/downloads
  ```
  - ✅ 刚才删掉的那个 aid 目录不在列表里
  - ⚠️ 如果它还在但**是空的/只有一两个文件**，那是已知边界
    （见 `changes/download-queue-redesign.md` 的「已知的边界」），不算失败
- [ ] **D4** 多选删两条（其中一条正在下）
  - ✅ 对话框标题是「删除这 2 条？」，正文不带具体书名
  - ✅ 确认后两条都消失，都不会复活
- [ ] **D5** 删除后，底部操作栏的「已选 N 项」
  - ✅ 回到 0
- [ ] **D6** 队列**空了**之后
  - ✅ 显示空状态：「队列是空的。在作品详情页右上角点「下载」把书加进队列，
    下完的会出现在书架的「已缓存」里。」

---

## E. 书架「已缓存」

- [ ] **E1** 书架第三个 tab
  - ✅ 标题是「已缓存」（不是「缓存下载」）
- [ ] **E2** 里面列出来的东西
  - ✅ **只有下完的**，没有「下载中」「等待下载」「失败」的
  - ❌ 有没下完的 → `ShelfViewModel.cached` 没用 `observeDone()`
  - ✅ 反过来也要成立：下载页里没有任何「已完成」的（两页正好互补、不重叠）
- [ ] **E3** 点一条
  - ✅ 直接进阅读器，顶部显示「· 离线」
- [ ] **E4** 那一列**没有**视图切换按钮（右上角）
  - ✅ 收藏 / 浏览记录有，已缓存没有

---

## F. 底栏与导航

- [ ] **F1** 底部导航现在是**四个**：首页 / 书架 / 下载 / 设置
  - ✅ 「下载」的图标未选中是描边、选中是实心（和其它三个一致）
- [ ] **F2** 四个 tab 来回切
  - ✅ 每个 tab 的下划线/高亮跟着走，切回「下载」时滚动位置还在
- [ ] **F3** 从「下载」页进详情页 → 返回
  - ✅ 回到「下载」页，不是回到首页

---

## G. 冷启动续跑 ← 这一组是重点

- [ ] **G1** 让一本**正在下载**（状态「下载中」）→ 从最近任务里把 App **划掉**
  - ✅ 重进 App → 那本显示「**排队中**」，不是「下载中」
  - ❌ 显示「下载中」但进度不动 → `bootstrapDownloads` 里的 `requeueUnfinished` 没跑
- [ ] **G2** 再等十几秒
  - ✅ 它**自己接着下**了（进度在涨）
  - ❌ 一直停在「排队中」→ `bootstrapDownloads` 里 `pump` 没跑，
    或者它跑在了 `initWorkManager()` **之前**（那样会在 logcat 里看到
    `WorkManager is not initialized` 的 `IllegalStateException`）
- [ ] **G3** 检查 logcat 有没有那条异常
  ```bash
  adb logcat -d | grep -i "WorkManager is not initialized"
  ```
  - ✅ 没有输出
  - ❌ 有 → `App.onCreate` 里 `bootstrapDownloads()` 的调用位置在 `initWorkManager()` 之前

---

## H. 不该被碰坏的东西

- [ ] **H1** 详情页的收藏图标还能用（点一下变实心、再点变描边）
- [ ] **H2** 详情页「开始阅读 / 继续阅读」进度文案还对
- [ ] **H3** 标签、简介、内容预览九宫格都还在，顺序没乱
- [ ] **H4** 隐蔽模式（设置 → 工作场合 → 马赛克 / 不出图）
  - ✅ 下载页和「已缓存」里的封面和标题都被遮住
  - ✅ 下载页顶部的「全部开始 / 全部暂停」还能点
- [ ] **H5** 已下载的书在飞行模式下能读
  - ✅ 打开阅读器，翻几页都正常，顶部显示「· 离线」

---

## 出问题时往哪看

| 现象 | 大概位置 |
|---|---|
| A3 点了下载它自己开始跑 | `DownloadScheduler.addToQueue` 里混进了 `enqueue`；或 `markPendingIfIdle` 的条件漏了 |
| A4 返回键回首页 | `AppNav` 里 `onOpenDownloads` 抄了底栏那套 `popUpTo(HOME)` |
| B2 有 2 本以上同时在跑 | `DownloadScheduler.MAX_CONCURRENT` 不是 1；`pickToStart` 没算对空位 |
| B2 一本都不动 | `DownloadWorker.doWork` 里 `releaseSlot` 没被调到（`Result.Retry` 分支是故意不调的） |
| B3 下完之后队列停住 | `onWorkerFinished` → `pump` 那条链断了 |
| B6 停在排队中不动 | `cancelAndAwait` 没 await；`markQueuedById` 的条件把 `QUEUED` 排除了 |
| C2 下完了还赖在下载页 | `DownloadDao.observeQueue` 的 `status != 'DONE'`；或 `ShelfViewModel.cached` 用了别的源 |
| C5 删掉了已经下好的那本 | `DownloadsViewModel.state` 里那个 `selected intersect ids` |
| C7 「开始下载」该灰不灰 | `DownloadStatus.canStart`（要和 `markQueuedById` 的 WHERE 一致，跑 `DownloadStatusTest`） |
| D2 记录复活 | `DownloadScheduler.remove` 没先 `cancelAndAwait`；`DownloadWorker.run` 的页循环缺 `get(aid) == null` 判断 |
| E1/E2 两个列表有重叠或漏项 | `DownloadDao.observeDone` / `observeQueue` —— 两边必须正好互补 |
| G2/G3 冷启动不续跑 | `App.onCreate` 里 `bootstrapDownloads()` 的位置；`AppContainer.bootstrapDownloads` 里两步是不是同一个 `launch` |
| H4 隐蔽模式漏了 | `DownloadsScreen` / `CachedTab` 里 `maskedTitle` + `AlbumCover` —— 跑 `WorkSafeGuardTest` 会红 |
