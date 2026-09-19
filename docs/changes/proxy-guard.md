# 启动代理检测门禁

## 做了什么

启动时看一眼系统有没有开 VPN / 代理，没开就拦一道全屏提醒：**退出应用** 或 **仍然继续**。
设置页「隐私」组里多了一个「代理检测」入口，开关**默认关闭**。

动机是 IP 泄露：没开代理时，浏览和下载都会带着用户的本机出口 IP 直接打到站点和图片 CDN。

## 触发时机：**进程**作用域，不是会话作用域

需求是「只在冷启动拦一次，切后台再回来不重触发」。这恰好等于**进程**的生命周期，
而有两个看着更像的写法都是错的：

| 写法 | 为什么不行 |
|---|---|
| `rememberSaveable` | 它跟着系统保存的 instance state **一起被恢复**。进程被系统回收后用户再回来，标记还在 → **就不提醒了**，而那正是最该提醒的时候 |
| 照抄 `AppLockGate` 的 `ON_STOP`/`ON_START` + `LOCK_AFTER_MS` 重锁 | 那套的语义是「离开超过 1 分钟就重新验证」，和这里「切后台一律不重触发」**正好相反** |

正解是 **Activity 作用域的 ViewModel**（`ProxyGateViewModel`）：活过重组、活过配置变更、
活过切后台，跟进程一起销毁。同 `LockViewModel.unlocked` 的思路。

⚠️ **它刻意不挂任何生命周期钩子。** 看到 `AppLockGate` 里那段 `DisposableEffect` 时不要顺手抄过来。

## 门禁结构：**替换**内容，不是盖在上面

同 `AppLockGate`：未放行时 `content()` 根本不被调用 → `AppNavHost` 不组合 → 没有 ViewModel、
没有请求。`AppNav.kt` 里那个 `workModeAsked` 是**反例**（`app-lock.md` 点名批评过）：
它是盖在已经完整组合、首页已经在发请求的内容上的一层 `AlertDialog`。

### ⚠️ 「还不知道」和「测出来没开」必须分开

有三个状态容易糊在一起：

| 状态 | 处理 | 糊掉的后果 |
|---|---|---|
| DataStore 里那个开关还没读回来 | 渲染空 | 当成「功能没开」放行 → 先亮一帧首页再被盖住（就是 `AppLockState.Unknown` 那个坑）；当成 `Warn` → 在没开这功能的用户面前弹一个他没要过的全屏提醒 |
| 代理检测还没返回 | 渲染空 | 同上 |
| 测出来确实没开代理 | 才画 `ProxyWarningScreen` | — |

所以 `ProxyGate` 里用了一个三值 `GateState`，**别把 `status == null` 和 `shouldWarn` 为真合并成一个分支**。

### 门装在 `AppLockGate` **之内**

`MainActivity`：`AppLockGate { ProxyGate { AppNavHost } }`。顺序是「先用密码进去，再被问代理」——
没解锁的人不该先看到任何关于这个应用在访问什么的提示。

**副作用（可接受，但要知道）**：开了启动密码的用户，`bootstrapDownloads()` 也会等到解锁之后才跑。
这本来就是 app-lock 的要求（它的验收清单里有一条就是「未解锁时 logcat 没有任何请求」）。

## 检测：只能看到两类信号，这是 Android 的限制

| 信号 | 取法 | 覆盖什么 |
|---|---|---|
| VPN 通道 | `TRANSPORT_VPN` | Clash / v2rayNG / Surge 这类**本地 VPN 代理** |
| HTTP 代理 | `LinkProperties.httpProxy.host` | 系统 / WiFi 里手动设的代理 |

**用 iptables 之类在应用外转发、既不建 VPN 也不设 HTTP 代理的工具，应用内部检测不到。**
没有任何 API 能问出「我的流量被谁转发了」。这是设计边界不是漏做 ——
界面文案里明写了这一条（「路由器或别的设备上做的转发，这里检测不到」），
否则用户要么把「未开启」当成「我肯定在裸奔」，要么觉得这功能是坏的。

`ACCESS_NETWORK_STATE` **manifest 里本来就有**（`AndroidManifest.xml:6`），没加新权限。

两个实现细节：

- **遍历 `allNetworks` 而不是只看 `activeNetwork`** —— VPN 刚建立、默认路由还没切过去的那一小段，
  只看 activeNetwork 会漏掉，而那恰好是「开完代理马上启动应用」这个最常见的路径。
  `allNetworks` 在 API 31 起是 deprecated，这里**明知而故犯**并加了 `@Suppress("DEPRECATION")`：
  被 deprecated 的是「枚举网络」这件事，而枚举正是我们要的。
- **`checked = false`（读不到系统状态）按「未开启」处理 → 照常提醒。**
  fail-safe 的方向是「宁可多弹一次」；当成已开启放行的话，安全层会被**静默**绕过，
  那是这个功能唯一不能接受的失败方式。这条在 `ProxyStatusTest` 里钉死了。

## 默认值：**关**（刻意不是安全侧）

`SettingsStore.proxyGuard` 的默认值是 `false`，和 `workMode`（默认 MOSAIC）、
`hideRecents`（默认 `true`）那条「安全侧」规矩**相反**。理由是这是**用户明确选的 opt-in**：
它是「提醒」不是「内容遮盖」，拦下来会挡住整个应用，对不用代理的人是纯粹的打扰。
**后来者不要顺手改成安全侧** —— 那会让升级上来的用户全部被一个他们没要求过的全屏提醒挡住。

## 按钮主次：**「仍然继续」是高亮那个**

没有把「退出」做成主按钮，理由是：用户是**自己**打开这个功能的，而且大多数冷启动时
他确实就是想用这个应用。每个冷启动都高亮一次「退出」，只会把人训练成闭着眼点它 ——
那时这道门就退化成一个每次都要多点一下的仪式。提醒的意义在于**让他看见**，
不在于替代他做决定。

返回键用 `BackHandler` 显式接到 `onExit`。**不能**让它落回默认行为 ——
那样在部分机型上会变成「关掉提醒直接进应用」，恰好绕过这道门唯一的作用。

## `bootstrapDownloads()` 从 `App.onCreate` 挪到了门禁之后

`App.kt` 原来在 `onCreate` 里调它，把排队中的下载交给 WorkManager。现在**放行之后**才调。

- **挡得住的**：应用自己那个「把 `QUEUED` 交给 WorkManager」的动作。
- **挡不住的**：WorkManager **自己持久化库里**上一会话残留的任务 —— 进程一起来它就会按
  `NetworkType.CONNECTED` 重跑，跟 UI 门禁完全无关。这是「不要挡住 WorkManager」这个选择的
  直接结果，**不是漏做**。要根治得 `cancelAllWork()`，代价是会真的中断正在跑的下载。
- 附带：`requeueUnfinished()`（`RUNNING` → `QUEUED`）也跟着延后。对**只为跑后台任务**
  而启动的进程（UI 从不出现），它不再执行 —— 这一点反而更对，那种路径本来就不该去动
  正在跑的下载行。

⚠️ `AppContainer.bootstrapDownloads()` 因此加了一个 `AtomicBoolean` 一次性护栏：
调用点从 `Application.onCreate` 挪到了组合层，配置变更会让它重跑。没有护栏的话
`requeueUnfinished` 会在用户正用着的时候把**正在下载**的行打回 `QUEUED`，
而 `DownloadScheduler.MAX_CONCURRENT` 那个并发位是按 DB 状态算的，会被算乱。

## 别踩回去

1. **不要用 `rememberSaveable` 存「已确认」**，也不要在 `ProxyGate` 里加
   `ON_STOP`/`ON_START` 重锁 —— 两者都会破坏「只在冷启动拦一次」。
2. **不要把「配置没读回来 / 检测没回来」当成放行**，也不要当成 `Warn`。三态要分开。
3. **不要照抄 `WorkModeDialog` 那种叠加式写法**，理由见 `app-lock.md`。
4. **不要把 `proxyGuard` 的默认值改成 `true`**，理由见上。
5. `detectProxy` **不要在组合期或主线程直接调** —— 它走 binder。调用方负责 `Dispatchers.IO`。
6. 设置页那一行必须在**「隐私」组**里、图标**必填**（`settings-row-icons.md` 定的规矩，
   漏配是编译错误），就地生效的开关必须待在二级页（主页只放入口）。

## 验收清单

**通过的样子**

- **不开代理** → 冷启动 → 全屏提醒，两个按钮。点外部、按返回键都**关不掉**（返回键 = 退出应用）。
- 点「仍然继续」→ 进首页；**切后台再回来 → 不再提醒**；**杀进程重开 → 又提醒**。
- 点「退出应用」→ 直接退出，且 `adb logcat -s Http` 里**一条请求都没有**。
- **开代理**（Clash 之类建 VPN）→ 冷启动 → 不提醒，直接进。
- 设置 → 隐私 → 代理检测：开关默认**关**；关着的时候冷启动**不提醒**（回归项）。
- 打开开关 → 状态区 VPN / HTTP 代理两行显示真实状态；关掉 VPN 点「重新检测」→ 跟着变。
- 开了启动密码时：**先用密码进去，才轮到代理提醒**（顺序不能反）。

**失败的样子**

| 现象 | 大概是什么 |
|---|---|
| 第一帧闪一下首页再出提醒 | 把「配置还没读回来」当成放行了 —— 三态没分开 |
| 没打开这个功能的用户也被提醒 | 同上，或者 `proxyGuard` 默认值被改成了 `true` |
| 切后台回来又提醒 | 用了 `rememberSaveable`，或者抄了 `AppLockGate` 的重锁 |
| 提醒界面停留时 logcat 里有请求 | 门禁写成了叠加式；或者 `bootstrapDownloads` 又被挪回 `App.onCreate` |
| 开着 Clash 却提示「没有检测到代理」 | 那个代理没建 VPN 通道（纯 WiFi 代理或应用外转发），是真检测不到 —— 看状态区里哪一行是「未开启」 |
| 点「继续」之后下载队列没动 | `ProxyGate` 里那句 `bootstrapDownloads()` 没跑到，或者被 `AtomicBoolean` 挡了（它进程内只放行一次） |
