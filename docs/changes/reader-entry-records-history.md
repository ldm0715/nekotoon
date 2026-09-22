# 进阅读器也算一笔浏览记录

## 做了什么

`browse_history` 的写入点从**一处**变成**两处**：

| 触发 | 位置 |
|---|---|
| 详情接口加载成功（原来就有） | `DetailViewModel.load()` |
| 进入阅读器且页列表就位（这次加的） | `ReaderViewModel.load()` → `LibraryRepo.recordRead` |

`LibraryRepo.recordRead` 里原来只 `upsertAlbum(meta)`，现在走 `dao.recordViewed(meta, at)` ——
已有的 `@Transaction` 方法，元数据 + 浏览记录一起写，和详情页那条路径共用同一段代码。

阅读器侧多了一个**元数据兜底**（`ReaderViewModel.downloadAlbum()`）：
`localAlbum() ?: downloadAlbum()`，后者从 `downloads` 表合成一份
（`LibraryRepo.DownloadEntity.toAlbumEntity()`：只有标题 / 封面 / 页数）。

## 为什么

浏览记录以前**只由详情页写**，而书架三个 tab（收藏 / 浏览记录 / 已缓存）点一下是
**直接进阅读器**的（`AppNav.kt` 的 `onContinueReading`，注释写着「少一跳」）——
从收藏列点开一本读完退出，浏览记录里**根本没有这本**。

还有一档更深的：从列表页的 ⬇ 直接入队下载的书（`addAlbumToQueue` 只写 `downloads`），
`albums` 表里从来没人为它写过行。而 `observeHistory()` 是
`browse_history JOIN albums` 的**内连接** —— 光补浏览记录也会被整个丢掉。
所以「补写」这件事必须连元数据一起解决，这就是那个下载表兜底的由来。

## 关键决定与坑

★ **阅读器是「真的读过」的唯一漏斗**，就在这儿补。
备选是「在书架的 `onContinueReading` 里写一笔」，否掉了：那是第二个实现点，
而且覆盖不到将来别的进入路径 —— 从详情页进阅读器那条路径也不该靠它。

★ **两条路径共用 `dao.recordViewed`**，没有第二条插入语句。它已经是 `@Transaction`
（`upsertAlbum` + `upsertHistory`），重复盖同一本只是刷新 `viewedAt`，无害。

★ **元数据一律本地取，阅读器加载路径仍然零网络请求。**
`localAlbum()` 的既有约束（`docs/rate-limit.md`）没被打破：下载表那条也是纯本地
（`DownloadRepo.get`，主键单行查询）。**别为了「拿不到元数据」在这儿加请求。**

⚠️ **`meta == null` 时不写浏览记录，这是有意的** —— 内连接会把「有浏览记录但没元数据」
的行整个丢掉，写了等于没写。而不是「忘了处理」。

⚠️ 合成的那份元数据**不重新打时戳**：`AlbumEntity.updatedAt` 的语义是「最后一次写元数据
的时间」，用本地已有那份原样 upsert；下载表兜底那份才用 `now`。
`category` / `author` 留空 —— 下载表里没这两列，而所有读这两列的界面本来就按
「空白整块不显示」处理（`CachedTab` / `DownloadsScreen` 的 `takeIf { it.isNotBlank() }`）。

⚠️ **只有加载成功才记**。页列表失败（断网 + 本地没有）直接 `return@launch`，
不写浏览记录也不写进度。

★ **顺带修好一件事**：从没进过详情页的缓存书，阅读器顶栏现在也有标题了 ——
那条 `_state.album` 原来恒为 `null`。

## 别踩回去

- ⛔ **别把 `recordRead(aid, meta = null, ...)` 写回去** —— 那正是这个 bug。
- ⛔ **别在阅读器的加载路径上加网络请求**（想补元数据，用 `localAlbum()` / `downloadAlbum()`）。
- ⛔ **别把 `recordRead` 里那个 `if (meta != null)` 去掉**，去掉了就是上面那条内连接自欺。

## 验收清单

| # | 通过的样子 | 失败的样子 |
|---|---|---|
| A1 | 收藏列点一本 → 进阅读器 → 退出 → 浏览记录里出现这本，时间显示今天 | 浏览记录里没有它（写入点没接线 / 元数据为 null 被跳过） |
| A2 | 长时间停在收藏列读完整本，返回后这本在浏览记录**最前面** | 排在中间或不在（只写了进度没写浏览） |
| B1 | 从列表页的 ⬇ 入队下载一本、**全程不开详情页** → 已缓存点开读一下 → 退出 → 浏览记录里有它 | 已缓存里看得到、浏览记录里没有（下载表兜底没生效） |
| B2 | 同上那本，阅读器顶栏显示标题 | 顶栏空白（`_state.album` 只走了 `localAlbum()`） |
| C1 | 打开详情页但不读 → 浏览记录里立刻有它 | 详情页那条路径被改坏了（两条路径必须都在） |
| D1 | 断网 + 本地无缓存 → 阅读器报错 → 浏览记录里**没有**新增 | 失败也记了一笔（写在了 `ready` 之前） |
| E1 | 已缓存列里那本的**类别**仍整块不显示（不是「未分类」） | 出现一个空胶囊（把空串当成了有值） |
