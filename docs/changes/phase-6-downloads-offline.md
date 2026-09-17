# Phase 6 —— 下载与离线阅读

**日期**：2026-09-17 ｜ 前一阶段见 [phase-5-line-pinning-and-image-domains](phase-5-line-pinning-and-image-domains.md)

## 做了什么

WorkManager 下载队列 + 应用私有目录存储 + 断网离线阅读。
真机验：`aid=385414`（67 页）→ 10.7MB 落盘 → 断网后可从书架直接读。

## 与原计划的两处偏离

### 1. 不做 SAF

原计划是 `ACTION_OPEN_DOCUMENT_TREE` 让用户选目录。**放弃了**：

- 要处理 persistable URI 授权、`DocumentFile` 逐文件写入慢
- 用户可能选到不可写或已卸载的目录
- 失败面很大，而换来的只是「文件在文件管理器里可见」

改成直接落 **`filesDir/downloads/{aid}/`** —— **零权限、零 SAF 坑**。
日后要「导出到…」再单独加，那时它只影响导出这一个动作，不影响下载主链路。

⚠️ 但 **`filesDir` 必须排除出 Auto Backup**：一部 495 页的漫画 ≈ 280MB，
进备份会撑爆 25MB 配额并导致**备份静默失败**（用户换机时才发现什么都没备份上）。
所以加了 `res/xml/backup_rules.xml`（API ≤ 30）和 `res/xml/data_extraction_rules.xml`（API 31+），
两份都排除 `domain="file" path="downloads/"`。

### 2. 续传是「页」粒度，不是「字节」粒度

**HTTP Range 支持上游未确认**，所以不建立在它之上：页文件已存在且非空就跳过。

若日后确认支持 Range，加 `.part` + `Range` 即可，目录约定已经留好（`page_00000.part` → rename），
DB 不用动。

## 核心设计：短时效签名

`verify` 只有 **0～6 小时**有效期（见 `reader-api.md` §5.3），所以「存下 URL 慢慢下」不成立。
`DownloadWorker` 的三条规则：

1. **每次启动都重拉 `act=pages`** —— Worker 可能在任何时刻被 WorkManager 唤醒
2. **403 ≠ 网络错误** —— 它是**签名过期**的信号，换图片域名重试完全没用，
   唯一有效的动作是重拉页列表（上限 2 次）
3. **页粒度续传**

⚠️ **页数变化必须直接失败**：作品被重新上传后，「下标 ↔ 页」的映射整体错位，
已下好的文件不再对应正确的页。接着下比失败更糟。

## 存储布局

```
filesDir/downloads/{aid}/
├── meta.json          ← pageCount / dims / title / cover(原始) / finishedAt
├── page_00000.img
└── ...
```

- 文件名用**数组下标**、固定 5 位十进制。**绝不从 URL 抠页号**（位数不固定：
  `0001.webp` vs `001.webp`），固定宽度还让字典序等于下标序
- 后缀固定 `.img`：Coil 用 `BitmapFactory` 按内容嗅探格式、不看扩展名，
  固定后缀避免「同一页重下后扩展名变了」产生孤儿文件
- 先写 `.part` 再 rename：中断时不会留下一个「看起来下好了」的半截文件

### ⚠️ 为什么没有 `download_pages` 表

「这一页下没下」用 `File.exists() && length() > 0` 就能确定，495 行/本的表不换来任何能力。
而且**磁盘才是唯一事实来源**：DB 和文件不同步时（用户清缓存、写入中断、备份恢复）
表会撒谎，文件不会。DB 只做「有哪些本子、进度多少」的索引。

## 并发：下载有独立的 client

**不要复用 `imageClient`**：它的 `ThrottleInterceptor(0, 4)` 只有 4 个 permit，
后台下载会长期占满，阅读器每翻一页都要排在若干个 60s 超时的下载后面 —— 阅读体验直接崩。

新增 `HttpClients.download(dns)`：独立连接池 / 超时 / permit，并发 **2**、同域名间隔 200ms。

## 踩到的三个坑（都很难查）

### ① WorkManager 2.11 的 `Configuration.Provider` 已经不生效

**症状**：下载一入队就 `FAILED`，日志里：

```
E WM-WorkerFactory: Could not instantiate DownloadWorker
E WM-WorkerFactory: java.lang.NoSuchMethodException: DownloadWorker.<init> [Context, WorkerParameters]
E WM-WorkerFactory:   at WorkerFactory.createWorkerWithDefaultFallback$fallbackToReflection
```

**根因**：`androidx.work.WorkManagerInitializer`（`androidx.startup` 的）**无条件用
`Configuration.Builder().build()` 初始化**，完全不看 `Configuration.Provider`。
反编译确认它的 `create()` 里**没有 `instanceof Configuration$Provider` 分支**：

```
12: new           androidx/work/Configuration$Builder
19: invokevirtual Configuration$Builder.build
22: invokestatic  WorkManager.initialize
```

所以自定义 `WorkerFactory` 永远不会被调用，WorkManager 回退到反射构造 Worker，
而我们的 Worker 没有 `(Context, WorkerParameters)` 构造函数。

**修法**：在清单里 `tools:node="remove"` 掉那个 meta-data，改由 `App.onCreate` 手动初始化：

```xml
<provider android:name="androidx.startup.InitializationProvider"
          android:authorities="${applicationId}.androidx-startup"
          android:exported="false" tools:node="merge">
    <meta-data android:name="androidx.work.WorkManagerInitializer"
               android:value="androidx.startup" tools:node="remove" />
</provider>
```

```kotlin
override fun onCreate() {
    ...
    runCatching { WorkManager.initialize(this, workManagerConfiguration) }
}
```

（`Configuration.Provider` 在 2.11 是 Java 风格的 `getWorkManagerConfiguration()`，
Kotlin 侧写成 `override val workManagerConfiguration` 是对的，这不是问题所在。）

### ② `enqueueUniqueWork` 收的是 `OneTimeWorkRequest` 不是 `WorkRequest`

2.11 的签名是：

```
Operation enqueueUniqueWork(String, ExistingWorkPolicy, OneTimeWorkRequest)
Operation enqueueUniqueWork(String, ExistingWorkPolicy, List<OneTimeWorkRequest>)
```

局部变量声明成父类 `WorkRequest` 会「找不到重载」。

### ③ `CoroutineWorker.onStopped()` 是 final 的

覆盖不了。所以「取消时把状态归位」只能挂在 `doWork` 的 `CancellationException` 分支上，
而且要换 `AppContainer.appScope`（自身作用域已经被取消了）。

⚠️ 归位时只能改「RUNNING / QUEUED」的行：用户主动取消时调度侧已经写了 `CANCELLED`，
无条件覆盖会把「已取消」变成「已暂停」。

另外 `DownloadDao.requeueUnfinished()` 在应用冷启动时把残留的 `RUNNING` 收回 `QUEUED` ——
WorkManager 那边的任务**仍然存在**会在条件满足时重跑，所以 UI 上写「排队中」才对。

## 离线阅读

`ReaderViewModel.load()` 三级取数：

1. `downloads.localPagesOrNull(aid)` 完整 → **一个网络请求都不发**，`PageSource.LOCAL`
2. 否则联网拉，并 `overlayLocal` 给已有本地文件的页**逐页打上标记**（下了一部分时也有用）
3. 网络也失败 → 报错。**不退化成一笨不完整的书**，那样更让人困惑

⚠️ `PageImage` 里 **`localFile != null` 时不进域名降级链** —— 离线时换域名毫无意义。

## 相关

- 收尾时定位到的那个「永远转圈」是另一类问题，见
  [stateflow-stale-snapshot-clobber](stateflow-stale-snapshot-clobber.md)

## 附：别用 `curl` 判断图片能不能下

调试期间我用 `curl`（PC 和 Android 的 `/system/bin/curl` 都试过）请求替换域名后的图片 URL，
**两条路径都拿到 Cloudflare 的 403 拦截页**，而同一时刻 API 域名返回 200 ——
一度让人以为「域名替换失效了」。

实际上：**403 是 CF 拦脚本流量（UA / TLS 指纹），跟 App 的路径无关。**
`HttpClients.image` / `download` 走的 OkHttp 请求一路 200，
67 页全部下下来了（`page_00000.img` = 246900 字节，是真实图片）。

判断「图片到底能不能加载」要用**真实路径**：

```bash
adb logcat -s Http:V        # imageClient 挂了 BASIC 级日志，会打出 URL 与响应码
```

⚠️ 但这个办法有个前提：**显示级别不能是「不出图」** ——
那个档位 `workSafeImageModel` 直接返回 null，Coil 根本不发请求，logcat 会是空的
（看起来像「加载失败」，其实是「没请求」）。
