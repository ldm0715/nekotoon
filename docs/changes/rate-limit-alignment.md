# 按官方设计对齐限流

> ⚠️ **后续修正（同一天）**：本文第 2 条把官方退避套在了**域名降级链**上，
> 而那条链既违背「域名只由用户选」的原则、也不是官方机制（官方 `nextImg()` 无调用点）。
> 链已在 [`manual-image-domain-only.md`](manual-image-domain-only.md) 中删除，
> 退避改为作用于**同一条 URL**。本文保留当时的过程，当前行为以那份文档为准。

把 `docs/rate-limit.md` 从 APK 提取出来的官方限流参数，逐条落到客户端。
目标是**降低请求总量与突发**——这两点比并发数本身更决定会不会被封。

## 背景

出现 IP 被封之后，先从 `office/wnacg.apk` 反编译出了官方自己的限流设计
（见 [`rate-limit.md`](../rate-limit.md)）。对比后发现并发数其实基本对齐了
（下载并发官方 2、本项目也是 2），真正的放大器在别处：

1. **图片磁盘缓存每 6 小时全量失效一次**
2. **两条域名回退链没有任何节流**

## 改了什么

| 官方机制 | 官方值 | 改前 | 改后 |
|---|---|---|---|
| 阅读图片并发 `img` | 3 | 4 | **3** |
| 图片缓存 key | 去域名 + 去 query | 完整 URL | **`ImageHostMapper.cacheKey`** |
| 页级失败退避 | `min(30000, 2000×2^min(attempt-1,4))` | 无（背靠背重试） | **`RetryBackoff`** |
| 等待提示 | 8 秒切换文案 | 无 | **`ReaderPageImage` 的 `waitHint`** |
| 下载前查缓存 | `getCachePathAsync` | 无 | **查 Coil 磁盘缓存** |
| 下载并发 `dl` | 2 | 2 | 不变 |

### 1. 稳定缓存 key（收益最大）

新增 `ImageHostMapper.cacheKey()`，等价实现官方 `imgCacheKey`
（`office/work/wnacg.js` L599765）：

```
子域名去掉尾随数字（img5→img、t4→t）+ 路径去掉 query
```

挂在 `workSafeImageModel()` 上——已确认那是全 App **唯一**的 `ImageRequest` 构造点
（`AlbumCover` 与 `ReaderPageImage` 两个 `AsyncImage` 都走它）。

改前 Coil 用整个 URL 当 key，而 URL 里有两段易变部分：域名（换线路/降级会变）
与 `verify` 签名（6 小时 UTC 网格，一天变 4 次）。**等于每 6 小时把磁盘缓存清空一次。**

⚠️ **只设 `diskCacheKey`，不设 `memoryCacheKey`**：Coil 内存缓存存的是按尺寸解码后的位图，
马赛克档解码到 24px、正常档解码到显示尺寸，共用内存 key 会互相覆盖。
磁盘缓存存原始字节，与解码尺寸无关。详见 [`learning/08-images.md`](../learning/08-images.md) 第五节。

### 2. 页级退避

`RetryBackoff` 承载官方公式，两条路径共用：

- **阅读器**（`ReaderPageImage`）：`onError` 后先退避再换下一个候选域名。
  以前是立即 `attempt += 1`，6 个候选域名背靠背打完 —— 一个失败页就是一次 6 连发。
  加了 `backingOff` 门闩，因为 `AsyncImage` 对同一次失败会连报多次 `onError`。
- **下载**（`DownloadRepo.fetchPage`）：候选域名之间同样按公式等待。
  这里尤其要紧：`ThrottleInterceptor` 的同域间隔是**按 host 记**的，
  而每个候选都是不同 host —— 等于 200ms 间隔对回退链**完全不生效**。

### 3. 下载前先查图片缓存

官方 `doPage` 下载前先 `getCachePathAsync(imgCacheKey(url))`，命中就复用本地文件。
本项目 `filesDir` 与 Coil 的 `cacheDir/image_cache` 互不相干，
**在线读过的书再下载 = 全量重下**。

`DownloadRepo` 新增注入的 `copyFromImageCache: (key, dest) -> Long`，
真实实现在 `AppContainer` 里用 `diskCache.openSnapshot(key)` → `snapshot.data` 复制。
做成注入的 lambda 是为了让 `DownloadRepoTest` 不依赖 `ImageLoader`。

复制必须在 `Snapshot` 还开着的时候做 —— 关掉之后这条缓存就可能被 LRU 淘汰掉。

### 5. 等待提示

官方阅读器在页面迟迟不出来时按**已等待秒数**给反馈（Fn #14085）：
不到 8 秒显示「圖片較大請稍候」，等满 8 秒换成「已等待 {s} 秒,較大圖片需要更久」。

这条**不是可选的装饰**，是退避的配套件：加上第 2 项的逐页退避之后，
6 个候选域名全失败最长要 `2+4+8+16+30 = 60` 秒才轮到「加载失败 / 重试」出口。
没有提示的话，这 60 秒用户只能盯着一块空白页 —— 比改之前（快速失败 + 立刻给重试按钮）
**体验更差**。

实现放在 `ReaderPageImage` 里，`waitHint` 参数控制（阅读器开，九宫格缩略图关）。
秒数**按页累计、不随 attempt 归零** —— 官方那句「已等待 {s} 秒」说的是这一页总共等了多久。

两处与官方不同，都是为了本项目没有占位图这个前提：

- **宽限 2 秒**才显示。官方从 0 秒就显示，但本项目页面加载时那块区域本来就是空的，
  照搬会让每一张正常加载的图都闪一下「图片较大」，快速翻页时尤其乱。
- **文案用简体**（本项目其余 UI 也是简体）。

## 请求计数器

`RequestCounter`：只记数、不改行为，按 `用途 + host` 分桶，每 50 个请求往 logcat
打一行汇总（tag `ReqCount`）。装在拦截器链最外层，被限速拦住的请求也算得到。

存在的理由：本项目所有限流参数此前都是**估**出来的。有了它，
「读同一本书两次，第二次图片请求数≈0」这类结论就是读出来的，不是推出来的。

## 顺带修的 bug（非官方设计）

`DownloadWorker` 的 `signatureRefreshes` **成功后从不重置**，实际是整本累计，
与变量名/注释写的「**连续**失效」不符。495 页的书碰上 3 次分散的 403 就整本失败。
现在一页成功就归零。

## 没做的事

- **不给图片加同域间隔**：官方没有，它靠页级退避。加了是自造。
- **不做 429 冷却**：官方根本不读 `Retry-After`/429。
- **不加并发设置 UI**：官方有 `img`/`pf`/`dl` 滑杆，本轮按官方默认值写死。
- **不动预读**：横排的 `beyondViewportPageCount = 1` 前后各 1 页 = 2 页，
  与官方 `pf = 2` 的**总量**一致，只是方向不同（官方只往后）。
  官方是单向翻页阅读器，本项目双向，所以保留双向。

## 测试

新增 `ImageCacheKeyTest`（10 条）与 `RetryBackoffTest`（4 条），
`WorkSafeGuardTest` 加一条源码扫描守卫：必须设 `diskCacheKey` 且不许出现 `memoryCacheKey`。
全部 JVM 单测 **74 条**通过（原 59 条）。

## 验证方式

真机读同一本书两次，过滤 logcat 的 `ReqCount`：

- 第一次：`image <host>` 分桶应有约等于页数的请求
- 第二次：**应≈0**（缓存命中）

这是缓存 key 是否生效最直接的证据。
