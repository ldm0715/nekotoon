# 14 · 后台任务与 WorkManager

> 「下载一整本漫画，用户可以退出应用，下完之前别丢」——
> 这件事的正确工具是 WorkManager。

## 一、先搞清有哪几种「后台」

Android 的「后台」有好几个层级，**选错工具是常见错误**：

| 工具 | 适合 | 进程被杀后 |
|---|---|---|
| `Thread` / 协程 + `viewModelScope` | 界面还开着时的事 | **没了** |
| `Service` | 用户明确知道在跑的事 | 容易被杀 |
| 前台服务（`setForeground` + 通知） | 用户正在感知的持续任务（导航、音乐） | 存活，但**必须有常驻通知** |
| `WorkManager` | **可延迟、可保证完成**的任务（上传、下载、同步） | **重启后继续** |
| `AlarmManager` | 精确的时刻唤醒 | 不保证 |

**本项目选 WorkManager 的理由**：

1. **它保证完成** —— 任务状态持久化在它自己的数据库里，进程被杀、手机重启，
   条件满足时会重新跑
2. **不需要通知权限**，不用起前台服务（用户没有「正在下载」的强感知需求）
3. **它自带重试与退避**，不用自己写

---

## 二、最小可用形态

### 1. 依赖

```toml
work = "2.11.2"
androidx-work-runtime = { group = "androidx.work", name = "work-runtime", version.ref = "work" }
```

⚠️ **不要加 `work-runtime-ktx`** —— 它在 2.11 已经是空壳，`CoroutineWorker` 就在 `work-runtime` 里。

### 2. 写一个 Worker

```kotlin
class DownloadWorker(
    appContext: Context,
    params: WorkerParameters,
    private val container: AppContainer,      // ← 构造函数注入
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val aid = inputData.getLong(KEY_AID, -1L)
        if (aid <= 0L) return Result.failure()
        ...
        return Result.success()   // 或 Result.retry() / Result.failure()
    }
}
```

三个返回值的意思：

| 返回 | 含义 |
|---|---|
| `Result.success()` | 干完了 |
| `Result.retry()` | 这次没成，**按退避策略过一会儿再试**（`runAttemptCount` 会 +1） |
| `Result.failure()` | 没救了，别再试 |

`doWork()` 是个 **`suspend` 函数** —— 这是 `CoroutineWorker` 相对 `Worker` 最大的好处，
可以直接写 `delay()`、调挂起函数，不用回调嵌套。

### 3. 入队

```kotlin
val request = OneTimeWorkRequestBuilder<DownloadWorker>()
    .setInputData(workDataOf(DownloadWorker.KEY_AID to aid))
    .setConstraints(
        Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build(),
    )
    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
    .build()

WorkManager.getInstance(context)
    .enqueueUniqueWork("download-$aid", ExistingWorkPolicy.KEEP, request)
```

- **`Constraints`** —— 「没网就别跑」。条件不满足时任务排队等着，不消耗资源
- **`setBackoffCriteria`** —— `Result.retry()` 后等多久
- **`enqueueUniqueWork` + `ExistingWorkPolicy`** —— 同一本不要重复入队。
  `KEEP` = 已在跑/排队就忽略；`REPLACE` = 取消旧的换新的

> ⚠️ 版本细节：2.11 的 `enqueueUniqueWork` 收的是 **`OneTimeWorkRequest`** 而不是父类
> `WorkRequest`。局部变量声明成父类会「找不到重载」。

---

## 三、★★ 让 Worker 拿到依赖：WorkerFactory

`Worker` 是由 WorkManager **反射构造**的，默认只认 `(Context, WorkerParameters)` 两个参数。
你要注入 `AppContainer` 就必须给一个工厂：

```kotlin
class AppWorkerFactory(private val container: AppContainer) : WorkerFactory() {
    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters,
    ): ListenableWorker? = when (workerClassName) {
        DownloadWorker::class.java.name -> DownloadWorker(appContext, workerParameters, container)
        else -> null      // null = 「不是我管的」，交给默认工厂
    }
}
```

### ★★ 陷阱：`Configuration.Provider` 在本版本已经不生效

官方文档会让你在 `Application` 上实现 `Configuration.Provider`：

```kotlin
class App : Application(), Configuration.Provider {
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(AppWorkerFactory(container)).build()
}
```

**但在 WorkManager 2.11 上这不管用。** 反编译 `androidx.work.WorkManagerInitializer`
（`androidx.startup` 那个）可以看到，它的 `create()` 里**根本没有 `instanceof
Configuration$Provider` 分支**，永远用默认配置初始化：

```
12: new           androidx/work/Configuration$Builder
19: invokevirtual Configuration$Builder.build
22: invokestatic  WorkManager.initialize
```

**症状**：下载刚入队就 FAILED，日志里是

```
E WM-WorkerFactory: Could not instantiate DownloadWorker
E WM-WorkerFactory: java.lang.NoSuchMethodException: DownloadWorker.<init> [Context, WorkerParameters]
E WM-WorkerFactory:   at WorkerFactory.createWorkerWithDefaultFallback$fallbackToReflection
```

—— 你的工厂从没被调用，WorkManager 回退到反射，而 Worker 没有那个两参数构造函数。

**修法**：在 Manifest 里**移除**默认初始化器，改成自己手动初始化。

```xml
<manifest xmlns:tools="http://schemas.android.com/tools">
    <application ...>
        <provider
            android:name="androidx.startup.InitializationProvider"
            android:authorities="${applicationId}.androidx-startup"
            android:exported="false"
            tools:node="merge">
            <meta-data
                android:name="androidx.work.WorkManagerInitializer"
                android:value="androidx.startup"
                tools:node="remove" />
        </provider>
    </application>
</manifest>
```

```kotlin
override fun onCreate() {
    super.onCreate()
    container = AppContainer(this)
    runCatching { WorkManager.initialize(this, workManagerConfiguration) }
}
```

> **教训**：`androidx.startup` 那套「自动发现配置」的机制，在库版本演进中可能会变。
> 遇到「我明明配了却不生效」，**去反编译看它到底怎么读配置**比反复试快得多：
>
> ```bash
> unzip -o -q work-runtime-2.11.2.aar classes.jar
> "$JAVA_HOME/bin/javap" -classpath classes.jar -c androidx.work.WorkManagerInitializer
> ```

---

## 四、★ 取消、暂停，与状态归位

### `onStopped()` 覆盖不了

直觉写法：

```kotlin
override fun onStopped() { /* 记录「已暂停」 */ }   // ❌ 编译错误
```

`CoroutineWorker.onStopped()` 是 **final** 的。Worker 被取消时：
**协程会被取消**，`doWork()` 里抛 `CancellationException`。

所以状态归位只能这样做：

```kotlin
override suspend fun doWork(): Result {
    val aid = inputData.getLong(KEY_AID, -1L)
    return try {
        run(aid)
    } catch (e: CancellationException) {
        markPausedQuietly(aid)     // 注意用另一个作用域，见下
        throw e                    // 取消要继续往上抛，不要吞掉
    }
}

private fun markPausedQuietly(aid: Long) {
    container.appScope.launch {   // ← 不能用自身作用域，它已经被取消了
        runCatching { container.downloadRepo.markPausedIfRunning(aid) }
    }
}
```

### ★ 别把「已取消」覆盖成「已暂停」

**谁先写状态，谁说了算。** 本项目的约定：

- **用户点「取消」** → 调度侧*先*写 `CANCELLED`，*再* `cancelUniqueWork()`
- Worker 收到取消信号后写状态时，**只改 `RUNNING` / `QUEUED` 的行**

```kotlin
suspend fun markPausedIfRunning(aid: Long) {
    val existing = dao.get(aid) ?: return
    if (existing.status == DownloadStatus.RUNNING || existing.status == DownloadStatus.QUEUED) {
        dao.upsert(existing.copy(status = DownloadStatus.PAUSED))
    }
}
```

顺序反了（先 cancel 再写），Worker 的取消回调就会把 `CANCELLED` 改写成 `PAUSED` ——
用户看到「已取消」的下载自己变成了「已暂停」。

### ★ 进程被杀时的状态是「脏」的

应用被系统杀掉时**没有任何回调**，数据库里会留着 `RUNNING`。
WorkManager 那边的任务其实还在，会在条件满足时重跑 —— 所以 UI 上写「下载中」是错的。

本项目在冷启动时统一归位：

```kotlin
// AppContainer.init
scope.launch { database.downloadDao().requeueUnfinished(System.currentTimeMillis()) }
```

```sql
UPDATE downloads SET status = 'QUEUED' WHERE status = 'RUNNING'
```

---

## 五、★ 前台和后台要抢资源吗

本项目有三类网络请求，**并发额度是分开的**：

| 用途 | 并发 | 为什么要分开 |
|---|---|---|
| API | 4 | — |
| 图片 / 前台阅读 | 3 | — |
| **后台下载** | 2 | 见下 |

**为什么下载必须独立一个 client**：如果复用阅读器那个 `imageClient`，
后台下载会把它那 3 个并发额度长期占满，**阅读器每翻一页都要排在若干个 60s 超时的下载请求后面**。
阅读体验直接崩。

代价是理论峰值变成 2 + 3 = 5，略高于「全局 ≤ 4」那条建议值。
但那条本身是未经压测的保守估计，而且下载是**用户主动触发**、并发只有 2。
真撞上风控再把两者改成共享一个信号量即可。

> **通用原则**：**「用户正在等的」和「后台慢慢跑的」要资源隔离。**
> 让后台任务能和前台抢带宽/连接池/线程，用户就会感觉到卡。

---

## 六、★ 断点续传：先想清楚「粒度」

「断点续传」直觉上是指 HTTP `Range` 请求（从第 N 字节接着下）。但它有个前提：
**服务端要支持 `Range`**。

本项目**没有验证过上游支持 Range**，所以方案不建立在它之上 ——
退一档做成**「以「页」为粒度」**的续传：

```kotlin
val file = repo.pageFile(aid, index)
if (file.exists() && file.length() > 0) {   // 已经下好这一页
    index++
    continue                                 // 跳过
}
```

好处是：**不依赖任何服务端能力、失败重试永远安全、天然幂等**。
坏处是：一页下到 90% 断了，那一页要重下 —— 对几百 KB 的图片完全可以接受。

配套的细节：
- **先写 `.part` 再 rename** —— 中断时不会留下一个「看起来下好了」的半截文件
- 启动时清掉上次残留的 `.part`
- **文件命名用数组下标、固定宽度**（`page_%05d.img`），保证字典序 == 下标序
- **发请求之前先查 Coil 的图片磁盘缓存** —— 见下

### ★ 下载前先查图片缓存

在线读过的页已经躺在 Coil 的磁盘缓存里了。再下载时如果直接发请求，
等于**把同一张图又下一遍**。

官方 `doPage` 的做法是先 `getCachePathAsync(imgCacheKey(url))`，
命中就复用本地文件。本项目照做：`DownloadRepo` 拿一个注入的
`copyFromImageCache(key, dest) -> Long`，`AppContainer` 用
`imageLoader.diskCache.openSnapshot(key)` 实现。

能这样做的前提是**读图和下载共用同一个缓存 key**
（`ImageHostMapper.cacheKey`，见 08 篇第五节）—— key 不稳定的话这一步永远 miss。

⚠️ 复制必须在 `Snapshot` **还开着**的时候做完。关掉之后那条缓存随时可能被
LRU 淘汰，之后再去读文件路径就是读到空气。

> 若日后确认支持 `Range`，加 `.part` 续写即可，目录约定已经留好，数据库不用动。

---

## 七、★ 任务的边界要划清楚

下载这条链路上有三件事容易混在一起，本项目刻意分开：

| 触发 | 谁负责 |
|---|---|
| 重拉页列表（换新签名） | Worker 自己，**每次启动都做** |
| 403 = 签名过期 → 重拉 | Worker 自己，**连续 2 次**（一页成功就归零） |
| 404 / 5xx / 断网 → 原地重试 | `DownloadRepo.fetchPage` 先按退避重试同一条 URL，再不行 `Result.retry()` 交给 WorkManager |

**关键是把「可重试的错误」和「必须改变策略的错误」区分开**：

- **403 不重试** —— 那是签名过期，重试多少次都一样，只能重拉 `act=pages`
- **404 / 5xx / `IOException` 才重试** —— 那才是这条路暂时不通
- **200 但返回 `text/html`** → `Result.failure()` —— 服务端给了错误页，重试一万次都一样

⚠️ **重试 = 「同一条 URL 按退避再试」，不是「换一个图片域名」。**
图片域名全局只有一个（用户在设置页选的），程序不会替用户换 ——
2026-09-18 删掉了自动换域名的降级链。详见 08 篇。

不区分的话，最常见的结果是「无限重试但永远不成功」，既费电又费流量。

**还有一条**：**前提条件变了要立刻失败，别硬着头皮继续**。
比如下载途中发现作品页数变了（被重新上传过），
那么「数组下标 ↔ 页」的映射已经整体错位，**已下好的文件不再对应正确的页** ——
这时接着下比失败更糟。

---

## 八、本项目里的位置

| 文件 | 看什么 |
|---|---|
| `data/download/DownloadWorker.kt` | Worker 主循环、403 处理、取消归位 |
| `data/download/DownloadScheduler.kt` | 入队 / 暂停 / 恢复 / 取消，与 `AppWorkerFactory` |
| `data/repo/DownloadRepo.kt` | 文件布局、`meta.json`、单页下载与结果分类 |
| `data/net/HttpClients.kt` | `download(dns)` —— 独立的并发额度 |
| `App.kt` | 手动 `WorkManager.initialize` |
| `AndroidManifest.xml` | `tools:node="remove"` 掉默认初始化器 |
| `app/src/main/res/xml/backup_rules.xml` | 备份排除（见下） |

## 九、附：别忘了把下载目录排除出备份

`android:allowBackup="true"` 时，**应用私有目录也会被 Auto Backup 扫描**。
一部 495 页的漫画 ≈ 280MB，会撑爆 25MB 的配额，
后果是**整个备份静默失败** —— 用户换机时才发现什么都没备份上。

```xml
<!-- res/xml/backup_rules.xml（API ≤ 30） -->
<full-backup-content>
    <exclude domain="file" path="downloads/" />
</full-backup-content>

<!-- res/xml/data_extraction_rules.xml（API 31+） -->
<data-extraction-rules>
    <cloud-backup><exclude domain="file" path="downloads/" /></cloud-backup>
    <device-transfer><exclude domain="file" path="downloads/" /></device-transfer>
</data-extraction-rules>
```

```xml
<application
    android:dataExtractionRules="@xml/data_extraction_rules"
    android:fullBackupContent="@xml/backup_rules" ... >
```

## 延伸

- [WorkManager 官方文档](https://developer.android.com/topic/libraries/architecture/workmanager)
- [后台任务总览](https://developer.android.com/develop/background-work/background-tasks)
