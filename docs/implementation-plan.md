# NekoToon 实现计划

> 配套文档：[`reader-api.md`](./reader-api.md)（接口） · [`api.md`](./api.md)（逆向汇总） ·
> [`changes/`](./changes/README.md)（**变更记录 —— 改动前先看**；
> 每篇末尾的「验收清单」是真机要走的项） ·
> [`learning/`](./learning/README.md)（**Android 开发知识笔记**，面向第一次写 Android 的人）
>
> **状态：Phase 0–6 + UI 统一化改造全部落地**（工程骨架 / 网络层 / 浏览详情 / 阅读器 /
> 书架进度 / 线路设置 UI / 下载离线 / 设计 token 与页面重排）。
> `./gradlew assembleDebug` 与 `./gradlew testDebugUnitTest`
> 均通过（603 个 JVM 单测），真机跑通：浏览、搜索、阅读、进度恢复、
> 整本下载（67 页样本实测 10.7MB）与断网离线阅读。
> **2026-10-25**：官方 1.2.4 给全部 `ctl=api` 请求加了签名，网络层新增
> `ApiSigner`（握手 + `X-Token` / `X-Ts` / `X-Sign`），见
> [`changes/api-signing.md`](./changes/api-signing.md)。签名已真机验证通过。
> UI 那两轮见 [`changes/design-tokens-and-work-safe-guard.md`](./changes/design-tokens-and-work-safe-guard.md)
> 与 [`changes/settings-ia-and-screen-polish.md`](./changes/settings-ia-and-screen-polish.md)；
> 刷新策略与线路模型见 [`changes/refresh-strategy-pull-to-refresh.md`](./changes/refresh-strategy-pull-to-refresh.md)
> 与 [`changes/line-selection-model.md`](./changes/line-selection-model.md)。
> 下方「前置条件」「技术点①②」与「工程结构」几节已被实测修正，见文内标注。
>
> ⚠️ 本文描述的是**当前状态**，改动后需要同步更新；单次改动的过程与理由
> 写在 `docs/changes/` 下对应的文档里，不要往本文里堆。

---

## Context

**目标**：用 Kotlin + Jetpack Compose 写一个开源、无广告的第三方客户端。

**为什么现在可以做**：接口逆向已完成，产出两份文档（见上）。

**已确认的关键前提**（全部实测，非推测）：

| 事实 | 影响 |
|---|---|
| 阅读器所需内容 **100% 由私有 API 覆盖** | 不需要 HTML 解析、不需要登录；**1.2.4 起需要请求签名**（固定密钥 + 一次握手，见 `changes/api-signing.md`） |
| API 返回图片域名 `*.wnacg.download` **被 DNS 污染** | 必须换成 `app_config.domains.img` 里的域名 |
| `api.wnacg*.date` / `wnapi*.cfd` / `qy0.ru` **可直连**，`www.wnacg.com` 需代理 | 必须内置 DoH 才能稳定可用 |
| API 恒返回 HTTP 200，错误在 body 的 `code` | 错误处理不能依赖 HTTP 状态码 |
| `verify` 签名仅时效（不绑 IP/UA），但**只有 0～6 小时有效期**（6 小时 UTC 网格） | URL **绝不可缓存**；下载必须「启动重拉 + 中途 403 重拉续跑」 |
| 网站**没有章节概念** | 按单章节实现；长漫如需分章由客户端虚拟分章 |

**已定决策**：

- 技术栈 **Kotlin 原生**（评估过 RN / Flutter，三者都需要 JDK + Android SDK，换栈不省环境）
- 阅读器**上下滚动 / 单页 / 双页三种都做，可切换**（对齐官方那三段：下拉 · 單頁 · 雙頁）
- 第一版做四项：**核心浏览阅读 + 本地书架与进度 + 线路切换测速 UI + 下载与离线**

---

## ⚠️ 前置条件：环境由作者手动安装

**不代装任何构建环境。** JDK、Android SDK、Android Studio 全部由作者手动完成。

> **实际安装情况（2026-09-17 实测）** —— 与本节的原始设想有出入，以实际为准：
>
> | 项 | 原计划 | 实际 |
> |---|---|---|
> | JDK | JDK 21 | ✅ `E:\JDK21` |
> | SDK 根目录 | `F:\Android\Sdk` | **`F:\Android_SDK`** |
> | Platform | `platforms;android-35` | 只有 `android-36.1`；**另装了 `android-36`** |
> | build-tools | `35.0.0` | **`36.0.0`** |
> | cmdline-tools | 未提 | **未安装**（没有 `sdkmanager`） |
> | Gradle | 未提 | **未安装**，项目用 wrapper 指向腾讯镜像 |
> | `GRADLE_USER_HOME` | `F:\Android\gradle` | **`F:\Android_cache\gradle`** |
>
> ⚠️ **AGP 8.x 不认 `android-36.1` 这个目录名**，它只找 `platforms/android-36`，
> 找不到就直接构建失败，且**不会自动下载** platform（没有 cmdline-tools 时）。
> 所以额外装了 `android-36`：从 `https://dl.google.com/android/repository/platform-36_r02.zip`
> 解压到 `F:\Android_SDK\platforms\` 即可。
>
> ⚠️ Gradle 发行版从**官方源下载不稳定**（实测下到一半 EOF），
> `gradle-wrapper.properties` 里改用腾讯镜像：
> `https://mirrors.cloud.tencent.com/gradle/gradle-8.14.3-bin.zip`
>
> ⚠️ Google Maven (`dl.google.com`) 在本机网络下**时通时断**，
> `settings.gradle.kts` 里把阿里云镜像放在了 `google()` / `mavenCentral()` **之前**。

---

## 技术选型

| 用途 | 选择 | 理由 |
|---|---|---|
| UI | **Compose + Material 3** | 目标栈 |
| 语言 | Kotlin 2.x | — |
| 网络 | **OkHttp + Retrofit + kotlinx.serialization** | OkHttp 可插自定义 `Dns`，是本项目刚需（见 §DoH） |
| 图片 | **Coil 3** | Compose 原生支持，可传自定义 OkHttpClient（复用 DoH 与线路逻辑） |
| 本地存储 | **Room** | 书架、进度、历史、下载记录、收藏分组 |
| 设置 | **DataStore (Preferences)** | 线路偏好、阅读器设置 |
| 导航 | **Navigation Compose** | — |
| 下载 | **WorkManager** | 后台 / 断点续传 |
| 依赖注入 | **手写 ServiceLocator**（不用 Hilt） | 见下 |

**为什么不用 Hilt**：Hilt 需要 KSP 注解处理，会显著增加首次构建的失败面。
本项目是全新配置的 CLI 环境、无 IDE，**第一次构建的稳定性优先**。
项目只有约 8 个界面，一个 `AppContainer` 足矣；后续需要时再迁移到 Hilt，成本低。

**版本策略**：用 Gradle Version Catalog（`gradle/libs.versions.toml`）集中管理。

### 版本矩阵 —— 已实测锁定（2026-09-20，随界面改造升级）

| 组件 | 版本 | 为什么是这个 |
|---|---|---|
| Gradle | **9.7.1** | AGP 9.3.2 的下限是 Gradle 9.1；9.7.1 是与 AVBox 对齐并实测通过的组合。wrapper 指向腾讯镜像（官方源在本机不稳） |
| AGP | **9.3.2** | 拿 material3 1.5.0-alpha 必须 **AGP ≥ 9.2**（新版 Compose 的 AAR 硬性要求），且 AGP 9.0 支持的最高 API 只到 36.1 —— 做不了 compileSdk 37 |
| Kotlin | **2.3.21** | 升到 material3 1.5.0-alpha28 后**实测仍然够用**，不需要 2.4.x。且 AGP 9 内置 Kotlin 固定绑 KGP 2.2.10，所以关掉内置 Kotlin 自己钉版本（见 `gradle.properties`） |
| KSP | **2.3.12** | **KSP 已改用独立版本号**，不再有 `2.3.21-1.0.x` 那种形式；2.3.12 基于 `kotlin-stdlib 2.3.20`，与 Kotlin 2.3.21 实测兼容 |
| Room | **2.8.5** | `room-runtime-android` 的 minCompileSdk 是 34 ✅。**2.7 起只支持 KSP2，且不要加 `room-ktx`**（已并入 runtime，2.8.5 的 ktx artifact 是空壳） |
| WorkManager | **2.11.2** | minCompileSdk 35、minAGP 8.6.0 ✅。**不要加 `work-runtime-ktx`**，`CoroutineWorker` 就在 `work-runtime` 里 |
| Compose BOM | **2026.09.00** | foundation/ui/runtime 1.12.1，要求 compileSdk 37 + AGP 9.1 ✅ |
| **material3** | **1.5.0-alpha28** | **显式覆盖 BOM**（BOM 里是 1.4.0）。Material 3 Expressive 只存在于 alpha 线，没有稳定版。⚠️ 会把 foundation / runtime / ui **整条拉到 `1.13.0-alpha01`**；⚠️ alpha 之间 API 会变，升级要逐个改、不要用区间 |
| **materialKolor** | **5.0.1** | 由种子色派生整套配色（主题页的多套预设色板）。在 Maven Central，**不需要 jitpack** |
| compileSdk / targetSdk | **37 / 36** | ⚠️ `targetSdk` **刻意留在 36** —— 升它只带来运行期行为变化，与本次目标无关 |
| `compileSdkMinor` | **0** | ⚠️ **不能省**：Google 从 API 37 起按小版本发布平台包，只有 `android-37.0/37.1/37.2`，而 AGP 把 `compileSdk = 37` 解析成 hash 字符串 `android-37`，不写这个会报 `Failed to find target with hash string 'android-37'` |
| buildToolsVersion | `"36.0.0"` | AGP 9.x 的默认值也是 `36.0.0`，保留是防御性的 |
| minSdk | 26 | |
| Coil | **3.5.0** | compileSdk 37 只**解锁**它的上限，不是要求升（见下） |
| `coil-gif` | 跟 `coil`（3.5.0） | 动图（GIF / 动态 WebP）。**Coil 3 默认不带动图解码器，必须显式引**；28+ 与 26/27 用不同解码器，见 `changes/reader-animated-images.md` |
| OkHttp | **5.4.0** | 同上 |
| **markdown** | **0.7.14**（`org.jetbrains:markdown-jvm`） | 更新说明（release body）的 Markdown **解析器**。⚠️ 刻意只引解析器：成套的 Compose 渲染库（`multiplatform-markdown-renderer` / `compose-richtext`）自带一套字号与块级排版，与「`AppTypography` 是全 App 唯一的字号来源」冲突。渲染件是 `ui/common/Markdown.kt`，见 `changes/update-check.md` |

⚠️ **两个 AGP 9 的 opt-out 开关是技术债**（`gradle.properties`）：
`android.builtInKotlin=false` + `android.newDsl=false`。AGP 9 把这两个默认值翻成了 `true`，
且内置 Kotlin 固定绑 KGP 2.2.10。**官方说它们会在 AGP 10（2026 年中）移除。**

**原来的三条「不能升到最新」的坑已经解除** —— compileSdk 37 之后
`foundation 1.12.x` / `coil 3.6.x` / `okhttp 5.5.0` 都装得下了：

| 库 | 最新版要求 | 现在的选择 |
|---|---|---|
| `androidx.compose.foundation` | 1.12.0 要求 compileSdk 37 + AGP 9.1 | ✅ 已随 BOM 2026.09.00 升到 1.12.1 |
| `io.coil-kt.coil3` | 3.6.0+ 要求 compileSdk 37 | **刻意留在 3.5.0** —— Coil 升级牵动 `reader-perf-regression-and-placeholder.md` 记录的三个 `*CoroutineContext` 与内存缓存同步命中，是独立课题 |
| `com.squareup.okhttp3` | 5.5.0 要求 compileSdk 37 | **刻意留在 5.4.0** —— 同一次改动里少一个变量 |

> ⚠️ **「上限被解锁」不等于「应该升」。** 每一次升级都引入一个独立变量，
> 而本次改动已经同时动了 AGP、Gradle、compileSdk、Compose BOM 和 material3。
> 其余依赖保持原值，是为了让失败可归因。见 `changes/ui-refresh.md`。
>
> 排查方法（仍然有效）：直接读 AAR 里的
> `META-INF/com/android/build/gradle/aar-metadata.properties`，里面有 `minCompileSdk`
> 和 `minAgpVersion`，比反复试构建快得多。
> KMP 库要看 `-android` 变体（如 `foundation-android`、`coil-compose-android`）。

**还有一条**：material3 1.4 起**不再传递依赖图标库**。
（触发这条的是底栏的 tab —— 那时它是 `NavigationBarItem`，必须有 icon；
2026-09-21 换成自绘的胶囊底栏之后这个具体理由不成立了，但别处仍有大量图标调用点，
结论不变。）
`material-icons-core` 由 BOM 管版本，但它**只有 49 个图标** ——
`FilterList` / `Download` / `Bookmarks` / `Speed` 一个都没有。需要它们时加
`material-icons-extended`（**显式钉 `1.7.8`**，该 artifact 已被 Google 冻结、
移出 Material 3，不钉版本就会随 BOM 变动而构建失败）。代价：debug / release
都多 ~10MB（release 的 `isMinifyEnabled = false`，R8 不裁）。

**测试依赖**：只有 JUnit 4 + `com.squareup.okhttp3:mockwebserver`（版本跟着 `okhttp` 走）。

> ⚠️ 用**旧的** `mockwebserver`（`okhttp3.mockwebserver.*`）而不是 OkHttp 5 新出的
> `mockwebserver3` —— 后者配 JUnit 5 更顺，本项目跑的是 JUnit 4。
> 旧的这套在 5.x 里标了 deprecated 但仍是完整实现。
>
> ⚠️ 它是**本项目唯一一个非 junit 的测试依赖**，加它的理由只对**网络层**成立：
> 那里要守的全是「HTTP 状态码 → 行为」，而 MockWebServer 是**真的起一个 HTTP 服务**。
> 这条**不适用于** SAF 那层 —— `download-location-saf.md` 里「mock 出来的
> `ContentResolver` 只会给假信心」的判断仍然有效，别拿这一条去推翻它。

---

## 工程结构

单模块（多模块会增加构建复杂度，本项目不需要）。

**实际结构**（★ = 有非显而易见的设计取舍，改动前请先读文件头的注释）：

```
wnacgReader/
├── settings.gradle.kts          阿里云镜像在 google()/mavenCentral() 之前
├── build.gradle.kts
├── gradle.properties
├── gradle/libs.versions.toml    ★ 版本矩阵，含三个「不能升到最新」的上限
├── gradlew(.bat) / gradle/wrapper/   distributionUrl 指向腾讯镜像
├── artwork/                      从大图 / 上游字体派生 Android 资源的脚本（产物入库，脚本可重跑）
│   ├── build_icons.py            两张大图 → 应用内 logo + 启动器图标
│   │                             + `drawable-xxxhdpi/ic_stat_download.png`（通知小图标，
│   │                             24 画布/主体 22，见 changes/download-progress-notification.md）
│   └── build_font.py             ★ 上游 Noto Serif SC → `res/font` 的内置字体
│                                 子集 + 改名 + 对齐垂直度量 + 校准字重 + 缩西文，
│                                 见 changes/embedded-font.md
│                                 ⚠️ 上游字体不入库，按固定 SHA-256 取到 `artwork/build/`（被 .gitignore 挡着）
└── app/
    ├── build.gradle.kts
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml        刻意没写 android:icon（用系统默认）
        │   ├── res/values{,-night}/       窗口底色与 Compose 主题对齐
        │   ├── res/font/                  内置字体（`nekotoon_serif.ttf`，约 17.7MB）
        │   │                              ⚠️ build.gradle.kts 里 `noCompress += "ttf"` ——
        │   │                                 不排除压缩就要在首帧把它解压进内存
        │   ├── res/raw/                   `ofl.txt` / `apache2.txt` / `mit.txt`
        │   │                              （开源许可页的三份协议全文，协议要求随分发附带）
        │   └── java/com/nekotoon/app/
        │       ├── App.kt                 初始化 AppContainer，做 Coil 的 Factory
        │       │                          ⚠️ 只初始化 WorkManager，**不补下载队列** ——
        │       │                             `bootstrapDownloads()` 归启动门禁放行后调
        │       ├── MainActivity.kt        ★ 主题模式解析 + 状态栏图标手动翻
        │       │                          ⚠️ 继承 **FragmentActivity**（不是 ComponentActivity）——
        │       │                             只为 BiometricPrompt，仍然不依赖 appcompat；
        │       │                             内容包在两层启动门里，由外到内：
        │       │                             `AppLockGate` → `ProxyGate` → `AppNavHost`
        │       │                             （两层都是**替换**内容而不是叠加，见 app-lock.md / proxy-guard.md）
        │       │                          ⚠️ 两层都读**冷启动快照**（`AppContainer.lockStateAtLaunch` /
        │       │                             `proxyGuardAtLaunch`），不实时订阅 store —— 实时值会让门的
        │       │                             `when` 分支翻转，而 `Off`/`On` 是两个分支组，Compose 会把整个
        │       │                             `content()` 拆掉重建（拨一下开关整个应用刷新一遍）。
        │       │                             `content()` 在那个 `when` 里**只能出现一次**
        │       ├── di/AppContainer.kt     手写依赖容器（不用 Hilt）
        │       ├── data/
        │       │   ├── api/               WnacgService · ApiUrls · ApiException · dto/
        │       │   │                      dto/ 里还有一个 GithubRelease —— 检查更新的响应，**与站点无关**
        │       │   ├── net/               DohDns ★ · LineManager ★
        │       │   │                      ProbeSequence ★（接口和图片**共用**的串行探测：
        │       │   │                         两条之间强制 1.2s —— 探测 client 不挂限速器，
        │       │   │                         这是它唯一的风控。**别在调用点自己循环调探测**）
        │       │   │                      ImageHostMapper ★ · ImageDomainProbe
        │       │   │                      HttpClients（api / image / download / probe 四个 client
        │       │   │                         + **webdav**，+ **update** —— 见下面的 ★）
        │       │   │                      WebdavUrl ★ · WebdavClient ★
        │       │   │                         ⚠️ 这是**唯一打用户自己服务器**的一条路：
        │       │   │                            **不挂 DohDns、不挂 ThrottleInterceptor**
        │       │   │                            （那两样是给官方上游用的），且
        │       │   │                            `followRedirects(false)` —— 3xx 一律当失败、
        │       │   │                            把 Location 给用户自己改；静默跟随会把备份
        │       │   │                            PUT 到别处（最坏是登录页），而返回码看着是成功的。
        │       │   │                            顺带：它**不消耗出口 IP 的配额**（不打上游）
        │       │   │                         ⚠️ **不跟随重定向的配套动作**：PROPFIND 一个目录
        │       │   │                            之前地址必须先过 `collectionUrl()` 补末尾斜杠
        │       │   │                            （少了它服务端会 301，而 301 我们不跟随）。
        │       │   │                            ⚠️ **这条是协议正确的加固，不是某次报障的结论** ——
        │       │   │                            详见 `webdav-backup.md` 文末那节
        │       │   │                         ⚠️ 回读校验比 **SHA-256 而不是字节数**，
        │       │   │                            且**不许自己设 `Accept-Encoding`**
        │       │   │                            （会把 OkHttp 的透明解压关掉 → 校验必然假失败）
        │       │   │                         ⚠️ **`secureDocumentBuilderFactory` 里每一条设置都要
        │       │   │                            `runCatching`，包括 `isXIncludeAware` 那两个属性。**
        │       │   │                            Android 的 `setXIncludeAware` **无条件抛
        │       │   │                            `UnsupportedOperationException`**（AOSP 源码
        │       │   │                            `javax/xml/parsers/DocumentBuilderFactory.java:459`）
        │       │   │                            —— 漏在外面就是**所有 XML 解析全灭**，
        │       │   │                            而症状是「测试连接成功、一列目录就报读不出来」
        │       │   │                            （`probe()` 不解析 body）
        │       │   │                      ★ `update()`（GitHub）是 `webdav()` 的**反例**：
        │       │   │                         同样不挂 DohDns / 不挂限速（那不是官方上游），
        │       │   │                         但**必须 `followRedirects(true)`** —— release asset
        │       │   │                         的直链会 302 到 `objects.githubusercontent.com`，
        │       │   │                         不跟随就是下一个 0 字节文件。**改这句前先想清楚**
        │       │   │                         是哪一种请求（它与 webdav 那条正好相反）
        │       │   ├── backup/            BackupFile ★（备份文件的模型 + format/version 门槛）
        │       │   │                         ⚠️ format/version **不给默认值**（共享的 Json 没开
        │       │   │                            `encodeDefaults`，给了就写不出去，我们自己写的
        │       │   │                            备份自己都读不回来）；反过来**其余新字段都必须
        │       │   │                            给默认值** —— 备份是只读输入，没有迁移的机会
        │       │   ├── storage/           StorageUsage ★（存储页的各目录占用统计）
        │       │   │                      ⚠️ 图片磁盘缓存的上限来自 DataStore，在
        │       │   │                         `AppContainer` 构造时用 runBlocking 读（那时的取舍见 storage-management.md）
        │       │   ├── db/                LibraryDatabase ★（v4，靠手写 Migration 升级）
        │       │   │                      LibraryDao · DownloadDao
        │       │   │                      LibraryEntities · DownloadEntities
        │       │   │                      —— 表：albums / favorites / favorite_groups
        │       │   │                      / favorite_group_members / reading_progress
        │       │   │                      / browse_history / downloads
        │       │   │                      `BackupSnapshot` 不是表，是四条查询的合影
        │       │   │                      ⚠️ `albumsOfFavorites` **必须用子查询**，
        │       │   │                         不能写 `IN (:aids)` —— 5000 本收藏会超过
        │       │   │                         SQLite 的 999 个绑定参数上限，直接崩
        │       │   ├── download/          DownloadWorker ★ · DownloadScheduler · AppWorkerFactory
        │       │   │                      DownloadNotifier（下载进度通知。⚠️ 观察器挂在
        │       │   │                         `AppContainer`，**不在 Compose 层** ——
        │       │   │                         WorkManager 会在没有 Activity 时拉进程续传。
        │       │   │                         ⚠️ 只发通知，**不是前台服务、不保活**，
        │       │   │                         见 changes/download-progress-notification.md）
        │       │   │                      DownloadStore ★（**内容存哪儿**的接口，两个原语：
        │       │   │                         `scan` 一次列举 / `openSink` 一次写。
        │       │   │                         ⚠️ 全部 `suspend`，SAF 那套全是 IPC）
        │       │   │                      PrivateStore（默认：`filesDir/downloads`）
        │       │   │                      TreeStore ★（用户自选的 SAF 文件夹。
        │       │   │                         ⚠️ **一次 `DocumentFile` 都不用** ——
        │       │   │                         读走一次 projection query，`listFiles()` 是 N+1）
        │       │   │                      DownloadLocation ★（当前用哪个 store + 迁移状态；
        │       │   │                         不变量 I1–I3 在它的 KDoc 里）
        │       │   │                      DownloadMigrationWorker ★（改路径后搬内容，
        │       │   │                         「目标复核通过才删源」，可中断续跑）
        │       │   │                      ⚠️ 写有**两条路**：`openSink`（`.part` → 原子改名，
        │       │   │                         下载用）和 `openDirectSink`（直写，**迁移专用**）。
        │       │   │                         实测改名那套要 100ms/页 —— 只给用得上它的地方用
        │       │   ├── prefs/             SettingsStore（DataStore）· SearchHistory ★（历史合并的纯函数）
        │       │   │                      AppLock ★（密码/手势的规则与 PBKDF2，**纯函数有单测**）
        │       │   │                      LockStore ★（**独立 DataStore**，见 app-lock.md）
        │       │   │                      WebdavStore ★（**独立 DataStore**。`<exclude>` 只能按
        │       │   │                         文件排，而 WebDAV 密码是第三方服务的凭据 ——
        │       │   │                         同 LockStore 的理由。代价：换机后要重填）
        │       │   ├── update/            UpdateVersion ★（版本比较 + 「今日」边界，**纯函数有单测**）
        │       │   │                      ApkInstaller ★（下载完的 APK：**包名 + 签名 SHA-256**
        │       │   │                         两项都对才交给系统安装器；⚠️ **这是这条 OTA 路径唯一
        │       │   │                         的安全边界，不许为测试放宽**。失败按原因分档出文案 ——
        │       │   │                         「本机是调试包」那一档要直说，否则用户只会反复重试）
        │       │   └── repo/              BrowseRepo（含 DetailRepo）· ReaderRepo
        │       │                          LibraryRepo · DownloadRepo
        │       │                          ⚠️ LibraryRepo 有**两条写入路径，语义不同**：
        │       │                             单本长按弹层走 `setGroups` —— **覆盖式**（先清后插，
        │       │                             弹层里画着的勾选就是这本的全部归属）；
        │       │                             书架多选批量走 `addFavorites` —— **只增不减**，
        │       │                             已经在分组里的退出不了（N 本的现状画不进勾选框）
        │       │                          GalleryRepo ★（长按页图 → 写进系统相册：
        │       │                             三条字节源 + MediaStore/公共目录两分支 + 门禁）
        │       │                          UpdateRepo ★（打 GitHub Releases。**别和站点 OTA 混** ——
        │       │                             `AppConfig.VersionInfo` 是 wnacg 站点侧的，本文这条不是）
        │       │                          BackupPlan ★（导出与合并的**纯函数**：
        │       │                             分组按名字认领、只增不删、`addedAt` 用原值）
        │       │                          BackupRepo ★（发布流程 / 回读校验 / 回滚 / 并发闸）
        │       │                             ⚠️ 「成功」= PUT 2xx + 回读 SHA-256 一致 +
        │       │                                解码计数一致，**三道门全过**，
        │       │                                且**先校验通过再写 lastBackup**（顺序反了就撒谎）
        │       │                             ⚠️ MOVE 之后**必须再 GET 复核正式名** ——
        │       │                                只信返回码 = 遇到「201 但没真搬」的服务器
        │       │                                会报假成功（同 SAF 那次 renameDocument）
        │       │                             ⚠️ `running` **不落盘**（落盘的话进程被杀就
        │       │                                永久卡在「进行中」）；跑在 appScope 里
        │       └── ui/
        │           ├── theme/             Colors · Shape · Spacing · Type · Motion · Theme
        │           │                      —— token 分文件，见 design-tokens-and-work-safe-guard.md
        │           │                      ⚠️ Theme.kt 在根上包了一层 Surface —— 全 App
        │           │                         `LocalContentColor` 的唯一来源（Compose 的默认值是
        │           │                         纯黑），见 secondary-page-content-color.md
        │           │                      —— Motion 是所有动画时长的唯一来源（spring 为主，
        │           │                         透明度/颜色用 tween），见 motion-and-back-navigation.md
        │           ├── nav/AppNav.kt      二级页路由 + tab 层的 pager + 转场参数
        │           │                      + 「再返回一次退出」
        │           │                      ⚠️ 这里那个 `BackHandler` 是**兜底**：页面级的
        │           │                         （多选等临时态）靠**后注册先收到**天然优先，
        │           │                         见 back-key-exits-selection.md
        │           │                      ⚠️ **四个 tab 不是路由**，见 tab-pager-navigation.md
        │           │                      ⚠️ **设置二级页是同一个导航目的地**
        │           │                         （`settings/{section}`）—— 跳它的时候
        │           │                         **不许加 `launchSingleTop`**：那个标志会
        │           │                         「复用栈顶」而不是压新的一条，于是返回栈不长，
        │           │                         一按返回直接弹回设置页。旁边的 `onOpenDownloads`
        │           │                         能用它，是因为它跳的是**另一个**目的地
        │           │                      ⚠️ **tab 层不接手势**（userScrollEnabled = false），
        │           │                         横滑归页面内的 tab —— 见 inner-tab-swipe.md
        │           │                      ⚠️ 冷启动落在哪一页 = 设置里的「默认打开的页面」
        │           │                         （`AppContainer.startTabAtLaunch`，**同步读**的，
        │           │                         因为 `rememberPagerState` 的 `initialPage` 只在
        │           │                         首次组合生效）—— 见 reader-defaults-and-start-tab.md
        │           │                      ⚠️ 点下载通知进来走**同一个 `initialPage` 槽位**
        │           │                         （通知请求优先于用户设置）：`MainActivity` 在
        │           │                         `setContent` 前把它写进 `AppContainer.tabRequest`，
        │           │                         热启动那条（`onNewIntent`）只能靠
        │           │                         `switchTo` + `popBackStack` 补 —— 见
        │           │                         changes/download-progress-notification.md
        │           ├── nav/PageChrome.kt pageChrome()（二级页外壳）· blockTouches()（触摸屏障）
        │           │                      ⚠️ pageChrome() 只管二级页的**底色**，contentColor
        │           │                         归 Theme.kt 那层 Surface 管（二级页不坐在
        │           │                         Scaffold 里）—— 见 secondary-page-content-color.md
        │           ├── common/            AlbumGrid · AlbumList（列表视图行）· AlbumListPane
        │           │                      Markdown ★（**全 App 唯一渲染 Markdown 的地方**：
        │           │                         `markdownBlocks` 纯函数出块列表，`MarkdownBody` 画。
        │           │                         三级及以上标题 ≥ `titleMedium`(16) —— 正文是
        │           │                         `bodyMedium`(14)，标题比它管的正文还小过一次）
        │           │                      ⚠️ metaOf 现在只有 `AlbumList` 有：一行**纯文字**、无图标（段间 ` · `）。
        │           │                      网格卡**没有** meta 行（只有标题 + 一条进度条）—— 见 card-and-row-density.md
        │           │                      ⚠️ 缩略图只有一档：`Sizes.ThumbRowTall`(100dp)，三处列表行
        │           │                      （书架 / 缓存 / 下载）共用，不再分「右边有没有按钮行」—— 见 card-and-row-density.md
        │           │                      AlbumCover ★（封面唯一入口：占位三态 + **四角叠加物**：
        │           │                      左上多选标记/页码、右上类别、左下收藏分组名、右下收藏/缓存/队列角标；
        │           │                      **不画标题、无渐变**（标题由调用方画在卡片底面），见 card-and-row-density.md）
        │           │                      AlbumGrid · AlbumList ★（网格卡 / 列表行：
        │           │                      网格卡 = 3:4 出血封面 + 卡面固定两行的标题区；
        │           │                      列表行 = 每行独立 12dp 圆角、行间 8dp、缩略图出血贴卡片上左角。
        │           │                      ⚠️ **右栏内容必须 ≤ 缩略图的 133dp**，否则卡片被文字撑高、
        │           │                      缩略图下方露出卡片底色 —— 见 card-and-row-density.md）
        │           │                      AlbumUserActions ★（行内两个动作的落库：
        │           │                        addAlbumToQueue / addAlbumFavorite / removeAlbumFavorite）
        │           │                      AlbumActions ★（详情页那对 ♥ / ⬇ 开关 + 行内按钮的
        │           │                        RowAction / RowActionBar）
        │           │                      LibraryIds ★（LocalLibraryIds：全 App 一份的本地状态）
        │           │                      ActiveTab ★（LocalActiveTab：这一页是不是前台 tab。
        │           │                        页面级 `BackHandler` 必须带上它 —— 四页常驻，
        │           │                        不判断就会去抢别的 tab 的返回键）
        │           │                      ReaderPageImage ★（页图唯一入口，失败退避重试 + 等待提示）
        │           │                      AppSnackbar ★（提示条唯一入口：**不走 M3 默认的
        │           │                        `inverseSurface`** —— 那是全 App 唯一不听色板的浮面，
        │           │                        浅色主题下弹深色块、深色主题下弹亮色块）
        │           │                      AppNotifier ★（LocalNotifier：提示条的**发送入口**，
        │           │                        形态同 LocalGoHome；宿主全 App 只有 AppNavHost 上
        │           │                        一处，见 action-notice-feedback.md）
        │           │                      AppTopBar · Buttons · SettingsCard
        │           │                      SectionHeader · SectionTitle ★ · SettingSection
        │           │                      ListToolbar ★（筛选 + 视图切换，四处共用；
        │           │                        筛选**只有 M3 FilterChip 一条路径**；
        │           │                        左边取值 chip 是**一串** `filters：
        │           │                        List<ToolbarFilter>`，搜索页传两枚）
        │           │                      CountPill ★（工具条上的读数胶囊，中性不可点；
        │           │                        可点的同一颗 CountPillButton —— 两者共用外壳，
        │           │                        免得几何各漂 1dp）
        │           │                      GoCached ★（LocalGoCached：切到书架 tab **并落到
        │           │                        「已缓存」列**，两件事合成一个动作，同 LocalGoHome）
        │           │                      SegmentedButton ★（CapsuleSegmentedButton，
        │           │                        建在 Expressive 的 ToggleButton 上）
        │           │                      RouteListItem · WorkSafe ★ · WorkModeDialog ★
        │           ├── home/              HomeScreen（搜索栏 + 三 tab）
        │           │                      RecommendPane · HomeViewModel
        │           ├── browse/            BrowseScreen · CategoryPickerSheet ★
        │           ├── ranking/           RankingScreen · RankingBoardSheet ★
        │           │                      RankingViewModel
        │           ├── search/            SearchScreen（历史胶囊 + 清空确认）· SearchViewModel
        │           │                      ⚠️ 联想是 300ms 防抖；「提交」四个入口（回车 / 放大镜 /
        │           │                         点联想词 / 点历史胶囊）都汇进 `search()`，
        │           │                         **取消在途 job 写在那里**
        │           │                      ★ 两枚取值 chip（类型 / 语言）——**纯客户端筛选**，
        │           │                         只作用于**已加载的结果**（`act=search` 没有筛选参数）：
        │           │                         维度从 `category`（`"同人誌／漢化"`）拆段，
        │           │                         选项按「已加载 + 另一维约束」统计（见
        │           │                         [`changes/search-facet-filter.md`](./changes/search-facet-filter.md)）
        │           │                      SearchFacet ★（拆段 / 匹配 / 选项计数，纯函数）·
        │           │                         SearchFacetSheet ★（一维一副弹层）·
        │           │                         ⚠️ 筛出的条数不足一页时 **VM 有续拉循环**
        │           │                         （自动加载更多是边沿触发，填不满一屏就是死路）
        │           │                      SearchHistoryBlock（胶囊区块）
        │           ├── detail/            DetailScreen · DetailViewModel
        │           │                      ⚠️ 简介正文可长按选中复制
        │           │                         （`SelectionContainer` **只包那一段 `Text`**）
        │           │                      PreviewGrid ★（内容预览九宫格，**默认收起、点标题行展开**）
        │           ├── reader/            ReaderScreen · ReaderChrome（顶栏 + 底部面板）
        │           │                      ReaderInfoBar ★（底栏上方：标题 · 时间 · 电量）
        │           │                      ReaderBrightness ★（系统背光手势 + HUD）
        │           │                      ReaderOverlayText ★（页图上的文字 / 图标唯一入口）
        │           │                      AutoScroll ★（自动模式：纵向匀速 / 分页定时）
        │           │                      PageActionSheet ★（长按页图弹出的动作面板）
        │           │                      ReaderSettingsSheet（阅读设置弹层）· PageImage（薄包装）
        │           │                      ZoomablePage ★（ZoomableBox / ZoomablePage / ZoomableSpread）
        │           │                      PageSpread · ImageAdjustMatrix（纯函数，有单测）
        │           │                      ReaderViewModel（支持指定起始页、跳页、收藏/下载/分组）
        │           ├── shelf/             ShelfScreen（收藏 / 浏览记录 / 已缓存 三 tab，**三列共用视图模式**）
        │           │                      ⚠️ 三列都有搜索 + 多选批量操作。**搜索的作用范围不对称，
        │           │                        是有意的**：标题仍限当前分组 / 当前时间档，
        │           │                        `#编号`（复用站内搜索页那套语法）**跨两者** ——
        │           │                        搜索态下工具条换成了 SearchBar，那两枚 chip 不可见，
        │           │                        限范围会让人把「不在这个分组」误判成「书架里没有」。
        │           │                        （见 shelf-search-by-id.md / shelf-search-and-multiselect.md /
        │           │                          favorites-pin-and-multiselect.md）
        │           │                      ⚠️ 多选态的批量动作 = **右下角竖排图标圆钮簇**
        │           │                         （`SelectionActionCluster` + `SelectionIconAction`，
        │           │                         照下载页浮起舱；破坏性的在最上、主动作在最下）。
        │           │                         收藏列最多三枚：取消收藏 / 移出分组（仅筛在某分组时）/
        │           │                         加入分组；浏览记录 / 已缓存两枚：删除 / 加入收藏。
        │           │                         ⚠️ **只有图标**，每个动作的范围全靠确认框交代
        │           │                      ShelfFilter ★（过滤放这里而不是 ShelfScreen，理由见该文件头）
        │           │                      ShelfViewModel · CachedTab（列表 / 网格两种形态；
        │           │                         合集卡点击进下载管理、行内「阅读」续读组内最近读过的一话，
        │           │                         见 series-progress-and-cached-read.md）
        │           │                      FavoriteGroupSheet ★（分组筛选 chip 打开的
        │           │                        找/管弹层：点一行 = 切分组，`⋯` = 重命名/删除）
        │           ├── downloads/         DownloadsScreen（顶端一条常驻读数，其余是一列队列卡片，
        │           │                        见 downloads-summary-bar.md）
        │           │                      DownloadsSummaryBar ★ 顶部那条：左边 [↓N] [⌛M] 两颗读数
        │           │                        胶囊（字形与逐行状态同源）、右边「已缓存 →」入口；
        │           │                        **与 SelectionToolbar 共用同一槽位、互斥显示（恒 56dp）**
        │           │                      QueueActionsMenu ★ 右下角浮起舱（全部开始 / 全部暂停 / 多选），
        │           │                        仅「队列非空且非多选态」出现
        │           │                      行 = 封面 + 标题 + [状态图标] 状态·体积 + 进度条 + 一对按钮
        │           │                      ⚠️ 行会因状态重排而换位，靠 Modifier.animateItem() + key
        │           │                      DownloadsViewModel · DownloadsUiState
        │           ├── update/            UpdateViewModel · UpdateSheet（发现新版的弹层）
        │           │                      ReleaseNotes ★（纯函数：掐掉正文开头那行与弹层标题
        │           │                         重复的版本号，**只掐头不去尾**）
        │           │                      ⚠️ 弹层四个动作：前往下载 / 更新 / 跳过此版本 /
        │           │                         今日不再提醒 —— 后两者只压**自动**那一档，
        │           │                         手动查照常显示；「今日不再提醒」连自动检查
        │           │                         一起跳过，「跳过此版本」只能压弹层
        │           │                          ⚠️ **自动检查不改变界面**（`Checking.manual`）：
        │           │                             药丸变「检查中…」只在手动查那次 ——
        │           │                             用户没要求的动作不该在界面上留痕迹
        │           └── settings/          SettingsScreen（入口行列表，7 组：
        │                                  外观 / 阅读 / 隐私 / 网络 / 存储 / 备份 / 关于）
        │                                  ⚠️「关于」组两行：**自动检查更新**（开关，默认开）
        │                                     + GitHub 仓库（跳浏览器）。仓库地址唯一的来源是
        │                                     `UpdateRepo.REPO_URL`，检查更新那条链路也从它拼
        │                                  ⚠️「阅读」组两行：**阅读设置**（阅读方式 / 画质 / 启动页 / 翻页
        │                                     方向 / 自动速度的**默认值**，见 Phase 3 那条）
        │                                     + **搜索历史**（保留条数 20 / 30 / 50，抽屉；改小档位会
        │                                     立刻裁掉超出的记录，见 `changes/search-history-limit.md`）
        │                                  SettingsDetailScreen（二级页分发）
        │                                  NetworkSettings（★ 切换线路：接口 + 图片两组合成一页，
        │                                  各自标题右侧一个 ↻；DoH 走设置主页的抽屉，五项固定单选）
        │                                  ProxyGuardScreen（代理检测，★ 开关与当前状态**分两组**）
        │                                  StorageScreen ★（存储管理：堆叠条 + 五行明细 + 「共 X」（靠右）
        │                                  + 清除图片缓存行（大小是右端药丸）+ 去下载页管理行
        │                                  + 缓存上限滑杆）
        │                                  DownloadLocationScreen ★（只有两行：恢复默认位置 / 选择文件夹，
        │                                  档位是标题行右端的小标记、路径是副标题；迁移进度另起一组）
        │                                  WebdavBackupScreen ★（五行两组：启用开关 / 配置 ·
        │                                  备份文件夹 · 立即备份 · 从备份中恢复。「配置」是一个
        │                                  弹窗填三个字段（地址 / 账号 / 密码），**确定即测试**；
        │                                  后面三行按行收紧门槛，见 `webdav-backup.md` §3.10）
        │                                  WebdavRestoreScreen ★
        │                                  WebdavFolderScreen ★（**只列入口地址下的一层** +
        │                                  MKCOL 新建文件夹；点一行即选中并返回）
        │                                  WebdavFormat ★（摘要 / 相对日期 / 行内校验，**全纯函数**）
        │                                  ⚠️ 备份这一组是**手动**的：没有任何自动触发。
        │                                     状态行（主页那行的 summary）是唯一的提醒渠道
        │                                  ⚠️ 恢复页**没有「恢复最新」快捷入口**，且**先拉下来
        │                                     解码、再弹确认框** —— 好让框里的数字来自真实内容
        │                                  ⚠️ `http://` 是**合法但要二次确认**（家用 NAS 就是 http），
        │                                     不是禁止；https 之外的路径上一次都没有
        │                                  SettingsSection（二级页枚举）· SettingsViewModel
        │                                  ⚠️ 主页**只放入口行**，就地生效的控件一律进二级页
        │                                  主页两行只报「分类」：下载位置报档位、WebDAV 报开/关
        │                                  ⚠️ 二级页用 SettingSection 分区（弱色小标题 + 卡片）
        │                                  ⚠️ **间距与行高各自只有一个值**：标题↔说明 4dp
        │                                     (`RowSubtitle`)、行高 64dp (`Sizes.SettingsRowMin`)。
        │                                     内容卡上下 8dp（`SettingsContentCard`），只有主题页传 16dp。
        │                                     说明文字过长**换行撑开**，不省略号
        │                                  ⚠️ 要「松一点」加**卡片**的边距，不要动里面的元素尺寸
        │                                  ⚠️ 探测方法一律 `suspend`，由页面用
        │                                     `rememberCoroutineScope()` 起 —— 离开页面就停
        │                                  ⚠️ 备份/恢复**不走 viewModelScope 走 appScope** ——
        │                                     用户可能中途离开页面，取消会留下「不知道成没成」
        ├── schemas/                       Room 导出的 schema JSON（**进 git**，当前 v4）
        └── test/java/com/nekotoon/app/
            ├── data/api/ApiBodyCodeTest.kt
            ├── data/api/ApiUrlsTest.kt
            ├── data/db/DownloadStatusTest.kt
            ├── data/download/DownloadQueueTest.kt
            ├── data/net/ImageCacheKeyTest.kt
            ├── data/net/ImageHostMapperTest.kt
            ├── data/net/OrderedImgDomainsTest.kt
            ├── data/net/ProxyStatusTest.kt        ⚠️ 钉死 fail-safe 方向：读不到系统状态＝照常拦
            ├── data/net/RetryBackoffTest.kt
            ├── data/prefs/ReaderModeParseTest.kt
            ├── data/prefs/SearchHistoryTest.kt
            ├── data/download/DownloadStorePureTest.kt  ★ 迁移判定与命名规则：
            │                                      ` (1)` 变体不算页、`page_mine.img` 不算垃圾、
            │                                      meta 必须进复核、页集合要**严格相等**
            ├── data/download/PrivateStoreTest.kt
            ├── data/download/TreePathLabelTest.kt  ⚠️ `TreeStore` **只测这一个纯函数** ——
            │                                      别的只有真机能验，mock 出来的只会是假信心
            ├── data/repo/DownloadRepoTest.kt
            ├── data/repo/FavoriteGroupsTest.kt    收藏分组的几个纯函数（计数 / 筛选 / 卡片角标）
            ├── data/repo/GithubReleaseTest.kt     release JSON → ReleaseInfo：挑 `.apk` asset
            │                                      （`.apk.sha256` 不算）、缺字段的兜底
            ├── data/repo/GalleryRepoTest.kt       ⚠️ 导出到相册的三个纯函数（文件名 / magic bytes
            │                                      判格式 / 工作场合门禁）—— 猜错不崩、只会让用户
            │                                      看到一张打不开的图，正是最该钉住的那类
            ├── data/repo/ReaderPageTest.kt
            ├── data/update/UpdateVersionTest.kt   ⚠️ 版本比较的方向**两个方向都钉住** ——
            │                                      `isNewerVersion` 写反过一次，症状是永远查不出更新
            ├── data/backup/BackupFileTest.kt     🔐 文件名往返、**format/version 一定写得出**、
            │                                      version 太新要拒（且理由要说明白）
            ├── data/repo/BackupMergeTest.kt      🔐 `buildBackupFile` / `planMerge` 的全套规则：
            │                                      孤儿成员不导出、分组按名字认领、
            │                                      `addedAt` 用原值、「默认」跳过、
            │                                      本地/备份内重名各取 `createdAt` 最小的、
            │                                      **第二遍必须是空计划**（只增不删的可验证形态）
            ├── data/net/WebdavUrlTest.kt         🔐 `normalizeBase` 六种非法形态 +
            │                                      **`webdavFileUrl` 不许像 `resolve()` 那样吃掉一层目录**、
            │                                      **`collectionUrl` 必须补上末尾斜杠**、
            │                                      `joinBase` 的中文与路径穿越、`childUrl` 不许拼出双斜杠
            ├── data/net/WebdavFolderTest.kt      🔐 浏览页的两块纯逻辑：`resolveHref`
            │                                      （绝对路径 / 绝对 URL / 相对路径不猜）+
            │                                      `parsePropfindFolders`（只留目录、去掉父目录自己、
            │                                      中文名的编码与显示名分工）
            ├── data/net/WebdavPropfindTest.kt    🔐 命名空间前缀（`D:`/`d:`/无）、空 displayname、
            │                                      404 propstat 里的空属性、BOM/前导空白、
            │                                      **DOCTYPE 被拒**；外加错误文案的全部分支
            ├── data/net/WebdavClientTest.kt      🔐 **MockWebServer 起真服务**：401/403/404/405/5xx、
            │                                      **3xx 不跟随（断言 `requestCount == 1`）**、
            │                                      Basic 头对含冒号/中文/空密码的编码、
            │                                      **目录地址带末尾斜杠**、MOVE 的 Destination 与 Overwrite、
            │                                      **MKCOL 的路径与「405 = 重名」**、`get` 的 404 语义
            ├── ui/settings/WebdavFormatTest.kt   摘要文案、相对日期、行内校验，**全纯函数**
            │                                     （含「填完了」与「选好文件夹」是两个判据 ——
            │                                      合并会把「备份文件夹」那一页锁死）
            ├── data/prefs/WebdavStorePureTest.kt 🔐 `webdavFolderOrDefault`：默认目录 `nekotoon`
            │                                     **只在地址也空时才给** —— 一视同仁会让老配置
            │                                     （文件夹写在地址里）的基址凭空多出一层目录
            ├── data/storage/StorageUsageTest.kt   ⚠️ 钉死两处：总量为 0 不能算出 NaN、
            │                                     小于 1% 要显示 `<1%` 而不是 `0%`
            ├── ui/common/AlbumsPagerTest.kt
            ├── ui/common/ErrorsTest.kt
            ├── ui/common/GroupNameValidationTest.kt
            ├── ui/common/MarkdownBlocksTest.kt     Markdown → 块列表（含「没见过的语法不抛异常」）
            ├── ui/common/TitleFilterTest.kt        标题匹配的语义（空串 = 不过滤、子串、大小写）
            ├── ui/detail/TagBlockTest.kt
            ├── ui/reader/ImageAdjustMatrixTest.kt
            ├── ui/reader/PageSpreadTest.kt
            ├── ui/search/SearchFacetTest.kt       类型/语言拆段、facet 计数、「全部」≠ 选项之和
            ├── ui/shelf/HistoryTimeFilterTest.kt   时间分档（时区与「现在」都从参数进）
            ├── ui/shelf/ShelfFilterTest.kt         `#编号` 按 aid 精确命中、纯数字仍走标题
            ├── ui/update/ReleaseNotesTest.kt       掐头：只认「标题 + 含版本号」那一块
            └── ui/WorkSafeGuardTest.kt    ★ 源码扫描：防绕过工作场合模式
```

> 与原计划的差异：`HomeRepo` 并入了 `BrowseRepo`；`ui/lines/` 重构成了 `ui/settings/`；
> `ui/browse/` 现在只有分类相关；搜索是首页跳转过去的二级页，不是底部导航项；
> **`ui/downloads/` 后来真的单独建了包** —— 下载队列是底部导航的第四个 tab，
> 不再是书架里的一个 tab（见
> [`changes/download-queue-redesign.md`](./changes/download-queue-redesign.md)）。

---

## 三个必须做对的技术点 ★

这三条是与普通「调个 REST API」应用的根本区别。**写错会表现为随机的、难以定位的失败。**

### ① 域名解析 —— DoH 是**兜底**，不是主路径 ★ 已修正

> **原判断「必须内置 DoH 才能稳定可用」被实测推翻。**
>
> 2026-09-17 在本机网络实测：
>
> | 端点 | 结果 |
> |---|---|
> | `1.1.1.1` / `8.8.8.8` / `dns.google` | ❌ **全部超时** |
> | `dns.alidns.com` / `doh.pub` / `doh.360.cn` | ✅ 可达 |
> | 系统 DNS 解析 `api.wnacg*.date` / `qy0.ru` | ✅ 正常 |
> | 干净解析器（alidns DoH）解析 `img5.wnacg.download` | ❌ **NXDOMAIN（rcode=3）** |
>
> 关键在最后一条：`*.wnacg.download` **不是被污染成假 IP，而是在 DNS 里根本不存在** ——
> DoH 也拿不到任何东西。而真正要用的域名（API 线路、`qy0.ru`）系统 DNS 就能解析。
>
> 所以 DoH 的定位是**异常网络的兜底**，而「图片能加载」靠的是 §② 的域名替换，不是 DoH。

实现仍是 `okhttp3.Dns`，但**顺序反过来**：

```kotlin
class DohDns(
    private val client: OkHttpClient,        // 必须是**不挂本 Dns 的**独立 client
    initialEndpoint: String? = DohProvider.DEFAULT.endpoint,
    private val bootstrap: Dns = Dns.SYSTEM,
    private val ttlMillis: Long = 5 * 60_000,
) : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        // ① 系统 DNS 优先 —— 快，且本机网络下够用
        runCatching { bootstrap.lookup(hostname) }.getOrNull()
            ?.takeIf { it.isNotEmpty() }?.let { return cache(hostname, it) }
        // ② 用户选中的那一个 DoH 端点兜底；端点为 null（选了「关」）就直接抛
        ...
    }
}
```

要点：

- **DoH 端点本身要先用系统 DNS 解析**（bootstrap），否则死循环
- 解析结果**带 TTL 缓存**，不要每次请求都打 DoH
- 端点是**单个、用户可换**（存 DataStore）。设置页只有五项固定单选（`DohProvider`），
  **不提供手敲 / 增删** —— 曾经的「列表 + 长按删 + 添加弹窗」已废弃
- 「关」是**合法配置**：此时本解析器退化成纯系统 DNS 透传。不要再塞默认端点兜底，
  那会让设置页上的「关」变成骗人的选项
- 同时挂到 API 的 OkHttpClient **和** Coil 的 ImageLoader 上
- 用 RFC 8484 的 **DNS wire format**（`application/dns-message`），别依赖某家的 JSON 方言

**验证**：`DohDns` 在系统 DNS 正常时不应发起任何 DoH 请求；把系统 DNS 弄坏后能落到 DoH 端点。

### ② 图片域名替换 = 换**基域**，保留 **subdomain** ★ 已修正

`act=pages` 返回 `//img5.wnacg.download/data/...`，**该域名不可达** ——
且实测是 **NXDOMAIN**，不是被污染，DoH 也救不了（见 §①）。
同一张图的 `verify` 签名**跨域名通用**（实测），所以只需替换 host：

```
原始:  //img5.wnacg.download/data/3849/90/001.webp?verify=xxx
         └sub┘└──── base ────┘
保留:                      /data/3849/90/001.webp?verify=xxx
结果:  https://img5.qy0.ru/data/3849/90/001.webp?verify=xxx
              └─ 保留原 subdomain ─┘└─ 换成 domains.img 里的 ─┘
```

要点：

- `domains.img` 是**裸域名**（`qy0.ru` / `wnimg1.cfd`），需补 `https://`；
  `domains.api` 带前缀 —— 格式不同
- ⚠️⚠️ **裸域名不能直接当 host 用** —— 实测裸 `wnimg1.cfd` **解析失败**。
  必须拼成 `{原subdomain}.{裸域名}`：`img1.wnimg1.cfd` ✅ 与 `img5.qy0.ru` 返回**完全相同的字节数**
- 原 URL 是**协议相对**（`//` 开头），也要处理
- 替换用的是**全局的那一个**图片域名（设置页选的），只在拉页图列表时换**一次**。
  ⚠️ **不做「失败就换下一个域名」的候选链** —— 2026-09-18 已删，
  选哪个域名是用户的决定，见 [`changes/manual-image-domain-only.md`](./changes/manual-image-domain-only.md)
- ⚠️ **不要用正则从路径里抠页号** —— 页号位数不固定（`0001.webp` vs `001.webp`），
  页号一律用数组下标

### ③ 短时效签名下的下载设计 ★ Phase 6 新增

`verify` 的有效期只有 **0～6 小时**（见 `reader-api.md` §5.3），所以「把 URL 存下来慢慢下」
是不成立的。`DownloadWorker` 的三条规则：

1. **每次启动都重拉 `act=pages`** —— Worker 可能在任何时候被 WorkManager 唤醒，
   上一次的 URL 大概率已经过期。
2. **403 不等于网络错误** —— 它是**签名过期**的信号，换图片域名重试完全没用，
   唯一有效的动作是重拉页列表（最多 2 次，再失败就判定为别的问题，别空转）。
   这条要和 `IOException` / 5xx 严格区分开。
3. **续传以「页」为粒度，不依赖 HTTP Range** —— 页文件已存在且非空就跳过。
   Range 支持上游未确认，所以方案不建立在它之上。

⚠️ 页数变化（作品被重新上传）会让「下标 ↔ 页」的映射整体错位，**必须直接失败而不是接着下**：
已下好的那些文件不再对应正确的页。

---

## 接口层

严格对齐 [`reader-api.md`](./reader-api.md)。除握手为 `POST` 外全部 `GET`，无登录。
**1.2.4 起每个请求都要带签名头**（`X-Token` / `X-Ts` / `X-Sign`，见
[`changes/api-signing.md`](./changes/api-signing.md)），由 `ApiSigningInterceptor` 统一加。

```
POST {base}/?ctl=api&act=handshake              ← 换 token（每线路一次，约 2 小时）
GET  {base}/?ctl=api&act={action}
```

| 界面 | action | 参数 |
|---|---|---|
| 启动 | `app_config` | — |
| 首页 | `home` | — |
| 分类 | `category_tree` | — |
| 列表 | `albums` | **`cate_id`**, `page` |
| 搜索 | `search` | **`kw`**, `page` |
| 联想 | `suggest` | **`kw`** |
| 排行 | `ranking` | `type`(day/week/month/year/all), `page` |
| 详情·热门推荐 | `ranking`（抽样模式） | `pool`, `limit`, `rand`（+ 可选 `cate_id`），**不带 `type`** |
| 详情 | `detail` | `aid` |
| **阅读** | `pages` | `aid` |
| 评论 | `comments` | `aid`, `page` |

**容易踩的坑**（都要在 DTO 与文档注释里标注）：

1. 搜索参数是 **`kw` 不是 `q`** —— 用 `q=` 返回 openresty 404，
   但响应体里有个**误导性**的 `"q":""` 字段
2. 响应**恒为 HTTP 200**，错误在 body 的 `code`：
   `0` 成功 / `1` 参数错误 / `404` 作品不存在
3. `app_config` 的 `data.payload` 是 **JSON 字符串**，需要二次解析
4. `albums` **不支持排序**，不要做「按图片数排序」这类功能
5. `ranking` 的 `type` 传错**静默回退**到默认榜，不报错
6. `ranking` 的**抽样模式**（`pool`/`limit`/`rand`，详情页「热门推荐」用）
   ✅ 2026-10-25 真机验证可匿名拉取；`rand` 的具体语义仍未确证。响应里 `ended` 是
   **整数 0/1**（与 `user_albums` 的布尔形状不同），见 [`api.md` §2.10.5](./api.md)

> **新客户端（OTA 2026-10-23）新增**：`also_read` / `tag_rec`（详情页两个推荐）、
> `chapters`（章节）、`read_mark`（登录用户的阅读进度）、以及 `albums` / `ranking` /
> `favorites` 的 `paged=1` 分页模式、`search` 的 `sort` + 筛选参数 / `facets`。
> 契约见 [`reader-api.md` §3.8 / §4.4 / §4.5](./reader-api.md)。
> ✅ 2026-10-25 已验证：`also_read` / `tag_rec` / `user_albums`（投稿者页）。
> 其余仍未实盘验证。

---

## 分阶段实施

每阶段结束都是**可编译、可装真机**的完整状态。不要攒着一次构建。

### Phase 0 — 工程骨架 ✅ 已完成

- Gradle 配置、Version Catalog、`AndroidManifest.xml`
- 空 `MainActivity` + 一个 Hello Compose 界面
- `minSdk 26` / `targetSdk 36` / `compileSdk 36`（**原计划是 35，实际只能 36**，见前置条件）
- 包名 `com.wnacgreader.app`

**产出**：`./gradlew assembleDebug` 出一个能装的 APK。**已验证。**

### Phase 1 — 网络层 ✅ 已完成

- `DohDns`（系统 DNS 优先 + DoH 兜底）、`LineManager`（线路池 + 持久化）
- `ImageHostMapper`
- Retrofit + DTO + 统一错误处理（读 `code` 而非 HTTP 状态）
- **`ApiSigner`**（2026-10-25 追加）：握手换 token、`X-Token` / `X-Ts` / `X-Sign`；
  设备号持久化在 `api_device_id_v1`
- `AppContainer` 接线

**产出**：一个调试界面，能拉到 `app_config` 并显示线路列表与探测延迟。**界面已好，待真机验。**

### Phase 2 — 浏览与详情 ✅ 已完成（已真机验）

- 首页 / 分类 / 列表 / 搜索 / 排行榜 / 详情
- 分页加载、加载态与错误态
- Coil 接入（走 DoH + 图片域名替换）

> 2026-09-23 两处小修，**没有另开变更文档**，都补在各自既有的那篇里：
> **搜索页回车后联想词会回弹**（输入法按「搜索」是**两步提交**，而 `search()` 没取消
> 在途的防抖 job，结果出来 300ms 后又盖上一层联想词）——`search()` 补 `suggestJob?.cancel()`，
> 外加 `onKeywordChange` 对「输入框内容 == 已提交的词」直接跳过；
> 见 [`changes/search-history.md`](./changes/search-history.md) 的坑 7。
> **详情页简介正文可长按选中复制** —— `SelectionContainer` **只包那一段 `Text`**，
> 门禁沿用 `freeTextSuppressed`（那一整块只在 `WorkMode.OFF` 下渲染），不另加；
> 见 [`changes/detail-desc-section.md`](./changes/detail-desc-section.md)。

> 2026-09-23（见 [`changes/search-history-limit.md`](./changes/search-history-limit.md)）：
> 搜索历史**保留条数可配 20 / 30 / 50**（默认档仍是 20）—— 入口在设置首页「阅读设置」
> 那一组的下面，点开是抽屉；搜索页历史**超过 30 条时最后一个位子让给「+N」**，点它展开。
> ⚠️ 这一项**不是**阅读器的默认值，没有「下次启动生效」那一档 —— 改小档位会**立刻裁掉**
> 超出的记录（裁的是最早搜过的那些）。

### Phase 3 — 阅读器 ★ 核心 ✅ 已完成（已真机验）

> Phase 5/6 之后补充：页图加载改为经 `PageImage`，**失败按官方退避原地重试 + 等待提示**
> （原来的裸 `AsyncImage` 失败后是永久黑屏且没有重试入口）；
> 有本地下载时优先用本地文件，显示「离线」。
>
> 2026-09-18 重做（见 [`changes/reader-redesign.md`](./changes/reader-redesign.md)）：
> **进度滑块原来是死控件**（接了上报用的 `onPageChanged`，从不驱动滚动），已拆成
> 「上报 / 请求」两条路；阅读方式扩成三种；顶栏加标题 / 收藏 / 下载；新增画面调节；
> 阅读器改为全屏（不再吃 Scaffold 的内边距）。
>
> 2026-09-19（见 [`changes/reader-progress-prefetch-and-zoom-float.md`](./changes/reader-progress-prefetch-and-zoom-float.md)）：
> **进度滑块「只能点、不能拖」的根因是 `blockTouches()`** —— 它每帧在 Main 通道 consume 所有
> change，破坏了 M3 `Slider`（`DragGestureNode`）在 `PointerEventPass.Final` 的消费确认，
> 手势转入 `AwaitGesturePickup` 后永远捡不起来。进度条因此改成**自绘**（`PageProgressBar`），
> 在 `Initial` 通道自己消费、不参与那套机制；三种模式的跳页
> 一律改**瞬移**（原来单页 / 双页用 `animateScrollToPage`，会把路径上每一页都加载一遍）；
> 预热抽成三模式共用、前后各 2 页；加尾页；上下滚动模式放大时当前页浮起成全屏单页。
>
> 2026-09-20（见 [`changes/block-touches-vs-scroll-gesture.md`](./changes/block-touches-vs-scroll-gesture.md)）：
> **上面那个坑的根因填掉了，而且它当时的影响范围被低估了** ——
> `ScrollableNode`（`scrollable` / `verticalScroll` / `LazyColumn` / `HorizontalPager`）
> 和 M3 `Slider` 的 `DraggableNode` **是同一个 `DragGestureNode`**，
> 所以「每帧 consume 所有 change」打死的不只是进度条，**二级页所有列表的慢速拖拽全中招**。
> 现象是「**快速甩能滑 / 按住停一下再慢慢拖完全拖不动 / 等一会又能滑**」，
> 和掉帧、网络都无关（`atrace` 里那份主线程搁浅是真的，但那是另一个病）。
> `blockTouches()` 已改成**只消费 DOWN** —— 挡点击穿透只需要它；
> `PageProgressBar` 保持自绘不动（触达区更大，换回 M3 `Slider` 没有收益）。
>
> 2026-09-23（见 [`changes/reader-brightness-info-and-auto.md`](./changes/reader-brightness-info-and-auto.md)）：
> 补三件「阅读时想马上做、当时做不到」的事 —— **左侧竖滑调系统背光**（拖动时一枚淡淡的
> 太阳图标 + 百分比）、**底栏上方加一行「标题 · 时间 · 电量」**（标题从顶栏搬下来，
> 那一格让给新的自动模式开关）、**自动模式**（纵向匀速滚动 / 单页·双页定时翻页）。
> ⚠️ 背光与设置页那个「亮度」（图片滤镜 `ImageAdjust.brightness`）是**两回事**，两个并存。
> ⚠️ 手势的夺轴是 `frontend.md` §五 那条「只消费 DOWN」的**唯一窄例外**，别把它当范例扩大。
>
> 2026-09-23（见 [`changes/reader-page-export.md`](./changes/reader-page-export.md)）：
> 加**长按页图 → 保存这一张原图到系统相册**。为此加了项目**第一个运行时权限**
> （`WRITE_EXTERNAL_STORAGE`，带 `maxSdkVersion="28"` —— Android 10 起写相册零权限，
> 所以 29+ 上系统会把这条**主动藏起来**）。
> ⚠️ 工作场合门禁只有导出函数那一个入口能拦，`WorkSafeGuardTest` 覆盖不到；
> ⚠️ 提示条在阅读器里要让位 `Sizes.ReaderChromeOverlap`（104dp），
> 否则「已保存到相册」会压在进度条上。
>
> 2026-09-23（见 [`changes/download-progress-notification.md`](./changes/download-progress-notification.md)）：
> 加**下载进度通知**，连带 `POST_NOTIFICATIONS`（第二条运行时权限，**没有** `maxSdkVersion` ——
> 它是 API 33+ 才出现的，33 以下系统自己会忽略该声明）。申请时机是用户第一次点「开始下载」，
> 被拒只降级（下载照跑，只是通知栏里没有）。⛔ **没有前台服务**：这条通知不保活，
> 长下载被 JobScheduler 掐断的现有行为不变。

- 三种模式：**上下滚动**（`LazyColumn`）、**单页**、**双页**（都是 `HorizontalPager`），
  在阅读设置弹层里切换（`ReaderSettingsSheet`，底栏那一行只留进度条）；
  **共享同一个页索引**，切换时位置保持
- 双页按**首屏独占**配对（第 1 页单独一屏，之后 2-3、4-5…），换算在
  `ui/reader/PageSpread.kt`；整个跨页共用一套缩放
- 双指缩放、双击缩放、放大后拖动；放大时锁住外层滚动
- 上下滚动模式放大时当前页**浮起成全屏单页**（`ui/reader/ReaderScreen.kt` 的 `floating`；
  与列表项**共享同一个 `ZoomState`**，捏合不断档），缩回 1x 自动收回
- 点击区域控制（左 / 中 / 右）—— 翻页模式下有效；中心点击切换控制层显隐
- **系统背光手势**：屏幕左侧 1/4 内竖拖调 `window.attributes.screenBrightness`
  （上滑变亮，一屏高 = 100% 行程），拖动时显示太阳图标 + 百分比；记忆值落盘、
  退出阅读器时还原进门前读到的原值。⚠️ 与「画面调节」里的**亮度**（图片滤镜）是两回事，
  两个并存。⚠️ 它的夺轴是 `frontend.md` §五「只消费 DOWN」的**唯一窄例外**。
  见 [`changes/reader-brightness-info-and-auto.md`](./changes/reader-brightness-info-and-auto.md)
- 进度滑块：拖动时页码跟手**且列表实时跟着瞬移**（前沿 100ms / 尾沿 120ms 两层节流），
  松手做最终精确跳（`ReaderViewModel.seekTo` → `seek` StateFlow）
- **跳页一律瞬移**（`scrollToItem` / `scrollToPage`）—— 用 `animateScrollToPage` 会让
  pager 真的扫过路径上每一页，每页各发一次图片请求
- 三种模式末尾都有黑底尾页「已经是最后一张了」；上下滚动模式那一项的高度必须是
  `max(页高, 视口高)`，否则进度条到不了最后一页（见变更文档的推导）
- 页图预热三种模式共用（`ui/reader/ReaderPrefetch.kt`）：前后各 2 页、与显示请求等价
- 原图 / `lq` 低画质切换（高速模式）
- **翻页方向**（从左往右 / 从右往左）：`HorizontalPager(reverseLayout = ...)`，双页下
  同屏**页号大的在左**、首屏独占那一页落右边；点击分区跟着对调。
  见 [`changes/reader-defaults-and-start-tab.md`](./changes/reader-defaults-and-start-tab.md)
- ⚠️ **阅读方式 / 阅读质量 / 翻页方向 / 自动滚动速度这四项是「默认值」，住在「设置 → 阅读设置」里**。
  阅读器弹层里改的**只对本次阅读生效**，退出即还原 —— `ReaderViewModel` 那四个 setter
  不写 DataStore。**「双指缩放」与「画面调节」相反，仍然落盘**（调一次管很久的观感设置），
  弹层里那六项是「四行会话态 + 两行落盘」的混合体，是有意的不对称，别统一
- **动图（GIF / 动态 WebP）**：解码器按 SDK 分档（28+ `AnimatedImageDecoder` / 26/27 `GifDecoder`，
  后者在 26/27 上动态 WebP 只有第一帧）；**进屏播、离屏停**（`LocalPlayingPages`，
  纵向模式靠 `LazyColumn` 回收天然生效），马赛克档冻结成静态首帧。
  见 `changes/reader-animated-images.md`
- 画面调节：灰度 / 饱和度 / 亮度 / 对比度，全局生效，经 `ColorMatrix` 作用于页图
- 底栏上方一行**无底**信息条：标题 · 24 小时制时间 · 电量（**横排**图标 + 百分比）——
  与底栏**同一套进出动画**；标题仍过 `maskedTitle`（工作场合模式下是「作品 #id」）。
  去掉胶囊底是因为三块同质的浅色面会摊薄进度条那一层，可读性交给
  `ui/reader/ReaderOverlayText.kt` 的**白填充 + 深描边**
- **自动模式**（顶栏开关）：纵向按**时间**匀速滚动（速度口径是**秒 / 屏**，不受帧率影响），
  单页 / 双页定时翻一屏（首屏 1.5 秒后就有第一下动作）；**手动一拖即停**，到底自动停。
  ⚠️ 方向不自己算 —— `reverseLayout` 已经把页序和屏幕左右对齐了
- 顶栏：返回 / **自动滚动** / 收藏 / 下载（后两个与详情页共用同一对开关，
  `ui/common/AlbumActions.kt`）；**标题不在这里**，搬到了底栏上方的信息条
- **长按页图 → 保存这一张原图到系统相册**（`data/repo/GalleryRepo.kt`）：
  字节取本地副本 / Coil 磁盘缓存 / `downloadClient` 三条源，**一律 `page.url` 原图**；
  API 29+ 写 `MediaStore`（零权限），26–28 写公共 `Pictures/NekoToon/` + `scanFile`。
  ⚠️ **工作场合模式下禁掉**（`canExportToGallery(mode)` 是导出函数的必填参数）——
  糊着马赛克时页面数据里存的仍是原图 URL，而 `WorkSafeGuardTest` 覆盖不到这条路径。
  见 [`changes/reader-page-export.md`](./changes/reader-page-export.md)
- 每页按 `w`/`h` 预分配占位，Coil 拿到精确尺寸后下采样
- **不在加载路径上联网**：元数据只读本地库，只有用户点收藏 / 下载且本地缺失时才拉一次详情

### Phase 4 — 本地书架与进度 ✅ 已完成

- Room：收藏、阅读历史、每本的阅读位置
- 书架界面、继续阅读入口

**产出**：关掉应用再打开，能回到上次位置。**已真机验。**

实际落地与计划的差异：

- 书架是**三个 tab**（收藏 / 浏览记录 / 已缓存），收藏独立成一个 tab
- 「浏览记录」按 `COALESCE(progress.updatedAt, history.viewedAt)` 排序 ——
  读过的排前面，直接就是「继续阅读」入口，不需要再单开一条查询
- 收藏 / 浏览记录点卡片**接着读**（直接进阅读器）；**已缓存的合集卡点卡片进下载管理**，
  阅读走行内按钮 / 网格长按菜单（见 [`changes/series-progress-and-cached-read.md`](./changes/series-progress-and-cached-read.md)）。
  长按仍进详情。
- 进度保存用 `MutableSharedFlow` + `debounce(500ms)`，`onCleared` 时再刷一次盘

**后续追加**（见 [`changes/favorite-groups.md`](./changes/favorite-groups.md)）：
收藏 tab 支持**分组**。DB 升到 v3，加 `favorite_groups` / `favorite_group_members` 两张表
（靠手写 `MIGRATION_2_3`，没有 `fallbackToDestructiveMigration`）。
合成行**不落表**，筛选**不持久化**。
界面按动作分三种形态（见 [`changes/favorite-groups.md`](./changes/favorite-groups.md) §二）：
`⌕` 打开**带搜索的行列表弹层**负责找与管，长按作品 / 详情页 ♥ / 阅读器 ♥
打开**勾选行弹层**负责多选。
（顶部那条常驻胶囊条已在 [`changes/shelf-and-downloads-polish.md`](./changes/shelf-and-downloads-polish.md)
里换成通用 `ListToolbar` 上的一个筛选 chip —— 下面「再后续」里提到的钉住也跟着作废。）

**再后续**（见 [`changes/favorites-pin-and-multiselect.md`](./changes/favorites-pin-and-multiselect.md)）：
DB 升到 **v4**（`favorite_groups` 加 `pinned`，靠手写 `MIGRATION_3_4`）。
收藏列补上搜索与多选（**作用范围仅限当前分组**）。

**再再再再后续**（2026-09-23，未另开 `changes/` 文档）：

- 批量操作条从「底部横向文字胶囊」改成 **右下角竖排图标圆钮簇**（`SelectionActionCluster` +
  `SelectionIconAction`，位置与长相照下载页那个浮起舱；破坏性的放最上、主动作放最下）。
  ⚠️ 一簇全是图标，**动作范围只由确认框交代** —— 「移出分组」与「取消收藏」的差别全在那几句正文里。
- 动作按列分：**收藏列** = 取消收藏（**断心 `HeartBroken`**，不能用空心心 —— 它和另两列的实心 ♥
  同族，一加一减会读反）+ 移出分组（仅筛在某个分组时）+ 加入分组；
  **浏览记录 / 已缓存** = 删除 + 加入收藏（这两列的网格视图没有行内按钮，批量是那里唯一的收藏入口）。
- 「加入收藏 / 加入分组」都走新增的 `LibraryDao.addFavorites`（元数据 + 收藏 + 归属一个事务）：
  **只增不减**，与单本长按弹层的 `setGroups`（覆盖式）是两件事 —— 批量弹层的勾选框画不出
  N 本的现状，预勾任何一项都会把「取消勾 = 移出」那个读法带进来。
  已缓存列收藏时补 `downloads` 表那份兜底元数据（从没进过详情页的书 `albums` 里没有行）。
- ⚠️ `observeFavorites()` 的 `ORDER BY` 补了第二键 `f.aid DESC`：批量写入给 N 行同一个
  `addedAt`，只按时间排时顺序对 SQLite 是未定义的（同 `DownloadDao` 那条 `updatedAt` 的坑）。
- 弹层文案由 `GroupPickerIntent` 三态（`Single` / `BatchFavorite` / `BatchGroup`）一处决定，
  调用方只声明意图 —— 不许改成「调用方各传一份文案」。

**再再后续**（见 [`changes/group-label-and-ungrouped-filter.md`](./changes/group-label-and-ungrouped-filter.md)
与 [`changes/reader-entry-records-history.md`](./changes/reader-entry-records-history.md)）：

- 合成行从一格变两格：**「全部」**（= 不筛，原「默认」）+ **「未分组」**（没归类的那些）。
  筛选取值收敛成 `GroupFilter` 三态（`LibraryRepo.kt`），过滤函数 `favoritesInFilter`。
- 卡片左下角的分组名在多个分组时是 `名字 | +N`；**筛到某个分组的那一列不显示分组名**。
- **进阅读器也算一笔浏览记录**（详情页那条路径不变），元数据走
  `localAlbum() ?: downloadAlbum()`，阅读器加载路径**仍然零网络请求**。

**再再再后续**（见 [`changes/shelf-history-time-filter.md`](./changes/shelf-history-time-filter.md)）：
「浏览记录」列多一枚取值 chip = **时间分档**（全部时间 / 今天 / 近 7 天 / 近 30 天 / 更早），
筛的是 `ShelfRow.lastSeenAt`（与这一列的排序表达式同源），取值**不持久化**。
「已缓存」列**刻意不加**（受存储限制、两屏以内，滚动本身就是时间定位）。

**再再再再再后续**（见 [`changes/series-progress-and-cached-read.md`](./changes/series-progress-and-cached-read.md)）：
合集进度条表示**整部**（`(话序−1 + 本话已读页/本话页数) / 总话数`），不是本话百分比；
已缓存合集卡的进度用**组内续读点**计算，与「阅读」打开的是同一话。
章节列表（列表封面 / 格子右上角）标已缓存。

### Phase 5 — 线路切换与测速 UI ✅ 已完成

- 线路列表、手动测速、手动选择、显示当前线路
- 图片线路独立管理

**产出**：用户能自己切线路并看到延迟。**已真机验。**

实际落地与计划的差异：

- 图片域名的排序收敛成 `LinesUiState.orderedImgDomains` 一个派生属性 ——
  全 App 的封面都走 `coverUrl(...) → first()`，所以只要 `AppNav` 传它，
  首页 / 搜索 / 详情 / 书架**一行都不用改**
- 顺带修了一个既有 bug：探测 RTT 被 `ThrottleInterceptor` 污染（7 条线路抢 4 个 permit）

> ⚠️ **「自动择优 + 失败切换」后来被整套删掉了。**
> 它是个请求放大器（进设置页就探 8~10 个请求、失败时一次请求放大成 N 次），
> 而且出口 IP 被限速时会「重试 → 更被限速」自锁。
> 现在的模型是**固定一条 + 手动测速**，见
> [`changes/line-selection-model.md`](./changes/line-selection-model.md)。
>
> ⚠️ **测速后来改成串行发了**（一条测完再测下一条），请求**总数不变**，
> 但不再并发 —— 并发会把彼此的排队时间算进 RTT，量出来的快慢不可比。
> 见 [`changes/line-page-merge-and-probe-feedback.md`](./changes/line-page-merge-and-probe-feedback.md)。

### Phase 6 — 下载与离线 ✅ 已完成

- WorkManager 下载队列、并发控制、页粒度续传
- **下载默认落应用私有目录** `filesDir/downloads/{aid}/`，零权限
- 离线阅读入口

**产出**：能下载一整本并离线阅读。**已真机验**（67 页样本 → 10.7MB → 断网可读）。

**已修订的偏离**（原文记的是「不做 SAF」，2026-09-20 翻转，见
[`changes/download-location-saf.md`](./changes/download-location-saf.md)）：

1. **~~不做 SAF~~ → 做，但只作为可选项。** 当初的理由是「失败面大、换来的只是
   『文件在文件管理器里可见』」。现在换来的东西变了：放进公共目录的文件
   **不随应用数据被清掉**（卸载重装 / 清除数据之后内容还在）。默认仍是私有目录，
   用户在设置 → 存储 → **下载位置**里可以自选一个文件夹，改完**立即后台迁移**已下内容。
   ⚠️ 当年那条「`DocumentFile` 逐文件写入慢」已经失效 —— **`DocumentFile` 一次都不用**，
   读走一次 `childDocuments` projection query（1 IPC/本，`listFiles()` 是 N+1）。
2. **续传是「页」粒度，不是「字节」粒度**。HTTP Range 支持上游未确认，
   所以不建立在它之上。目录约定（`page_00000.part` → rename 成 `.img`）已经留好，
   真确认支持 Range 再加也不动 DB。

> ⚠️ **存储那层在 [`changes/download-location-saf.md`](./changes/download-location-saf.md)
> 里被抽走了。** 「内容存哪儿、文件叫什么、怎么写才原子」现在归
> `data/download/DownloadStore`（`PrivateStore` / `TreeStore` 两个实现），
> `DownloadRepo` 只管「下什么、下了多少、状态怎么流转」。
> ⚠️ 它的所有磁盘方法都是 `suspend`（SAF 那套全是 ContentProvider IPC，
> 落在主线程上就是 ANR），所以调用点里 `runCatching { … }.getOrNull()`
> 会把 `CancellationException` 一起吞掉 —— 见 `ReaderViewModel.load()`。

> ⚠️ **下载的界面在 [`changes/download-queue-redesign.md`](./changes/download-queue-redesign.md)
> 里被重做过。** 引擎三层（`DownloadScheduler` / `DownloadWorker` / `DownloadRepo`）没变，
> 变的是它长在哪：详情页只留一个加入队列的小开关，任务管理挪进底部导航的「下载」tab，
> 书架第三 tab 改成只列下完的「已缓存」。同时**加入队列不再等于立刻下载** ——
> 加入只写一行 `PAUSED`，用户点「开始」才动。

---

## 验证方式

**每阶段**：

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest          # 纯逻辑单测（URL 拼装、域名替换、退避、分页状态、搜索历史合并）
"F:/Android_SDK/platform-tools/adb.exe" install -r app/build/outputs/apk/debug/app-debug.apk
"F:/Android_SDK/platform-tools/adb.exe" logcat -s wnacgReader:V
```

> `adb` 不在 PATH，用绝对路径。

**JVM 单测能覆盖的**（已落地，`app/src/test/`）：
图片域名替换的全部边界、图片缓存 key 的稳定性、退避时刻表、`kw` 参数不被写成 `q`、
信封 `code != 0` 抛 `ApiException`、收藏分组的计数与筛选、分组名校验、
WebDAV 的地址规范化 / PROPFIND 解析 / 备份编解码 / 合并计划 / 错误文案，
以及**用 MockWebServer 对着真 HTTP 服务跑 `WebdavClient`**。
这些是**不需要设备**就能验证的部分，优先写。

> ⚠️ **Room 的真实行为测不到** —— 没有 instrumented test、没有 Robolectric。
> 所以表结构 / 迁移 / 跨表不变式（例如「取消收藏要一起清掉分组归属」）
> 只能真机手测，写进对应那篇 `changes/` 末尾的「验收清单」。
> 新加表或改迁移时**必须**补一条。

> ⚠️ **`BackupRepo` 也测不到**（它依赖 `LibraryRepo`（Room）和 `WebdavStore`（DataStore））。
> 所以它那条链路 —— 发布流程、回读校验、回滚、`running` 状态 —— **只有真机能验**。
> 这是 WebDAV 那一轮最大的测试缺口，写在 `changes/webdav-backup.md` 的「已知限制」里，
> 没有假装它不存在。想补的话，引入 Robolectric 是一次独立决定（本项目至今不引）。

**限流参数全部来自官方 APK 的提取**，不是估的：见 [`rate-limit.md`](./rate-limit.md)
与 [`changes/rate-limit-alignment.md`](./changes/rate-limit-alignment.md)。
请求计数器（`RequestCounter`，logcat tag `ReqCount`）用来验证改动效果。

**必须真机验的**：DoH 解析、线路探测与切换、Coil 实际下载、阅读器内存。

**Phase 1 专项**（网络层是根基，单独验）：

- 污染网络下能否解析并连上 API 线路
- 7 条线路的探测延迟是否合理
- ~~断开一条线路时是否自动切换~~（失败切换已删除，见下方标注）
- `act=pages` 返回的图片 URL 替换后能否真的下载成功

**Phase 3 专项**（阅读器）：

- 67 页与 495 页样本各跑一遍
- 495 页要验证**长列表不 OOM**（最容易出问题的地方）
- 两种阅读模式切换后位置是否保持

**回归基准样本**（写进测试）：

| aid | 特点 |
|---|---|
| `385414` | 67 页，页号 4 位，`tags` 为空 |
| `384990` | **495 页**，页号 3 位，`tags` 有值 —— 同时覆盖长列表与页号位数两个边界 |

---

## 明确不做的事

- ❌ **不安装任何构建环境** —— JDK / Android SDK / Android Studio 全部由作者手动安装
- ❌ 不实现账号系统（登录、收藏同步、评论发布）—— 需要登录凭据与账号态接口，
  与「请求签名」（1.2.4 起已实现）是两回事，第一版不做
  > 但「收藏不因卸载而丢」这件事由**用户自己的 WebDAV 服务器**兜住了（手动备份 / 恢复），
  > 见 [`changes/webdav-backup.md`](./changes/webdav-backup.md)。它和官方账号无关。
- ❌ **不做自动备份、不做双向同步** —— 只手动 + 状态行提醒。真要做得单独处理
  「后台失败没人看见」「在移动数据上偷偷上传」「和下载抢带宽」三件事，是一次独立改动
- ❌ **备份不含阅读进度 / 浏览记录 / 设置** —— 进度换台设备未必有意义（页数可能变了）；
  设置要逐项列白名单，以后每加一个设置项都得回来改
- ❌ **不支持 WebDAV 的 Digest 认证，也不替用户猜路径建目录** —— 只支持 Basic（含各家
  app password）；文件夹由用户在「备份文件夹」页**显式**新建（MKCOL，见 `webdav-backup.md`
  §3.6），备份时目录不存在就 404 明确报错，不去猜
- ❌ **不抓取网页** —— 全部走 API
- ❌ 不调用 `act=app_ads` —— 无广告
- ❌ 不做 iOS / 跨平台
- ❌ 不做「按图片数排序」（API 不支持）
