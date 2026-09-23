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
| `data/update/UpdateDownloader.kt` | **下载本体**（`appScope` 上的容器级真源），见下面的修订一节 |
| `data/update/UpdateNotifier.kt` | 进度通知 + 「已下载，点此安装」通知 |
| `UpdateCancelReceiver.kt` | 通知栏那枚「取消」的接收端（**根包**，理由见下） |
| `data/net/HttpClients.kt` | 新增 `update()` 工厂 |
| `ui/common/Markdown.kt` | Markdown 解析 + 渲染（**唯一渲染点**） |
| `ui/update/ReleaseNotes.kt` | 更新说明的「掐头」（纯函数） |
| `ui/update/UpdateViewModel.kt` · `UpdateSheet.kt` | 弹层状态机与弹层本身 |
| `ui/settings/SettingsScreen.kt` | 版本药丸变成检查入口（兼「把弹层调回来」）；「关于」组加开关行 |
| `ui/nav/AppNav.kt` | 顶层建 VM、冷启动触发、渲染弹层、`POST_NOTIFICATIONS` 申请 |
| `AndroidManifest.xml` | `REQUEST_INSTALL_PACKAGES` + FileProvider + 一个 `<receiver>` |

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

## 下载这条链：取消 / 弹层 / 通知（2026-09-23 修订）

起因是真机报的三件事：**一旦开始就取消不了、弹层收不起来、进度没有通知栏**。
对外行为只多了「取消」与「通知」，推翻的全是「下载怎么跑」的内部结构。

### ★ 弹层「收不起来」：进度不能住在驱动可见性的 state 里

根因是**进度与弹层可见性挤在同一个 `UpdateUiState` 里**：进度回调无条件写
`_state = Downloading(info, progress)`，而 `dismiss()` 只是把 `_state` 打回 `Idle` ——
用户关掉之后，下一个 64KB 分块（毫秒级）就把它写回来。两条支路：

| 两次写入落点 | 表现 |
|---|---|
| **同一帧** | `UpdateSheet` 没离开组合，而 `sheetState` 已是 `Hidden`、`targetValue` 也是 `Hidden`（M3 那条 `LaunchedEffect` 只在 `targetValue == Hidden` 时才 `show()`）→ **不再弹回，但 Dialog 还在**：满屏遮罩挡住点击 |
| **不同帧** | 离开组合再重进，新 `sheetState` 从 `Hidden` `show()` → **弹层自己弹回来** |

改法：**把进度整个搬出 `UpdateUiState`**（现在只有 `container.updateDownloader` 有它），
`UpdateUiState.Downloading` 换成 `Busy(info, hidden)` —— `dismiss()` 只翻 `hidden`。

⛔ **不要退回去加一个「用户关过了」的布尔标记去兜。** 只要 `_state` 里还有进度，就存在第二个
写者，那个标记迟早被下一次回调抹掉。搬走之后「关掉又被弹回来」在结构上不可能发生。

⛔ **也不要改成 `sheetState.hide()` 再切可见性。** 全 App 12 处 `ModalBottomSheet` 都是
「本地状态驱动 + `onDismissRequest` 硬切」，而 M3 在**手势下滑 / 点遮罩**那两条路上本身就是
「先播收起动画、动画完再回调 `onDismissRequest`」（反编译 `animateToDismiss` /
`settleToDismiss` 确认），再补一次 `hide()` 只会双动画。

### 取消：两级机制，缺一不可

下载搬到了容器级 `UpdateDownloader`、跑在 `appScope` 上（与 Activity 解耦，退出 App 也不断）。
取消就是 `cancel()` 那一个子 Job。`UpdateRepo.download` 里两级，**两级都要**：

| 写法 | 数据在流动时 | 连接卡死时 |
|---|---|---|
| 只 `ensureActive()` | 几十毫秒（一个 64KB 块） | **最坏 30s** —— `HttpClients.update` 的 `readTimeout`，它没有 `callTimeout` |
| 加看门狗掐 socket | 毫秒级 | 毫秒级 |

⚠️ 看门狗只能用「`awaitCancellation()` + `finally { call.cancel() }`」这个写法：
`Job.invokeOnCancellation` **根本不存在**（那是 `CancellableContinuation` 的成员），
`invokeOnCompletion(onCancelling = true)` 是 `@InternalCoroutinesApi`、Kotlin 源码里明写
「Shouldn't be used by anyone」。`launch(start = UNDISPATCHED)` 不能省 —— 默认的 `DEFAULT`
要等派发，取消落在启动之前的话协程体根本不跑，`finally` 也就不会跑。

### ★★ 最贵的坑：收尾必须写在 `ensureActive()` **之前**

```kotlin
} catch (e: Exception) {
    currentCoroutineContext().ensureActive()   // ⛔ 在这里抛走
    target.delete()                            // 这三行永远执行不到
    _state.value = null
    notifier.clearProgress()
}
```

取消会让**阻塞中的** socket 抛 `SocketException: Socket closed`，而那一刻 job 已经取消 ——
于是先抛走的 `ensureActive()` 把收尾整个跳过：job 结束了，界面却永远停在「正在下载」，
**再点取消是对着一个死掉的 job 点**（真机上的现象就是「卡在 0%，取消不了」）。

**顺序是：先收尾，再判断取消。** 同理，`UpdateRepo` 里那个 `IOException` catch 必须罩住
**整个 body** —— 只罩 `call.execute()` 的话，停在读 body 时的取消会以一条裸
`SocketException` 冒到调用方，那边就成了「下载失败：下载中断」。

★ **抓法：JVM 上复现，别在真机上猜**（`UpdateRepoDownloadTest`）。`MockWebServer` 两条
`SocketPolicy` 就够：`throttleBody(1, 5, SECONDS)` 造「卡在 0%」、`NO_RESPONSE` 造
「卡在连接」。第一次跑 `cancelUnblocksAStalledBody` 直接红，失败信息就是那条漏出来的
`SocketException` —— 前后不到一分钟，比在真机上反复点快得多。

### ⚠️ 安装器不能从后台拉（BAL）

`ApkInstaller.install` 是 `startActivity + FLAG_ACTIVITY_NEW_TASK`，而 Android 10+ 从后台起
Activity 会被**静默挡掉**（只打一条 logcat 警告，不抛异常）。所以下载完成时：

- `UpdateDownloader` 只落 `Ready` + 发一条「已下载，点此安装」的通知 —— 那枚
  `PendingIntent.getActivity` 由系统代发，**走通知的豁免**。
- 自动拉起安装器**只在弹层可见且 Activity 处于 RESUMED 时**由 UI 层回调触发
  （`collectAsStateWithLifecycle` 在 STOPPED 时不投递，天然又加一道）；`Ready.id` 做一次性
  判据防重组重放，用户手点的那条不受这道挡。
- `ApkInstaller.installIntent` 抽出来给两边共用（`FLAG_GRANT_READ_URI_PERMISSION` 不能漏）。
- ⚠️ `cancel()` 之后那个 job 已经结束，所以「刚好在下完那一刻取消」也要挡：
  `repo.download` 返回后补一句 `ensureActive()`，**写在 `try` 之内**（写在外面就绕过了收尾）。

### 通知：复用 `download` 渠道，两个 id

- **不新开渠道。** `notificationsAllowed(context)` 与设置页那行「下载进度通知」都以
  `download` 为准，渠道一分为二那行就开始撒谎（它只反映 `download`）。
- **进行中与「已下载」必须两个 id**：前者 `setOngoing(true)`、**用户划不掉** —— 进程被杀后
  不撤就会永久滞留在通知栏。所以 `AppContainer.init` 里**无条件**撤一次（幂等，
  不需要 `bootstrapDownloads` 那种一次性护栏）。
- 通知栏那枚「取消」走 `BroadcastReceiver`。⚠️ 用**字符串 action + `setPackage`** 而不是
  `Intent(context, Receiver::class.java)`：后者会让 `data/` 认识根包里的类（同 `EXTRA_TAB`
  那条「契约声明在产出侧」）。代价是 action 字符串在 `UpdateNotifier` 与 manifest 里各一份，
  **改要一起改**。⚠️ 必须 manifest 声明、不能运行时注册 —— 进程已被回收时用户仍可能点那条
  过期的通知，那时得能把进程拉起来把状态收干净。

### 重开弹层的两个入口，缺一不可

1. **点通知栏那条进度** → `EXTRA_UPDATE_SHEET` → `MainActivity`（读完 `removeExtra`）→
   `container.requestUpdateSheet()`（带单调 id 的 `StateFlow`；**不复用 `tabRequest`**，
   那条的语义是「切到某个 tab」）→ `UpdateViewModel` 消费后 `hidden = false`。
2. **设置页那枚版本药丸** → `onVersionPillClick()`。⚠️ 这条**不是** Nice-to-have：
   通知被拒 / 被静音时它是唯一的兜底，弹层关掉就再没有入口了。顺带 `check()` 里也加了
   Busy 早退 —— 否则 `runCheck` 会无条件写 `Checking` / `Prompt`，把正在下载的弹层内容顶掉。

### 两条并发上的硬约束

- **`Ready` 状态下不许重下**（`start()` 直接返回）：`stagingFile` 的文件名来自 asset name，
  同一个版本就是同一个路径，重下会截断安装器正在读的那个文件。
- 新一次下载开始时只清 `cacheDir/update/` 下**别的**版本残留。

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
- **不要把进度写回 `UpdateUiState`**，也不要加「用户关过了」的布尔标记 —— 见上，
  这两条都会把「弹层收不起来」那个坑重新挖一遍。
- **取消的收尾不要写在 `ensureActive()` 之后**，`UpdateRepo` 那个 `IOException` catch
  也不要缩回只罩 `call.execute()` —— 真机上「卡在 0% 取消不了」就是这么来的。
- **不要在后台 `startActivity` 拉安装器**（BAL 会静默挡掉），也**不要让弹层自己在
  `Ready` 时无条件弹安装器**（那条路要判「可见 + RESUMED」）。
- **不要给更新通知新开渠道**，也不要漏掉冷启动那句撤进行中通知（那条常驻通知用户划不掉）。
- **不要冷启动清空 `cacheDir/update/`** —— 「已下载」通知的 PendingIntent 正指着它。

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
    下载中进度条下面有「取消下载」，通知栏同时出现一条进度通知（带「取消」）。
12. **下载中点遮罩 / 下滑 → 弹层真的收起来，不再自己弹回来**；通知栏进度继续走。
13. 收起来之后：点通知栏那条 → App 回来且弹层重开；点设置页版本药丸（这时显示
    「下载中 45%」）→ 同样重开。
14. 下载中点「取消下载」，或点通知栏那枚「取消」→ **1 秒内停住**，通知消失、弹层收起、
    **不出现「下载失败」提示**，重开弹层也不再是下载态。
15. 拔网让它卡死再点取消 → 同样 1 秒内停住（不是等满 30 秒）。
16. 下载中从最近任务划掉 App → 冷启动后通知栏那条「正在下载」**不在了**。
17. 关掉「下载」通知渠道后重复第 12 步 → 只能靠版本药丸重开（确认兜底通道有效）。
18. 拒绝 `POST_NOTIFICATIONS` → 点「更新」会弹系统权限框；拒绝后下载照跑，只是没有通知。

**失败的样子：**

- 点「更新」之后弹层关不掉（自己弹回来，或留下满屏遮罩点不动）→ 进度又被写回
  `UpdateUiState` 了（`Busy` 之外多了一个写者）。
- 取消之后界面停在进度条不动、再点取消也没反应 → **收尾被写在 `ensureActive()` 之后**
  （job 已经结束，状态却没收）。
- 取消之后弹出一条「下载失败：下载中断」→ 取消被当成失败了（`IOException` catch 没罩住
  读 body 那一段，或者收尾时没判 `isCancelled`）。
- 点取消后要等 ~30 秒才停 → 看门狗没生效（`awaitCancellation()` 那个 `finally` 被删了，
  或 `launch` 的 `UNDISPATCHED` 被去掉）。
- 冷启动后通知栏一直挂着一条划不掉的「正在下载」→ `AppContainer.init` 里那句撤通知没了。
- 后台（App 不在前台）下完之后什么都没发生，也没有「点此安装」通知 → 又想在后台
  `startActivity` 了，或者验签通过后没落 `Ready`。
- 通知栏那条点进去 App 开了但弹层没出来 → `EXTRA_UPDATE_SHEET` 那一跳断了
  （`removeExtra` 没写？`requestUpdateSheet` 的 id 没递增？）。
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
