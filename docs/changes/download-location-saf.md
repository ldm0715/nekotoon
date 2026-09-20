# 用户自选下载目录（SAF）+ 改路径即时迁移

**日期**：2026-09-20 ｜ 它推翻了 [`phase-6-downloads-offline`](phase-6-downloads-offline.md) 里「不做 SAF」那条决定

## 做了什么

设置页「存储」组多了一个一级入口「下载位置」。用户可以：

- 看到当前下载内容存在哪（默认还是应用私有目录）
- 用系统文件选择器选一个**自己的文件夹**（含 SD 卡），下载落点改成那里
- 点「恢复默认」搬回应用私有目录
- 改完路径**立刻在后台把已下载的内容搬过去**，原位置不留副本

## 正面回应当初那三条反对理由

`phase-6-downloads-offline.md` 当初否掉 SAF 的理由是：「要处理 persistable URI 授权、
`DocumentFile` 逐文件写入慢、用户可能选到不可写或已卸载的目录 —— 失败面很大，
换来的只是『文件在文件管理器里可见』，日后要『导出到…』再单独加」。

这次翻过来，是因为**换来的东西变了**：放进公共目录的文件**不随应用数据被清掉** ——
卸载重装、清除数据之后内容还在。这才是这次值得付那笔失败面的理由，
「文件管理器里可见」只是顺带。

| 当初的理由 | 现在为什么可以接受 |
|---|---|
| 要处理 persistable URI 授权 | 全程只持有 1～2 个 grant（系统上限 512）。卸载重装 / 换机恢复备份之后 grant 会失效，**启动时校验并回落私有目录**，设置页写明原因 |
| `DocumentFile` 逐文件写入慢 | **`DocumentFile` 一次都不用**。见下面「一次列举的原语」 |
| 用户可能选到不可写 / 已卸载的目录 | 三层挡：① 选完当场 `takePersistableUriPermission` 并**反查写权限**，没有就拒绝；② 迁移前对目标根**体检**（有本应用不认识的条目就拒绝）；③ 目录不可用时**显式失败**，**不静默回落到私有目录** —— 静默回落会让数据散在两处、存储页的数字开始撒谎，比失败更糟 |
| 失败面大 | 最大的一处已经封死了：**目标整本复核通过才删源**，所以取消 / 断电 / 空间不足的最坏结果是「多一份副本」，不会丢数据 |

## 核心设计：一次列举的原语

SAF 的目录列举**一次就是一个 IPC**。把「有几页 / 多少字节 / 某一页在不在 / 某一页的 model」
拆成四个方法，就是四倍代价 —— 而整本列举正压在阅读器 `ready` 的门禁路径上。

所以 `DownloadStore` 只暴露两个原语：

```
scan(aid)        → 一次 childDocuments projection query（SAF）/ 一次 list()（私有）
                   ↓ AlbumScan { 下标→model, 下标→字节, metaJson 原文, junk 名单 }
openSink(aid, i) → PageSink { output, commit(), abort() }
```

| 做法 | 每本的 IPC |
|---|---|
| `DocumentFile.listFiles()` | N + 1 |
| `buildChildDocumentsUriUsingTree` + projection query | **1** |

顺带白拿三个改进，**对私有目录那条路也生效**：

- `overlayLocal` 从每页 2 次系统调用变成 1 次 `list()`
- 阅读器 `load()` 里 `localPagesOrNull` + `overlayLocal` 不再各扫一遍
- `DownloadWorker` 的续传判断从每页 `isFile + length` 变成一次 scan

⚠️ **projection 只点需要的列。** `FileSystemProvider.includeFile` 只填被点到的列，
每一列背后都是 provider 侧一次系统调用：`COLUMN_FLAGS` → `canWrite()`、
`COLUMN_LAST_MODIFIED` → `lastModified()`、`COLUMN_MIME_TYPE` → `isDirectory()`。
所以页目录用三列，只有**根目录**才多要一列 MIME（认目录用）—— 根下只有几十本。

## 踩到的坑

### ① `renameDocument` 撞名不报错，它**静默改名**

AOSP `FileSystemProvider.renameDocument` 走的是 `FileUtils.buildUniqueFile`：

```java
final File after = FileUtils.buildUniqueFile(before.getParentFile(), displayName);
if (!before.renameTo(after)) throw new IllegalStateException("Failed to rename to " + after);
```

目标名已存在时它不会失败，而是把新文件命名成 **`page_00000 (1).img`**，并返回一个
看着完全正常的 docId。失败时才**抛 `IllegalStateException`**，**不回 null**。

后果是本次改动最严重的坏法：`indexOfPage` 认不出这个名字 → **这一页永远显示不了、
还反复重下、磁盘一直涨**。

`TreeSink.commit()` 的四步一个都不能省：

1. 关流（必须在改名之前）
2. **先删同名的 `page_00000.img`** —— 不删就会撞名
3. `renameDocument`，`catch (IllegalStateException)`
4. **核对落到的名字**：查返回 uri 的 `COLUMN_DISPLAY_NAME` 严格等于 `pageName(index)`；
   不等就把那个和 `.part` 都删掉，返回 false

⚠️ **第 4 步不能靠解析 docId**。`DocumentsContract.getDocumentId(uri)` 返回的是
**provider 私有格式**的字符串（`ExternalStorageProvider` 恰好是 `rootId:path`，
`substringAfterLast('/')` 看着能拿到文件名 —— 但那是实现细节、不是契约）。
拿它比文件名等于又踩回同一个坑。**查名字只能查**。

### ② ` (n)` 插在**扩展名之前**

所以 `.part` 的变体是 `page_00000 (1).part`，**不是** `page_00000.part (1)`。
写成 `endsWith(".part")` 会漏掉它，于是 `(1) (2) (3).part` 一直攒、谁也清不掉。

### ③ 清理规则放宽一点点，就会删用户的文件

这是本方案**唯一会真正伤到用户数据**的地方。

`cleanPartials` 会在用户自选的文件夹里删东西。第一版把规则写成「`page_` 开头
但不是合法 `page_%05d.img`」—— 那会把用户自己放在那儿的一个 `page_mine.img` 删掉。
那是**别人的目录**，不能靠前缀猜。

收窄成只认我们自己的产物：

```
isOurJunk(name) = ^page_\d{5}( \(\d+\))?\.(img|part)$  且  indexOfPage(name) == null
```

收窄之后 `page_mine.img` 既不进 `pages` 也不进 `junk`，**原样不动**。
`DownloadStorePureTest` 里那条 `isOurJunk("page_mine.img") == false` 就是为它钉的。

### ④ 目录也一样：`createDocument` 撞名会造出`{aid} (1)`

对**目录**用的也是 `buildUniqueFile`。对已存在的 `{aid}` 直接 create 会得到一个
**`{aid} (1)` 目录**，而 `albumIds()` 只认纯数字目录名 —— 那个目录就成了看不见的孤儿：
数据在里面、DB 有记录、阅读器读不到。

所以 `ensureAlbumDocId` 的顺序是死的：**先列 root 找 → 找不到才 create →
create 之后**仍然要复核返回 uri 的 `COLUMN_DISPLAY_NAME` 等于 `{aid}`。

### ⑤ `ActivityResultContracts.OpenDocumentTree` 把 flags 丢了

`createIntent` **不设任何 flag**，`parseResult` **只回 `Uri`** ——
拿不到"到底授了哪些位"。只能先试 `READ or WRITE`，失败退 `READ`，
再用 `persistedUriPermissions` 反查究竟有没有**写**权限。

**没有写权限整件事就不成立**（要往这个目录里写几百个文件）。不反查的话，
用户会得到一个「设置成功了」但每次下载都失败的应用。

⚠️ `EXTRA_INITIAL_URI` 在多数 ROM 上**不生效**，所以 `picker.launch(null)`，
不为它写代码。

### ⑥ 用户能选什么

AOSP `shouldBlockDirectoryFromTree` **无条件**拦掉：存储根、`/Download`、`/Android`；
`shouldHideDocument` 另拦 `Android/data`、`Android/obb`、`Android/sandbox`。
所以用户**永远只能选子目录**，`{aid}` 布局天然被圈在里面。

⚠️ `Documents/`、`Pictures/`、`Android/media/` 下的目录**都能选** ——
所以要提醒别选相册目录（确认框里写了，另外每个 `{aid}` 里顺手写一个 `.nomedia`
当第二道）。

### ⑦ 目录不可用 ≠ 这本不存在

这两种情况**必须分开**。合并的话，SD 卡被拔掉时所有书都会显示成「未下载」然后**全量重下**。

所以 `TreeStore.queryChildren` 把异常**原样抛出**，只有 `{aid}` 目录确实不在时才返回
`AlbumScan.EMPTY`。缓存过期（用户在系统文件管理器里把文件夹删了/改名了）时清缓存
**只重试一次**，第二次再抛就让它冒出去 —— 由调用方显式失败。

## 迁移太慢：150ms/页里 100ms 是为原子性付的

上线当天用户就报「六本迁了半天」。实测 **344 页 ≈ 45 秒**。

### 先量地板：不是 FUSE 的锅

在设备上直接跑对照（`/sdcard` 已经是 FUSE）：

| | 建 100 个 250KB 文件 |
|---|---|
| `/data/local/tmp`（f2fs） | 634 ms → **6.3 ms/个** |
| `/sdcard/Download/…`（FUSE，同目录、同样有 `.nomedia`） | 1626 ms → **16.3 ms/个** |

**地板是 16ms，我们跑 150ms —— 90% 不是文件系统，是我们自己的 provider 调用。**

### 埋点拿到的逐项（344 页平均）

| 步骤 | 耗时 | 只为原子性存在？ |
|---|---|---|
| `renameDocument` | **65 ms** | ✅ provider 要为改名重印一次 MediaStore |
| `createDocument` | 40 ms | 两条路都要 |
| 「查同名」 | **28 ms** | ✅ 而且**随页数增长**（O(N²)：20 → 41ms） |
| 拷字节 | 29 ms | 两条路都要（地板 16ms） |
| `openOutputStream` | 11 ms | 两条路都要 |
| 「查落到的名字」 | **7 ms** | ✅ |
| `close` | 3 ms | 两条路都要 |

**`rename` + `find` + `verify` = 100ms/页 = 整页 55%，全部是「先写 `.part` 再原子改名」的代价。**

### 改法：迁移走直写，下载那条路一个字不动

**为什么迁移可以不要原子改名**：它自带一个**更强**的兜底 —— 删源之前要逐页比对尺寸
（`targetMatchesSource`）。写坏的页尺寸必然对不上 → 复核不过 → **不删源** → 下次重拷。
改名那套在迁移路线上是冗余的。

再加一条：**迁移成功之前 `store` 一直指向源**，所以目标里那个半截文件阅读器根本读不到。

**为什么下载那条路绝对不能用**：那里**没有第二个信息源**。半截的 `page_00000.img`
尺寸大于 0，`scanOf` 会把它算成「已下好的页」永远留着，`isComplete` 还会因此为真 ——
用户看到的就是一张永久损坏的图。

所以分成两个方法，`openDirectSink` 的 KDoc 里把前提写死了。

### 结果

| | 每页 | 344 页 |
|---|---|---|
| 改名路径（旧） | ~150 ms | ~45 s |
| 直写（新） | **89 ms** | **31 s** |

**只有 1.45x，低于我按逐项数据预估的 2.2x。** 差距在「拷字节」那一段：预估 29ms，
实际约 44ms（`copyPageTo` 里那次 `openInputStream` 是个独立 IPC，tree→tree 时躲不掉）。
剩下的大头是 `createDocument` 的 34ms —— **那是 SAF 的固定税，砍不掉**。

> 想再快一档只有一条路：tree→tree 时改用 `DocumentsContract.copyDocument`，
> 让 provider 在服务端直接拷贝（1 次 IPC，字节不过 Binder）。代价是只对
> 「两个自定义文件夹之间搬」有效 —— 私有目录 ↔ tree 这条主路径用不上，所以先不做。

### 顺带修掉的一个真 bug

原来写的是「单本失败不拖垮整批，继续搬后面的」。**那是错的**：只要走到收尾，
`store` 就会切到目标，而没搬成的那一本**只在源里**。此后应用只盯着目标看，
那一本变成「DB 写着已缓存、本地读不到」—— 正是「数据散在两处」那种最难查的坏法。

现在：**有任何一本没搬成就停在原位置**，留着 pending 让用户重试/放弃。
重试时已搬好的本子走续跑快路径，代价只是重新比一遍尺寸。

## 长路径把设置项标题挤换行了

上线后紧接着发现的第二个问题，同一批真机反馈：

> 「设置项可以显示路径，但是不要让他挤压了设置项的名称啊，如果路径过长，名称都可能换行」

`SettingsNavRow` 原来是**标题 `weight(1f)`、摘要不带权重**。看着合理，实际把优先级搞反了。

`Row` 的测量顺序（`RowColumnMeasurePolicy.measure`）：

```kotlin
// First measure children with zero weight.
val remaining = mainAxisMax - fixedSpace          // ← 非权重子项拿的是「剩余宽度」
...
val remainingToTarget = targetSpace - fixedSpace  // ← 权重子项只能吃非权重吃剩的
```

**不带权重 = 先量 = 优先保证。** 所以不带权重的摘要能吃掉几乎整行，标题那个 `weight(1f)`
最后只分到一点点 → 换行。路径再长一点，连**右尖括号都会被挤成 0 宽**（它排在摘要后面，
拿到的也是剩余宽度）。

改法：**把权重给摘要，标题不带权重。**

| | 改前 | 改后 |
|---|---|---|
| 标题 | `weight(1f)` | 不带权重 + `maxLines = 1` |
| 摘要 | 不带权重 | `weight(1f)` + `textAlign = End` + `maxLines = 1` |
| 无摘要时 | 标题撑开 | `Spacer(weight(1f))` 顶住尖括号 |

摘要拿满剩余宽度、文本右对齐，所以短摘要照样贴着尖括号，看起来和改前一样；
超长路径则在这一格里省略，**永远碰不到标题**。

⚠️ **别给摘要加 `fill = false`。** 那样它的 `mainAxisMax` 是分到的份额、实际尺寸可能更小，
而 `weightedSpace += placeable.mainAxisSize()` 用的是**实际**尺寸 —— 尖括号前面会留一道空隙，
右边缘参差不齐。这条也是从 `RowColumnMeasurePolicy` 源码里读出来的。

⚠️ 顺带记一个取舍：标题长到吃满整行时，摘要会被压成 0 宽（看着像没显示）。
标题都是我们自己写的短词，真出现就说明该改标题了 —— 比让标题换行好，因为换行会把
整行的行高撑开、把设置页变成一屏参差的行。

> 「切换线路」那一行**没有摘要**，是这次唯一会踩到「尖括号跑到标题后面」的调用点，
> 所以 `Spacer` 那条分支不能省。全部调用点都在 `SettingsScreen.kt`。

## 崩溃恢复的不变量

写在 `DownloadLocation` 的 KDoc 里，**因为「顺序对」这件事在代码里看不出来，改了也不会立刻报错**：

```
I1：pending != null  ⟹  store 指向的是 pending.from，不是 pending.to
I2：store 的切换只发生在迁移收尾，且必须在 clearPendingMigration() 之后
I3：迁移是幂等的 —— 任何一步重跑，结果与只跑一次相同
```

收尾那三行的顺序不能反：`setDownloadTreeUri(to)` → `clearPendingMigration()` → 释放源的 grant。

| 崩溃点 | 重跑时的状态 | 必须发生的事 |
|---|---|---|
| 设完 pending、store 还是 `from` | pending 在、store=`from` | 从头跑；已搬过的本子走续跑快路径 |
| 某本搬到一半 | 目标有半本，源完好 | 逐页尺寸比对，只补缺的页；**源不删** |
| 一本搬完、源已删、下一本没开始 | 该本只在目标 | `albumIds()` 是**磁盘列举**，源里已经没有它 → 自然跳过 |
| `setDownloadTreeUri(to)` 之后、`clearPendingMigration()` 之前 | pending 还在、store 已是 `to` | ⚠️ **这条会短暂违反 I1** —— 所以 `migrate` 开头必须**从 pending 重算**源和目标，不能读 `store`。此时源已空，循环体一次都不执行，收尾再跑一遍即可 |
| `clearPendingMigration()` 之后、释放 grant 之前 | pending 没了、store=`to` | grant 泄漏一个（无害）。放弃迁移时按 uri 释放兜底 |

⚠️ 还有一个不明显的：**`from == to`**（用户又选了同一个文件夹，或连点两次「恢复默认」）
必须在 `doWork` 开头就返回 —— 走到收尾那步的 `releaseGrant(from)` 会把**正在用的那个授权**
释放掉，之后读这个目录里的文件全部失败。

## 已知限制

### 迁移没有通知，也没有前台服务

进度走 `WorkInfo.progress`，只在设置页里显示，页面上写明「请保持应用在前台」。

不做 `setForeground` 的理由：项目零通知基建，它要 `POST_NOTIFICATIONS` 运行时权限
（API 33+）+ NotificationChannel + 给 work-runtime 那个 `SystemForegroundService`
合并 `foregroundServiceType`（`work-runtime 2.11.2` **自己没声明**）+ 两条 FGS 权限；
而 API 35+ 的 `dataSync` FGS 还有 6 小时/24h 上限，WorkManager 跑 FGS 恰好是"从后台启动"。
迁移**本来就可中断续跑**（判据全在磁盘上），被系统停掉不是数据事故。

**如果实测发现大库常被打断再按这份清单加** —— 那是一次独立的、有证据支撑的改动。

### SAF 模式下翻页比私有目录略慢

`ExternalStorageProvider.openDocument(READ)` 会过一次 MediaStore 扫描。没法规避
（这是 SAF 的税），Coil 的内存缓存能挡住反复翻页。

### 阅读器可能读到正在被搬走的页

`ReaderPage` 握的是读之前那次 scan 的 Uri，源删掉之后那一页会失败 →
已有兜底显示「第 N 页的本地副本读不出来了」+「重试」。最多影响一本、一次 `load()`。

### `TreeStore` 没有单测

没有 Robolectric，也不打算引。它的逻辑要么是纯函数（`DownloadStorePureTest` /
`TreePathLabelTest` 已测），要么是 `DocumentsContract` 的直译 —— 后者只有真机能验。
**补一堆 mock 出来的 `ContentResolver` 只会给出假信心**：它证明不了
`ExternalStorageProvider` 撞名时会静默改名，而那恰恰是这轮最贵的坑。

### 新增的 UI 文件会落进 miuix 迁移的范围

`ui/settings/DownloadLocationScreen.kt` 与 `SettingsScreen` / `SettingsDetailScreen` /
`SettingsViewModel` 的改动都在 `ui/**` 里，执行未跟踪的
`docs/miuix-migration-plan.md` 时要**一起处理**。

---

## 别踩回去

0. **「恢复默认位置」和「选择文件夹」不许再拆成「位置 / 类型」两行。**
   路径归「选择文件夹」的副标题、档位归标题行右端那颗 `SettingsValueBadge`
   （跟「图片缓存上限」的取值药丸是**同一个件**，2026-09-20 改的）。
   拆回去之后页面上有一半行在重复说同一件事。
   ⚠️ 「卸载即删除」那句已经**挂到「恢复默认位置」的副标题上**了，不要再另起一张说明卡。
   ⚠️ 「放弃迁移」`PageActionButton(primary = false)` 现在是 **tonal 实心**，不是描边 ——
   设置页上「空心」会被读成「不能点」（用户当场报过）。规则的本意是「不给破坏性动作上主色」，
   不是「一定要空心」。
1. **`isOurJunk` 不许放宽成「`page_` 开头」。** 那是用户自己的文件夹，
   一个 `page_mine.img` 会被 `cleanPartials` 删掉。见上面坑 ③。
2. **`commit()` 里那次「查 `COLUMN_DISPLAY_NAME` 复核」不能省，也不能改成解析 docId。**
   它是唯一挡得住 `page_00000 (1).img` 的东西。见坑 ①。
3. **`ensureAlbumDocId` 不许省掉「先列 root 找」那一步。** 直接 create 会造出
   `{aid} (1)` 孤儿目录。见坑 ④。
4. **`meta.json` 必须进迁移的复核条件。** 页都在、meta 丢了的话尺寸复核**发现不了**，
   而 `isComplete` / `localPagesOrNull` 会全部失效 —— 表现是「文件明明都在，阅读器却当没下过」。
5. **迁移的复核是「目标 == 源」，不是「源 ⊆ 目标」。** 目标页集合必须**严格相等**，
   多一页同样是失败信号（说明那个 `{aid}` 目录被别的东西污染过）。
6. **只在目标整本复核通过后才删源那一本。** 这条一破，取消/断电/空间不足就会变成丢数据。
7. **`openGate()` 必须在 `finally` 里。** 漏掉就是「下载队列永久停摆」，
   而且没有任何报错。
8. **`AppWorkerFactory` 的 `when` 必须给 `DownloadMigrationWorker` 加分支。**
   漏掉的症状和 `phase-6` 记的那条一模一样：`NoSuchMethodException` + 任务立刻 FAILED。
9. **`from == to` 必须在 `doWork` 开头就返回**，别走到收尾的 `releaseGrant`。
10. **`StorageUsage` 里「已下载作品」不许改回 `File(filesDir, "downloads")`。**
    改回之后用户换过目录的机器上那一项显示 **0 B**，而它通常占九成以上 ——
    用户会以为内容全丢了。
11. **`download_tree_uri` 会跟着 Auto Backup 走到新机，grant 不会。** 启动校验不能删。
12. **别为了「迁移更快」去掉 `openSink`，直接流式写目标。** 「拷了一半被杀」留下的
    文件会被当成完整页 —— 那正是 `.part` → 原子改名这条纪律要挡的东西。
    ⚠️ 反过来，**迁移那条路必须用 `openDirectSink`**：它是「改了几百毫秒/页」的那一半。
    两条路的差别和前提在 `DownloadStore.openDirectSink` 的 KDoc 里写死了，改之前先读。
13. **迁移里「单本失败继续搬」不许改回来。** 只要走到收尾就会切换位置，没搬成的那本
    只在源里，之后应用读不到它 —— 见上面「顺带修掉的一个真 bug」。
14. **别再往 `TreeStore` 的热路径上加 `StringBuilder` / 计时。** 2026-09-20 那轮埋点是
    临时的，量完就删了；要再测就重新加、再删，别让它常驻（每页一次分配 × 几百页）。
15. **`SettingsNavRow` 里标题不许加回 `weight`。** 不带权重才会被先量、才不会被摘要挤换行 ——
    见上面「长路径把设置项标题挤换行了」。同理，摘要**不许**改成 `fill = false`。

---

## 验收清单

> 项目没有 UI 测试基建，真机行为只有手动验。**先造数据**：至少下 2 本
> （一本 400+ 页、一本几十页），其中一本**下到一半就暂停**。

**通过的样子**

1. 设置 → 存储 → 下载位置：**只有两行**，自上而下是
   **恢复默认位置** / **选择文件夹**（后者标题行右端有一颗小标记写着当前是哪一档）。
   - 两行的副标题：**恢复默认位置** = 「卸载应用会一并删除已下载的作品。」；
     **选择文件夹** = 路径本身（私有目录时是「应用私有目录」，
     自定义时是「内部存储 / Documents / wnacg」这种）
   - 已经在私有目录时，「恢复默认位置」是灰的**且它的箭头一起变灰**
2. 点「选择文件夹」→ 翻到内部存储：**看不到「内部存储」根、看不到 `Download`、
   看不到 `Android`**（灰的或进不去）。能进 `Documents`、`Pictures`、某个自建文件夹。
3. 选中一个空文件夹 → 弹确认框，里面有「复制不是移动」「逐本核对后才删原位置」
   「会同时占两份空间」「请选空文件夹」。
4. 确认后：主页面那行的 summary 变成「迁移中…」；下载页里在跑的条目变成「等待下载」；
   下载位置页出现进度 `x / N 本 · 作品名`。
5. 迁移完成：卡片消失，summary 变成「内部存储 / … / 你选的文件夹」。
   用系统「文件」应用打开那个文件夹，里面是 `{数字aid}/`，每个里面有
   `meta.json` + `page_00000.img`…，**没有任何带 ` (1)` 的名字**。
6. 存储管理：「已下载作品」的字节数和迁移前**基本一致**，上面那行 hint 变回普通文案。
   ⚠️ **变成 0 = 只统计了私有目录；变成两倍 = 源没删**。
7. 断网 → 书架「已缓存」→ 打开那本大书：能翻页、能翻到最后一页。
   第一次翻页比私有目录时略慢是**正常**的。
8. 再下一本新书：文件出现在新文件夹的 `{新aid}/` 下。
9. 点「恢复默认位置」：走同一条迁移搬回来，完成后原文件夹里只剩空目录。
10. 迁移中途强杀应用 → 重开：进度接着走，不会从头再来，也不会出现半本。
    **三个时点各试一次**：① 设完但一本没搬 ② 某本搬到一半 ③ 某本刚搬完、下一本没开始。
11. 迁移完成后，用「文件」应用**手动删掉**整个文件夹 → 再进阅读器：
    不崩，离线内容读不出来时报「第 N 页的本地副本读不出来了」+「重试」；
    设置页的位置显示成应用私有目录并说明原因；新下载**明确失败**并给出原因
    （**不是**偷偷写回私有目录）。
12. 迁移中途点「放弃迁移」→ 二次确认 → 队列恢复、位置还是原来那个、
    目标文件夹里我们建的 `{aid}` 被清掉、**用户自己放在那儿的东西一个没动**。

**失败的样子**

| 现象 | 大概是什么 |
|---|---|
| 选完文件夹什么都没发生 | `takePersistableUriPermission` 的降级分支漏了，或没拿到写权限 |
| 迁移完成但**每次进阅读器都重下整本** | `indexOfPage` 认不出目标里的文件名。看 `TreeStore` 的日志 |
| 磁盘上出现 `page_00000 (1).img`，且这本永远下不完 | `commit()` 里「先删同名」或「查 `COLUMN_DISPLAY_NAME` 复核」漏了一处。**本方案最严重的坏法** |
| 目标里出现 `{aid} (1)` 目录 | `ensureAlbumDocId` 没先列 root 找 |
| `page_00000 (1).part` 一直攒 | `isOurJunk` 的正则漏了 ` (n)` 那一支，或写成了 `endsWith(".part")` |
| **用户文件夹里自己的 `page_*.img` 被删了** | `isOurJunk` 被放宽成了前缀匹配。**本方案唯一会伤到用户数据的坏法** |
| 迁移完页都在、阅读器还是当没下过 | `meta.json` 没搬，或复核里漏了 meta 那一条 |
| 「已下载作品」显示 0 B 但明明有内容 | `measureStorage` 没走 store |
| 「已下载作品」正好是原来的两倍 | 迁移收尾没删源，或 `deleteAlbum` 失败被吞了 |
| 迁移卡在「迁移中…」永不结束，下载队列一直是「等待下载」 | `openGate()` 没在 `finally` 里 |
| 迁移**很慢**（几百毫秒/页） | 迁移误用了 `openSink`（走 `.part` → 改名）而不是 `openDirectSink`。改名要 65ms/页、查同名 28ms、查名字 7ms |
| 迁移跑完，但某本书本地读不到了 | 「单本失败继续搬」被改回来了，或失败的那本没拦住切换位置 |
| 「放弃迁移」看着像不能点 | `PageActionButton(primary = false)` 被改回描边按钮了 |
| 主页「下载位置」那行又被塞进路径 | 长字符串会把标题挤没。这一行只报**档位**（`downloadKindLabel`：应用私有目录 / 自定义文件夹），迁移中则报「迁移中…」 |
| **放弃迁移后主页那行没有值** | `valueText` 漏了「非迁移中」那一支（写完 `if (migration != null)` 就没写 else）。档位必须常显 |
| 设置页某行的**标题换行了**，或**右尖括号不见了** | `SettingsNavRow` 里标题被加回了 `weight` —— 不带权重的摘要会先量、吃掉整行。见「长路径把设置项标题挤换行了」 |
| 迁移中下载还在跑，两边同时写 | 容器构造时没根据 pending 关闸，或 `pump` 入口没判 `gateClosed` |
| 迁移完一次下载都失败 | 收尾的 `releaseGrant` 把正在用的那个授权释放了（`from == to` 的分支漏了） |
| 换机恢复备份之后一进设置页就报「文件夹不可用」 | **预期行为** —— `download_tree_uri` 跟着备份走了但 grant 没有 |
| 选择文件夹后弹「这个文件夹里已经有本应用不认识的内容」 | 目标根体检生效了。**这是正确的拒绝**，不是 bug |
| release 包里一点「选择文件夹」就闪退 | R8 裁掉了 provider 相关的东西；对比 debug/release 定位 |
