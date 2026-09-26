# 架构

NekoToon —— Kotlin + Jetpack Compose 的第三方客户端。
全部功能基于站点**自有 API**，不解析 HTML、不需要登录、不用 WebView。
无广告、无追踪、无账号、零遥测。

配套：[`rules/ui-design.md`](./rules/ui-design.md) · [`rules/frontend.md`](./rules/frontend.md)

---

## 1. 技术栈

| 用途 | 选型 |
|---|---|
| 语言 / UI | Kotlin · Jetpack Compose · **Material 3（不含 Material 2）** |
| 网络 | OkHttp · Retrofit · kotlinx.serialization |
| 图片 | Coil 3（复用带 DoH 的 `OkHttpClient`） |
| 本地存储 | Room（书架 / 进度 / 历史 / 下载 / 分组）· DataStore（设置） |
| 导航 | Navigation Compose |
| 后台任务 | WorkManager（**没有前台服务**，见 §5 / §9） |
| 配色生成 | MaterialKolor（种子色派生整套 M3 配色） |
| 依赖注入 | **手写 `AppContainer`**（不用 Hilt：避免 KSP 注解处理增加构建失败面） |
| 测试 | JUnit 4 + MockWebServer（仅网络层） |

**单模块**（`:app`）。

## 2. 构建

| 项 | 值 |
|---|---|
| JDK | 17（编译目标）；开发环境 21 |
| Gradle | **9.7.1**（wrapper 指向腾讯镜像） |
| AGP | **9.3.2** |
| Kotlin / KSP | **2.3.21** / **2.3.12** |
| Compose BOM | **2026.09.00** |
| material3 | **1.5.0-alpha28**（显式覆盖 BOM；Expressive 只在 alpha 线） |
| compileSdk / `compileSdkMinor` | **37 / 0**（API 37 起按小版本发布平台包，不写 minor 会找不到 target） |
| targetSdk / minSdk | 36 / 26 |
| Room / WorkManager / Coil / OkHttp | 2.8.5 / 2.11.2 / 3.5.0 / 5.4.0 |

- 仓库：阿里云镜像排在 `google()` / `mavenCentral()` **之前**（本机网络下 `dl.google.com` 不稳）。
- `gradle.properties` 里 `android.builtInKotlin=false` + `android.newDsl=false` 是
  **技术债**，官方将在 AGP 10 移除这两个 opt-out。
- release 开 R8（`isMinifyEnabled` + `isShrinkResources`）；签名凭据从 `local.properties` 读，
  缺失则退回未签名 APK 而不报错。
- Room schema 导出到 `app/schemas/`（**进 git**，当前 v4）。
- `AndroidManifest.xml` 刻意没有 `android:icon`；也移除了 `androidx.startup` 的
  `WorkManagerInitializer`（见 §4）。
- **运行时权限只有两条**：`WRITE_EXTERNAL_STORAGE`（带 `maxSdkVersion="28"` —— 29+ 写相册零权限）
  与 `POST_NOTIFICATIONS`（33+；申请挂在下载页的「开始」动作上，**被拒只降级** ——
  下载照跑，只是通知栏里没有）。其余全是普通权限。
- **不启动前台服务**（见 §5 / §9）。⚠️ 合并后的 manifest 里会出现 `FOREGROUND_SERVICE` /
  `WAKE_LOCK` / `RECEIVE_BOOT_COMPLETED` —— 那是 work-runtime 自己的声明合并进来的，
  不是我们的，我们一次都不 `startForeground`。别照着合并产物去改。

## 3. 目录结构

```
app/src/main/java/com/nekotoon/app/
├── App.kt                 Application：建容器（注入脱敏函数）、初始化 WorkManager、
│                          Coil 工厂、JankMonitor
├── MainActivity.kt        FragmentActivity：主题解析、窗口底色、edge-to-edge、两层启动门、
│                          通知带进来的 tab 请求
├── di/AppContainer.kt     手写依赖容器
├── data/
│   ├── api/               WnacgService · ApiUrls · ApiException · dto/
│   ├── net/               DohDns · LineManager · ProbeSequence · ImageHostMapper
│   │                      ImageDomainProbe · HttpClients · ProxyDetector · RetryBackoff
│   │                      WebdavUrl · WebdavClient
│   ├── db/                LibraryDatabase(v4) · LibraryDao · DownloadDao · 实体
│   ├── download/          DownloadScheduler · DownloadWorker · DownloadNotifier
│   │                      DownloadRepo 的存储层 · DownloadStore（PrivateStore / TreeStore）
│   │                      DownloadLocation · DownloadMigrationWorker
│   ├── log/               ErrorLog —— 崩溃与严重错误的落盘（见 §5）
│   ├── prefs/             SettingsStore · LockStore · WebdavStore · AppLock · SearchHistory
│   ├── repo/              BrowseRepo · DetailRepo · ReaderRepo · LibraryRepo
│   │                      DownloadRepo · BackupRepo · BackupPlan
│   ├── backup/            BackupFile
│   └── storage/           StorageUsage
└── ui/
    ├── theme/             Palette · Colors · Shape · Sizes · Spacing · Type · Motion · Theme
    ├── nav/               AppNav（路由 + tab pager + 转场）· PageChrome
    ├── common/            全部共用组件（封面、卡片、列表、设置行、按钮、工具条…）
    ├── home/ browse/ ranking/ search/ detail/ reader/ shelf/ downloads/ settings/
    ├── lock/              应用锁（PIN / 手势 / 生物识别）
    └── proxy/             启动代理检测门禁
```

## 4. 启动链路

```
App.onCreate
  ├── ErrorLog.install(this)              ⚠️ 必须最先：容器构造里就有可崩点（见 §5）
  ├── AppContainer(this, ::maskedTitle)   建全部单例；同步读两项设置（见 §5）
  │                                       ⚠️ 第二个参数是标题脱敏函数，见 §5
  │                                       构造失败会记进错误日志，再原样抛出
  ├── JankMonitor.start
  └── WorkManager.initialize              ⚠️ 必须手动：manifest 移除了 androidx.startup 的
                                            初始化器（它无条件用默认配置，不看
                                            Configuration.Provider，导致 Worker 因找不到
                                            构造函数全部 FAILED）

MainActivity.onCreate
  ├── enableEdgeToEdge()
  ├── acceptTabRequest(intent)    ⚠️ 读通知带进来的 tab 请求，**必须在 setContent 之前**，
  │                                  否则退化成「先落默认那一页再滑过去」；读完即删 extra
  ├── settings.mirroredTheme()    ⚠️ 同步读，必须在 setContent 之前 —— 窗口底色要在
  │                                  首帧就位，否则改过配色的用户每次冷启动闪一帧默认色
  ├── window.setBackgroundDrawable(当前色板的页面底色)
  └── setContent
        └── NekoToonTheme
              └── AppLockGate      启动密码门
                    └── ProxyGate  代理检测门 → 放行后调 container.bootstrapDownloads()
                          └── AppNavHost
```

- **两层门禁都是「替换」内容而不是叠加**：未放行时 `AppNavHost` 根本不组合，
  不会发出任何请求。顺序是先密码后代理。
- 两层都读**冷启动快照**（`lockStateAtLaunch` / `proxyGuardAtLaunch`），不实时订阅 store。
- 系统栏图标与窗口底色手动跟随应用内配色（应用内主题会盖掉系统设置）。
- `MainActivity` 继承 **`FragmentActivity`**，唯一理由是 `BiometricPrompt` 只接受它；
  **仍不依赖 appcompat**。

## 5. 依赖容器 `AppContainer`

持有全部单例，按依赖顺序构造。**构造函数有两个参数**：`context` 与 `maskedTitle`
（唯一调用点 `App.kt` 传 `::maskedTitle`）—— 通知栏与锁屏会原样亮出标题，而标题本身
就是最露骨的部分，工作场合模式那条约定必须跟到这儿。做成**注入的函数**是为了不破
「`ui → data` 是唯一允许的方向」：`data/` 与 `di/` 至今零 `ui/` import，
同 `DownloadRepo(copyFromImageCache = …)` 的接法。

**五个 `OkHttpClient`，职责不可合并**：

| client | 特点 |
|---|---|
| `bootstrap` | 系统 DNS，专供解析 DoH 端点（否则死循环） |
| `api` | 挂 DoH + 限速 |
| `image` | 挂 DoH + 限速，Coil 复用它 |
| `download` | 独立，**不复用 `image`** —— 后台下载会占满信号量，拖死阅读器翻页 |
| `probe` | 无限速、不复用连接；风控靠 `ProbeSequence` 强制两次探测间隔 1.2s |
| `webdav` | **唯一打用户自己服务器的一条路**：不挂 DoH、不挂限速、`followRedirects(false)` |

**两处 `runBlocking` 是刻意的**（都在 `JankMonitor.start()` 之前，各读一次几 KB 的 protobuf）：

- `cacheLimitMb` —— Coil 的 `DiskCache.maxSize` 建完就改不了，不同步读这个设置就没法实现。
- `downloadLocation` —— 异步读的话冷启动头几十毫秒下载会落到错误的 store 上。

**两个协程作用域**：`scope`（Default，容器内部初始化）与 `appScope`
（IO，**不随 ViewModel 死**，用于阅读器最后一次进度落盘、WebDAV 备份 / 恢复）。

`bootstrapDownloads()` 带一次性 `AtomicBoolean` 护栏 —— 它的调用点在组合层（`ProxyGate`），
而组合层会因配置变更重跑。

### 常驻观察者：下载进度通知

`downloadNotifier` 由容器构造、在 `init{}` 里挂 `appScope`。它**必须在容器里、不能在 Compose 层**：
WorkManager 会在**没有 Activity** 的情况下把进程拉起来续传
（用户从没打开过 App、或进程被杀后系统重调度），那时 `AppNavHost` 根本不存在 ——
挂在组合层的话，后台续传那一段永远不会有通知，而那恰恰是通知最该出现的时候。
进度从 Room 现读，不依赖 Worker 上报，所以它与 Worker 生命周期解耦。

⚠️ **它只发通知、不保活。** 没有前台服务，也不打算加：发通知不需要 FGS（33+ 只要运行时权限），
而「进程被杀之后接着下」本来就归 WorkManager 管。代价照实说 —— 长下载被系统掐断时
状态回 `PAUSED`、通知跟着撤掉，现有行为一点没变。

通知的小图标是 `artwork/build_icons.py` **单独派生的一份**（`ic_stat_download.png`）——
启动器那份 monochrome 是 108 画布、主体只占 56，按 24dp 画出来只有约 12dp。

### `tabRequest`：通知点进来要切到哪个 tab

`MainActivity` 从 Intent extra 读出后写进容器，`AppNavHost` 消费：
冷启动走 `rememberPagerState` 的 `initialPage`（与「默认打开的页面」同一个槽位，
通知请求优先），热启动（`onNewIntent`，此时 `initialPage` 早已定死）走 `switchTo`。

⚠️ `TabRequest` 带一个单调递增的 `id` —— `StateFlow` 靠相等性去重，
连点两次通知必须能触发两次。

### 崩溃与严重错误的记录

`data/log/ErrorLog` 是个 `object` 单例（形状同 `JankMonitor`），**必须在容器之前就能工作** ——
`AppContainer` 的构造里就有 `runBlocking { settings.cacheLimitMb.first() }` 和
`Room.databaseBuilder(...).build()`，都是真实的可崩点。

它是**三层**而不是一层（分工与判据见 [`docs/changes/error-log.md`](../docs/changes/error-log.md)）：

1. `Thread.setDefaultUncaughtExceptionHandler` —— **全部** JVM 未捕获异常，一处代码全覆盖；
2. `ErrorLog.record(...)` —— 只记那些**被 `runCatching` 静默吞掉、永远不会变成崩溃**的故障
   （线路 bootstrap、库打开、下载位置切换、迁移失败）。**`ui/` 层任何页面都不许调它**，
   `ErrorLogGuardTest` 守着这条；
3. `ApplicationExitInfo`（API 30+）—— native 崩溃与 ANR 在**下次启动**时补记
   （当时我们自己的代码根本没被调用，只能靠系统留的 trace）。

⚠️ 日志里**不含任何作品字段**（标题 / 简介 / aid）—— 这是写入期的不变式，
也是这条导出路径**不套 `WorkMode` 门禁**的理由。设备信息全是 `Build.*` 静态常量，不含用户标识。
两份备份排除表都排掉了 `logs/`（**理由是隐私，不是配额**）。

`record()` 是**同步**写盘：严重错误常发生在「马上要死」的时刻，投给协程可能永远不执行。
崩溃路径同理 —— 所以设备信息在 `install()` 时就预拼好。

## 6. 数据层要点

- **API 恒返回 HTTP 200，错误在 body 的 `code`**（0 成功 / 1 参数错误 / 404 不存在）。
  错误处理不得依赖 HTTP 状态码。
- Retrofit 的 `baseUrl` 是占位符，真实 URL 全部由 `@Url` 提供 —— 线路切换只换 URL 不换实例。
- **线路模型 = 固定一条 + 手动测速**。自动择优与失败切换已整套删除（请求放大器，
  且出口 IP 被限速时会自锁）。测速**串行**发送，并发会让 RTT 不可比。
- Room 升版本**必须手写 `Migration`**，禁止 `fallbackToDestructiveMigration()`。
  `albumsOfFavorites` 必须用子查询（`IN (:aids)` 会超过 SQLite 999 个绑定参数上限）。
- 下载内容的「存哪儿」抽象成 `DownloadStore`（`scan` / `openSink` 两个原语，**全部 `suspend`**，
  SAF 那套是 ContentProvider IPC）。默认私有目录，用户可选 SAF 文件夹并后台迁移。
- 备份 / 锁 / 主设置是**三个独立的 DataStore 文件** —— 云备份的 `<exclude>` 只能按文件排，
  而 WebDAV 密码与应用锁是必须排掉的凭据。

### 三个必须做对的技术点

1. **DoH 是兜底，不是主路径。** 系统 DNS 优先，失败才走用户选定的单个 DoH 端点
   （RFC 8484 wire format，带 TTL 缓存）。「关」是合法配置。
2. **图片域名替换 = 换基域、保留 subdomain。** `*.wnacg.download` 是 **NXDOMAIN**
   （不是污染，DoH 也救不了）。必须拼成 `{原subdomain}.{裸域名}`，
   裸域名直接当 host 会解析失败。页号一律用数组下标，不要从路径正则抠。
3. **`verify` 签名只有 0~6 小时有效期。** URL 绝不可缓存；`DownloadWorker` 每次启动重拉
   `act=pages`；**403 = 签名过期**（重拉页列表，最多 2 次），与 `IOException` / 5xx 严格区分；
   续传以**页**为粒度，不依赖 HTTP Range。

## 7. UI 层

### 三层叠放（声明顺序即叠放顺序，不可调）

1. **`Scaffold`** —— tab 层 + 浮动胶囊底栏
2. **`NavHost`** —— 二级页，盖住底栏
3. 浮层

**四个 tab 不是路由**，而是 `HorizontalPager` 的四页（首页 / 书架 / 下载 / 设置），
在 `NavHost` **之下**、全部常驻、`userScrollEnabled = false`。`NavHost` 的
`startDestination` 是一个不渲染任何内容的空壳 `shell`，同时兼任「当前在 tab 层」的判据。

这个结构带来两个性质：二级页推入时**下面的列表原地不动**，返回时滚动位置一字不差；
代价是二级页要自己处理底色（`pageChrome()`）与穿透（`blockTouches()`）。

- 二级页 destination：`detail/{aid}` · `search?kw={kw}` · `settings/{section}` ·
  `reader/{aid}?page={page}` · `downloads_page`（影子路由，供详情页 / 存储页 push）。
- **设置二级页是同一个 destination**，跳转禁止 `launchSingleTop`。
- 阅读器不挂 `pageChrome()`，自铺纯黑、自处理系统栏。
- **点下载通知进来**：`initialPage` 只在首次组合求值，所以冷启动那条路能直接落在下载页；
  热启动（`onNewIntent`）时它早已定死，只能 `switchTo` + `popBackStack` 弹掉二级页。
  两条都由 `AppContainer.tabRequest` 驱动，见 §5。

### 阅读器的音量键

音量键**只能从 `MainActivity.onKeyDown` 拦**：Compose 的 `Modifier.onKeyEvent` 要在节点持有
焦点时才收得到，而阅读器里**没有任何可获焦节点**（全 App 唯一的 `FocusRequester` 在搜索框）。

发起方（Activity）与处理方（`ReaderViewModel`）互相看不见，中间借 `ui/reader/VolumeKeys`
这个小单例传一声（形态同 `JankMonitor`）—— **「回调在不在」就表示「阅读器在不在前台」**，
所以 `ReaderViewModel.onCleared` 里必须注销，忘了的症状是「退出阅读器后音量键一直调不动音量」。

⚠️ **翻页不能用 `seekTo`**：它按**页下标**跳，双页模式下 `+1` 会落在同一个跨页上（按了没反应）。
「一屏」在三种模式里是三件不同的事，走 `TurnRequest` 由各自的 reader 消费。
详见 [`docs/changes/volume-key-paging.md`](../docs/changes/volume-key-paging.md)。

### 主题

配色由种子色经 MaterialKolor 派生，来源为「自选种子色」或「系统动态取色」二选一；
**任何来源的中性族都要过 `remapNeutrals`**（明度定死、彩度 6），全项目零阴影、靠明度差分层。
`Theme.kt` 根部那层 `Surface` 是全 App `LocalContentColor` 的唯一来源。

细节见 [`rules/ui-design.md`](./rules/ui-design.md)。

## 8. 测试策略

563 个 JVM 单测（`app/src/test/`），覆盖**纯函数与协议层**：URL 拼装与规范化、图片域名替换、
缓存 key 稳定性、退避时刻表、信封 `code` 语义、收藏分组、备份编解码与合并计划、
WebDAV 的 PROPFIND 解析与错误文案、错误日志的文件名解析与裁剪计划，
以及用 **MockWebServer 起真 HTTP 服务**跑 `WebdavClient`。

另有一类**源码扫描测试**（不是行为测试）：`WorkSafeGuardTest` 守工作场合模式的四个绕过点，
`ErrorLogGuardTest` 守错误日志的三条纪律。共同前提是「**约定编译器不拦，所以把它变成可执行的**」——
项目没有 Compose UI 测试基建，而「有没有人新写了一个绕过点」是结构性属性，扫源码比跑 UI 更直接。
⚠️ 它们扫的是**全文，注释也算**：`ErrorLog.kt` 里 `formatText(` 恰好含 `Text(`，
所以那个文件里连注释出现「接收者点标题」的写法都会让 `WorkSafeGuardTest` 变红。

**测不到的**（无 instrumented test、不引 Robolectric）：Room 的真实行为与迁移、
`BackupRepo` 的完整链路、SAF。这些只能靠**真机验收**，改动时列出验收项交给用户操作。

回归样本：`aid=385414`（67 页，页号 4 位，tags 空）· `aid=384990`（495 页，页号 3 位）。

## 9. 明确不做

不安装构建环境 · 不实现账号系统 · 不抓网页 · 不调广告接口 · 不做 iOS / 跨平台 ·
不做自动备份与双向同步 · **不做前台服务**（下载通知由 Room 观察者发，不保活，见 §5）·
备份不含进度 / 历史 / 设置 · 不支持 WebDAV Digest 认证 ·
不做「按图片数排序」（API 不支持）· **不做崩溃上报**（错误日志只落在本机，见 §5）。

## 10. 命名边界

应用自身的名字已统一为 `nekotoon`（包名 `com.nekotoon.app` · `NekoToonTheme` ·
`rootProject.name` · log tag）。**源码里剩下的 `wnacg` 一律是刻意保留，不要顺手改掉**：

| 位置 | 为什么不动 |
|---|---|
| 站点域名与参数 | `*.wnacg.download` · `wnacg.com` · `wnacg.js` · `api.wnacgapp1.date` · `act=` —— 站点标识，改了直接不通 |
| `WnacgService` | Retrofit 接口名，指的就是这个站点 |
| 编号前缀 `wnacg` | `#wnacg385414` 是站内「編號」的形态（`AlbumIdQuery`），不是我们的品牌 |
| 备份 `format` = `wnacgreader.favorites` | **线格式**。已发布的 v0.1.0 写出的就是这个值，解码逐字比对，改了老备份会被判成「这不是本应用的备份文件」；而它埋在 JSON 里没人看得见，改名零收益 |
| `FrameHint.kt` 的 `comm=wnacgreader.app` | 抓包**原文**，当时的进程名。改了就不再对应任何真实 trace，那串性能结论也随之失去出处 |

判据一句话：**用户看得见的标识随应用改名，机器之间的约定与历史记录不动。**
注释里拿 `Documents/wnacg` 举的路径例子同理，只是示例，不代表品牌。
