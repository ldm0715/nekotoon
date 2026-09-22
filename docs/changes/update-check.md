# 检查更新（GitHub Releases）

## 背景

App 此前**没有任何更新通道**：`versionName` 是 `app/build.gradle.kts` 里的字面量，
设置页顶部那枚版本药丸是不可点的死件。用户只能自己上 GitHub Release 页看有没有新版。

现在两条路：**自动**（设置页「关于」组一个开关，默认开，冷启动查一次）+
**手动**（点设置页最上面那枚版本药丸）。

⚠️ **站点自己的 OTA 通道**（`AppConfig.VersionInfo` / `ota_enabled` / `Domains.ota`）
是 wnacg 站点侧的东西，**不是本项目的发版通道**，本次一个字没动。

## 改了什么

| 位置 | 改动 |
|---|---|
| `data/repo/UpdateRepo.kt` | `REPO_SLUG` / `REPO_URL` / `/releases/latest` + `ReleaseInfo` |
| `data/api/dto/GithubRelease.kt` | release 响应的 DTO（只取用得到的字段） |
| `data/update/UpdateVersion.kt` | `compareVersions` / `isNewerVersion` / `endOfLocalDay`（纯函数） |
| `data/update/ApkInstaller.kt` | 验签 + FileProvider + 拉起安装器 |
| `data/net/HttpClients.kt` | 新增 `update()` 工厂 |
| `ui/common/Markdown.kt` | Markdown 解析 + 渲染（**唯一渲染点**） |
| `ui/update/ReleaseNotes.kt` | 更新说明的「掐头」（纯函数） |
| `ui/update/UpdateViewModel.kt` · `UpdateSheet.kt` | 状态机与弹层 |
| `ui/settings/SettingsScreen.kt` | 版本药丸变成检查入口；「关于」组加开关行 |
| `ui/nav/AppNav.kt` | 顶层建 VM、冷启动触发、渲染弹层 |
| `AndroidManifest.xml` | `REQUEST_INSTALL_PACKAGES` + FileProvider |

## 为什么

### 更新源用 `/releases/latest`

它**本身就排除 draft 与 prerelease**，省掉一整套「哪个才算是新版」的本地判断。
未认证访问限额 60 次/时/IP —— 够用，所以**不引 token**（引了就得存凭据，那是另一类问题）。

### 网络 client 与 `webdav()` 是**一对反例**

新 client `HttpClients.update()` **不挂 `DohDns`**（那是把域名导向 wnacg 的 DoH 端点的，
`api.github.com` 走它只会解析失败）、**不挂 `ThrottleInterceptor`**（那是上游风控用的，
GitHub 的请求不该去抢那几个 permit）—— 这两条与 `webdav()` 相同。

**但 `followRedirects` 正好相反**：release asset 的直链会 302 到
`objects.githubusercontent.com`，不跟随就是下一个空文件。⚠️ 改这一句之前先想清楚是哪一种请求。

### Markdown 只引解析器，不引成套渲染库

`org.jetbrains:markdown-jvm`（纯 Kotlin，零 Compose 依赖，Apache-2.0），AST 由
`ui/common/Markdown.kt` 自己画成 `AnnotatedString`。

**不用** `com.mikepenz:multiplatform-markdown-renderer-m3` / `compose-richtext`：
它们自带一套字号与块级排版，与 `.claude/rules/ui-design.md` §五「`AppTypography` 是全 App
唯一的字号来源」直接冲突，要逐个字段映射回来，净代码并不更少。

### ⚠️ 三个真踩到的坑

**① AST 结构和猜的不一样（三处）。** 先写代码再编译，测试红了三次：

| 猜的 | 实际 |
|---|---|
| `ATX_HEADING` | 按级分成 `ATX_1`…`ATX_6` 六个类型，没有统一的那个 |
| `LINK_DESTINATION` 里含 `(` `)` | 括号是它的**兄弟节点**，直接取节点原文即可；照猜的剥括号会把 URL 当正文吐出来 |
| `CODE_FENCE_CONTENT` 一整块 | **每行一个** token，中间夹 `EOL` |

教训：**不要猜第三方解析器的 AST**。写一个临时测试 dump 出树来看（看完删掉），
比反复猜快得多。`markdownBlocks` 是纯函数，这件事在 JVM 上就能做完，不用装机。

**② `isNewerVersion` 的方向写反了 —— 测试抓到的真 bug。**
`compareVersions(a, b)` 是标准 `compareTo` 语义（正数表示**第一个**参数大），
而判断写成了 `compareVersions(本机, 远端) > 0` —— 那等于「本机比远端新才算有新版」，
**永远查不出更新**。现在两个方向都钉在测试里。⚠️ 两个函数方向相反，别当成一回事。

**③ 字号阶梯：三级标题比它管的正文还小。** `### 新增` 原本映射 `titleSmall`(14/20 Medium)，
而正文是 `bodyMedium`(14/20) —— **同字号**；而正文里的 `**粗体**` 是 SemiBold，
比 Medium 的标题还重，于是标题看着**比它管的正文更弱**。
映射改成 `headlineSmall` / `titleLarge` / `titleMedium`（三级 = 区块标题那一档）。

### 两道抑制 + 一条「不许刷存在感」

| 动作 | 存什么 | 效果 |
|---|---|---|
| 今日不再提醒 | `UPDATE_SNOOZE_UNTIL` = 本地当天末尾 | 今天**连自动检查都不跑**；手动查照常 |
| 跳过此版本 | `UPDATE_SKIPPED_VERSION` = 版本号 | 该版本不再自动**弹**；手动查照常显示 |

⚠️ 「今日不再提醒」能连检查一起跳过（纯时间判据，不需要知道版本号）；「跳过此版本」**不能** ——
要判断「是不是被跳过的那个版本」本身就得先查一次。所以那条只压弹层。

两者都**只压自动那一档** —— 用户主动点药丸问的，把答案吞掉就是骗人。

⚠️ 「今日」是**日历日**（到今晚翻篇），不是「此刻 + 24 小时」。`endOfLocalDay` 的
`zone` 显式传参，否则测试结果跟着跑测机器的时区变。

### ⚠️ 自动检查**不许改变界面**（`UpdateUiState.Checking(manual)`）

药丸变「检查中…」**只在手动查那次**。冷启动的自动检查从头到尾不改药丸的一个字。

第一版没区分，于是**每次冷启动药丸都会先变成「检查中…」**（`runCheck` 无条件设那个状态），
查到新版后因为被跳过 / 勿扰而**不弹**，再变回版本号。用户看到的正是中间那段，
而他刚点过「跳过此版本」—— 读起来就是「我明明说了别查，它怎么还在查」。
再加上网络慢 / 失败重试时这段能停十几秒，更坐实了那个误读。

**判据**：用户没要求的动作，不该在界面上留下痕迹。

### 自动检查挂在 `AppNavHost`，不挂 `ProxyGate`

`AppNavHost` 只在两道门禁（`AppLockGate` / `ProxyGate`）都放行之后才组合，所以
「门禁之后查一次」的效果等价，却不用去动那道门禁。护栏是进程内的 `AtomicBoolean`
（同 `AppContainer.bootstrapDownloads`）—— 一天冷启动几次就查几次，远低于 60 次/时。

⚠️ 读设置必须是**快照**（`settings.autoCheckUpdate.first()`），不能实时订阅 ——
同 `AppContainer._proxyGuardAtLaunch` 那条约定。

### ⚠️ 验签是这条 OTA 路径**唯一**的安全边界

HTTPS 只保证「从 github.com 拿到的东西没被改过」，**不保证那个文件就是我们的 APK**
（仓库被换、release 被改、设备上装了自定义根证书都能绕过）。所以下载完先比
**包名**与**签名者 SHA-256**，任何一条不符就删文件。

⚠️ 这条路径在**调试包上永远过不了**（debug keystore 与正式 keystore 是两个密钥）。
这是**设计如此**，不是 bug —— 但第一版文案只写「安装包校验不通过，已丢弃」，
用户只能来问开发者。现在按原因分档：

- `UNREADABLE` → 「下载到的文件不是一个完整的安装包」
- `WRONG_PACKAGE` → 「下载到的不是 NekoToon 的安装包」
- `WRONG_SIGNER` + **本机是调试包** → 「本机装的是调试包，与发布包的签名不同 ——
  应用内更新只在正式签名版上可用」（这句话要直说，否则用户只会反复重试）

## 别踩回去

- **不要为了测试放宽验签**，也不要给 `debug` 构建挂正式签名 —— 那会让一个 debug 包
  带上正式签名，误发出去会被当成正式包。
- **不要给更新说明加「去尾」规则**（比如过滤掉结尾的校验段）。说明里写什么是发版的人的
  事，应用没有立场替他猜哪一段多余。想让弹层短一点，就在写更新日志时写短一点。
  这一条在 `ReleaseNotes.kt` 的 KDoc 和 `ReleaseNotesTest` 里都钉着。
- **不要改 `verification` 的 `followRedirects`**，理由见上。
- **不要把 `MarkdownBody` 绕过去**直接引渲染库，理由见上。
- **不要把自动检查挪进 `ProxyGate.kt`** —— 现在的挂点等价且不动那道门禁。
- **不要让自动检查改变药丸**（`Checking.manual` 那一位）。理由见上。
- **「今日不再提醒」不要写成「此刻 + 24h」**，见上。

## 验收清单

**通过的样子：**

1. 设置页「关于」组两行：`自动检查更新`（默认开）+ `GitHub 仓库`；两张卡圆角正常。
2. 点最上面那枚版本药丸 → 变「检查中…」→ 提示「已是最新版本」。
3. 断网点药丸 → 提示「检查更新失败：连不上 GitHub：…」，不崩。
4. 仓库有更高 tag 的 release（带 `.apk` asset）时冷启动 → 自动弹层。标题 `新版本 · 日期`，
   下面一枚 `本机版本 → 新版本` 的胶囊；正文里的 `### 新增` 等**明显大于**正文，
   且**不出现裸的 `##` / `-`**。
5. 正文开头那行 `## 0.1.0 — 2026-09-21` **不出现**（和标题重复）。
6. **冷启动期间药丸始终显示版本号**，不会闪一下「检查中…」；只有点它才变。
7. 「跳过此版本」→ 重开不自动弹；点药丸手动查**仍然弹**。
8. 「今日不再提醒」→ 重开不自动弹、**也不会发那次请求**（`logcat -s ReqCount` 里没有
   `update`）；点药丸手动查仍弹；跨过今晚再冷启动会重新弹。
9. 关掉「自动检查更新」→ 重开 App 不发请求（`logcat -s ReqCount` 里没有 `update`）。
10. 点「前往下载」→ 浏览器打开 release 页。
11. 点「更新」→ 进度条走到 100% → 拉起系统安装器（首次会先引导授「安装未知应用」）。

**失败的样子：**

- 冷启动时药丸闪一下「检查中…」→ `Checking.manual` 那一位被丢了（自动检查又在改变界面）。
- 冷启动没弹层、`ReqCount` 里也看不到 `update` → 自动检查没跑（开关是关的？
  `LaunchedEffect` 被挪进了页面级作用域？还「今日不再提醒」正生效？）。
- 查到新版却不弹 → `isNewerVersion` 的方向又写反了，或 `snooze` / `skippedVersion` 卡住。
- 弹层正文里出现 `## 0.1.0 — 2026-09-21` → `releaseNotesBlocks` 的掐头没生效
  （版本号没传对？首块不是标题？）。
- 下载完提示「校验不通过」→ 装机的是调试包（**预期**），或者真的下到了别人的包。
- 下载下来的文件是 0 字节 / 一片空白 → `followRedirects` 被改成了 `false`。
- 更新说明里的链接点不动 → `MarkdownBody` 的 `LinkAnnotation` 被换成了老的
  `pushStringAnnotation`（那个要配已废弃的 `ClickableText`）。
