# 下载进度通知：只发通知，不做前台服务

> 2026-09-23。下载从「退到后台就看不见」变成通知栏里有一条常驻进度。
> 用户需求原话：「在通知栏看见正在下载的进度，以及还有多少待下载」。

## 一、范围：只有通知，没有前台服务，也没有保活

本次**明确不做**前台服务。用户点单选的是「只发通知」，理由记在这里，别下次当成漏做：

1. **发通知本身不需要 FGS。** API 33+ 只需要 `POST_NOTIFICATIONS` 运行时权限，拿到之后
   后台进程照常 `notify()`。FGS 解决的是「保住进程 / 让系统允许它一直跑」，
   和「能不能发通知」是两件事。
2. **「进程被杀之后续传」这件事 WorkManager 已经管了。** `CoroutineWorker` 被停掉之后
   由 WorkManager 重新调度，`requeueUnfinished` + 页粒度 `scan()` 续传。
3. **唯一真实缺口**是进程死掉那一刻通知会停更 —— 但那段时间下载本来也没在跑，
   停更是**诚实的**。WorkManager 把进程拉起来继续下时 `Application.onCreate` 会重跑，
   观察器跟着重建，通知自己就接上了。

⚠️ **通知不是保活手段。** 别把「加了通知」读成「下载更稳了」——长下载被 JobScheduler
的 ~10 分钟上限掐断的现有行为一点没变，被掐断时状态回 `PAUSED`，通知跟着撤掉。

`docs/changes/download-location-saf.md` §已知限制里那份「要加 FGS 得付什么代价」的清单
（两条 FGS 权限、给 work-runtime 的 `SystemForegroundService` 合并 `foregroundServiceType`、
API 35+ 的 6h/24h 上限）**仍然有效**，本次只是没走那条路。

## 二、观察器挂在 `AppContainer`，不挂 Compose 层

`data/download/DownloadNotifier` 由 `AppContainer` 构造、在 `init{}` 里
`start(appScope)`。

**理由**：WorkManager 会在**没有 Activity** 的情况下把进程拉起来续传（用户从没打开过 App、
或进程被杀后系统重调度），那时 `AppNavHost` 根本不存在。挂在组合层上的话，
「后台续传」这一段永远不会有通知 —— 而那恰恰是通知最该出现的时候。

用 `appScope`（IO + `SupervisorJob`）而不是 `scope`：`notify` 是 binder 调用，
而且这条观察的语义正是「不随任何页面 / VM 一起死」。

## 三、`observeActive()` 的谓词里为什么带着 `QUEUED`

这是整件事里最容易被后人「优化」掉的一处：

```sql
SELECT ... FROM downloads WHERE status IN ('RUNNING', 'QUEUED')
ORDER BY CASE status WHEN 'RUNNING' THEN 0 ELSE 1 END, updatedAt DESC, aid DESC
LIMIT 1
```

一本下完（`markDone` → `DONE`）到下一本被 `pump` 拉起之间，`RUNNING` 会短暂为空。
**只认 `RUNNING` 的话，每次交接通知栏都会「撤掉再发一条」**，系统的收起 / 展开动画
跟着重放一遍。带上 `QUEUED` 之后，交接表现成「换了个标题」—— 一次系统动画都不参与。

`debounce { if (it == null) IDLE_GRACE_MS else 0L }`（1.5s）只是**兜底**，处理
「用户暂停」「队列排空」这类本来就该撤掉、但也不该一闪而过的时刻。**它不是主要机制** ——
主要机制是上面那个谓词，改谓词之前先读懂这一段。

⚠️ 那个 `0L` **不能写成 `0`**：这个 `debounce` 重载被 `@OverloadResolutionByLambdaReturnType`
标过、有 `Long` 与 `Duration` 两个 lambda 版本，`Int` 两个都不匹配，编译不过。
（`0L` 在 `debounceInternal` 里是「当场 emit」那条分支，不排队。）

## 四、为什么小图标要单独派生一份

`mipmap-xxxhdpi/ic_launcher_monochrome.png` 直接用**太小**：实测画布 432²、
不透明内容的包围盒 175×213，**只占画布 49%**。系统把 `smallIcon` 按 **24dp** 画，
猫只有约 11.8dp 高，挖空的五官各约 1.5dp —— 状态栏里就是一团糊。

所以 `artwork/build_icons.py` 里把 monochrome 那段重构成「先算 `glyph`，再派生两份」：
启动器那份照旧（108 画布 / 主体 56），新增
`drawable-xxxhdpi/ic_stat_download.png`（24 画布 / 主体 22，96px = 24dp @xxxhdpi），
内容占比 49% → **88%**。素材仍然是同一份剪影，没有第二个真源。

`place_on_canvas()` 为此加了 `canvas_units` / `canvas_px` 两个**带默认值**的参数，
两个已有调用点一字未动。

## 五、两条不设的东西

- **不设 `largeIcon`。** 设了就是把封面原图亮到通知栏和锁屏上，**绕开工作场合模式**。
  ⚠️ `WorkSafeGuardTest` **扫不到这条路径** —— 它只认 `AsyncImage` / `maskedTitle` /
  `freeTextSuppressed` / `diskCacheKey` 四条，而通知走的是页面数据本身。
  `DownloadNotifier` 里连 Coil 都不 import，这道门禁只能靠 KDoc + 验收清单守。
- **不设 `setColor`。** 它只染小图标与应用名，收益极小；要拿主题的 primary 得走一次
  MaterialKolor 的种子色派生，而 `post()` 是每下一页调一次，不缓存就是每页重算一遍。

## 六、别踩回去

1. **`maskedTitle` 必须留在 `post()` 里那一行。** 通知栏与锁屏都会原样亮出标题，
   而标题本身就是最露骨的部分。⚠️ `WorkSafeGuardTest` 覆盖到这个文件**是巧合** ——
   它按 `contains("Text(")` 过滤，`setContentText(` 正好含这个子串。哪天通知换了 API，
   这条规则就**静默失效**，测试绿不等于做对了。
2. **`data/` 不 import `ui/`。** 标题脱敏是当成必填函数从 `AppContainer` 构造参数
   注进去的（`App.kt` 传 `::maskedTitle`），同 `DownloadRepo(copyFromImageCache = …)`
   的接法。直接 `import com.nekotoon.app.ui.common.maskedTitle` 会破掉
   「`ui → data` 是唯一允许方向」这条边。
3. **`notificationsAllowed()` 要判三样**：权限、`areNotificationsEnabled()`、
   **渠道 importance**。用户在系统设置里可以**只关掉 `download` 这一条渠道**，
   那时前两样都还是好的，而通知栏里什么都没有。只看权限的话我们会一直以为发得出去。
4. **渠道 id 与 importance 一建定死。** `createNotificationChannel` 之后再改 importance
   是静默无效的（系统会忽略），要改只能换 id —— 那会丢掉用户在系统设置里对这条渠道
   调过的一切。
5. **`requestTab` 必须在 `MainActivity.onCreate` 的 `setContent` 之前调。**
   `rememberPagerState` 的 `initialPage` 只在首次组合求值，晚一步就退化成
   「先落默认那一页再滑过去」—— 功能没错，但那段多余滑动**只在冷启动那一次**出现，
   热机测试根本看不到。
6. **`acceptTabRequest` 读完要 `removeExtra`。** 进程被系统回收后重建时 `onCreate`
   拿到的是**同一个 Intent 对象**，extra 还在 —— 不删的话每次重建都再跳一次 tab，
   把 pager 自己 saver 恢复出来的位置盖掉。症状是「从后台回来总是跳回下载页」。
7. **权限的申请顺序：下载先跑、权限后问。** 反过来写的话，「拒绝一次通知权限」会被
   读成「点开始没反应」—— 而通知本来就是附加物。
8. **不持久化「问过了」标记。** 未授予时无条件 `launch()`：「从没问过」（系统弹框）
   与「已被永久拒绝」（系统不弹、回调立刻以 `false` 返回）用同一段代码覆盖。
   同 `reader-page-export.md` 记的那条。
9. **观察协程要自带 `while(true)` + `try/catch`。** `appScope` 是 `SupervisorJob`，
   抛出去只会让**这一条**协程静默死掉，表现是「下载在跑，通知再也不出来了」。
   （Room 的枚举列在降级安装时会抛 `valueOf` 异常，`DownloadStatus` 的 KDoc 记过。）
10. **`observeActive` / `observeQueueCount` 都要 `distinctUntilChanged()`**，
    与 `observeDoneIds` 同一条理由：`downloads` 表任何一次写入都会让查询重跑，
    而多数时候投影值一个字都没变。不挡掉的话进度每 +1 页会重发两次通知。
11. **别拿 `observeQueue()` 代替 `observeActive()`。** 那条拖着 `albums` 的 LEFT JOIN
    和整行实体，而通知这条查询在下载过程中**每下一页被叫醒一次**（495 页 = 495 次）。

## 七、验收清单

**通知本身**

1. 下载页点「开始」→ 授通知权限。**通过**：通知栏出一条，标题是本作名、正文
   「正在下载 X/Y 页」、有进度条，无声音、不弹横幅。**失败**：没出现 —— 先查系统里
   本应用的通知开关、以及「下载」这条渠道的 importance。
2. 停在下载页看着它下。**通过**：进度前进，通知**不闪烁**。
   **失败**：每下一页闪一次 → 某个 `distinctUntilChanged` 漏了。
3. 切到别的 App / 锁屏。**通过**：继续更新。
4. **交接那一刻**（一本下完、下一本起来）。**通过**：直接换成下一本的名字，全程不消失。
   **失败**：消失再出现 → `observeActive` 的谓词里漏了 `QUEUED`。
5. 最后一本下完 / 点「全部暂停」。**通过**：约 1.5s 后通知消失。
   **失败**：一直挂着 —— 查 logcat 的 `DownloadNotifier` tag，观察协程可能死了。

**权限**

6. `adb shell pm revoke com.nekotoon.app android.permission.POST_NOTIFICATIONS`
   后点「开始下载」。**通过**：**下载立刻开始**（列表里那行变了），同时弹出权限框。
   **失败**：下载没开始 → 顺序写反了。
7. 权限框上选「拒绝」。**通过**：下载照跑，提示条说「没有通知权限，下载进度不会显示在通知栏」。
8. 系统设置里**只关掉「下载」这条渠道**（别动总开关）再下一次。**通过**：通知栏没东西，
   App 不崩不卡。**失败**：每页都在建 Builder 白烧 CPU —— `notificationsAllowed` 少判了渠道。
9. 设置 → 存储 → 「下载进度通知」那一行（副标题「在通知栏显示下载进度」）。
   **通过**：正常时显示「已开启」，点进系统通知设置；
   关掉再回来，`valueText` 当场变「未开启」（`ON_RESUME` 重算生效）。
10. API 26–32 的机器。**通过**：一次权限框都不弹，通知正常出。

**点通知跳转**

11. **冷启动**：先下起来 → 用「最近任务划掉」清掉 App（⚠️ **不要用 `am force-stop`**，
    那会连通知一起清）→ 从通知栏点通知。**通过**：直接落在**下载** tab，
    **没有**从首页滑过去的动画。**失败**：先闪首页再滑过去 → `requestTab` 写晚了。
12. **热启动 + 停在详情页**：进某本详情页 → 回桌面 → 点通知。**通过**：落在下载 tab，
    详情页已弹掉。**失败**：切了 tab 但详情页还压着 → `popBackStack` 漏了。
13. 同上，停在**阅读器**里。**通过**：落在下载 tab。
14. **冷启动 + 启动密码开着**：清进程 → 点通知。**通过**：先出锁屏，解锁后落在下载 tab。
    **失败**：解锁后落在首页。
15. 连点两次通知。**通过**：两次都落下载 tab（`TabRequest.id` 递增生效）。

**工作场合模式（最重要）**

16. 设置 → 工作场合模式 = **马赛克**，开一个下载。**通过**：通知标题是「作品 #xxx」，
    **锁屏上也没有真名**，通知栏**没有封面缩略图**。
    **失败**：出现真名（漏了 `maskedTitle`）或出现封面（误加了 `setLargeIcon`）。
17. 上面那条的状态下切成 **OFF**。**通过**：标题当场变真名（这是要的行为）。切回去又变回来。

**边界**

18. 下载途中开飞行模式。**通过**：宽限期后通知消失，恢复网络后退避重试时自己回来。
19. 下载中把 App 从最近任务划掉（进程被杀）。**通过**：通知卡在通知栏（`ongoing`，
    用户划不掉），但从通知点进 App 或 WorkManager 拉起进程后会重算并撤掉。
    ⚠️ 这一条**必须真机验** —— 它是本次唯一「可能难看」的地方。
20. 装回旧版本 APK（降级）再开下载。**通过**：不崩，通知正常。
