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
