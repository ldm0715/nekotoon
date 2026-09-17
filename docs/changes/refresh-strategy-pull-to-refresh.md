# 刷新策略：下拉刷新代替自动重拉

> ⚠️ **本文第二节已被 [line-selection-model](line-selection-model.md) 取代。**
> 那一节的「按时间封顶自动探测」（`autoProbeIfStale` + `linesProbedAt`）被整套删掉了 ——
> 现在是**根本没有自动探测**。第一、三、四节（下拉刷新、`code=429` 的查证）仍然有效。

> 起因：作者反馈「每次从后台回到应用都会触发刷新」。
> 这一轮把「什么时候该重新拉数据」定清楚。

## 一、查证结论：resume 时代码并没有重新拉数据

测法：应用在前台 → `adb logcat -c` 清日志 → HOME 键切后台 → 40 秒后叫回前台 → 抓该进程全部日志。

- 进程**没有被杀**（PID 前后一致：16799）
- 日志里**没有任何 HTTP 请求**，只有 `ViewRootImpl` / `BLASTBufferQueue` 这些窗口重绘

另外全项目搜了一遍：**没有任何生命周期驱动的加载**（`LifecycleEventObserver`
只有 `ReaderScreen` 用来在离开时落盘进度）。所有 ViewModel 的取数都只在 `init` 里发生一次。

所以「回到前台重新拉」在代码层面不成立。真正会遇到的是**进程被杀后的冷启动** ——
那必然要重拉，无法避免。

## 二、但确实找到一处「每次进都重新拉」★

`SettingsViewModel.init` 里是**无条件**的：

```kotlin
container.lineManager.bootstrapIfNeeded()
container.lineManager.refresh()   // ← 这个是探测全部线路
```

`LineManager.refresh()` 会**把已知线路全部探一遍**（实测 7 条），再加一轮 `app_config` 拉取、
以及对新发现线路的第二轮探测 —— **一次进设置页约 8~10 个请求**。
而线路不会因为你切了个 tab 就变慢。

### ⚠️ 第一版修复留了个「自己把自己锁死」的洞

第一版改成按 `knownLines` 是否为空判断「测过没有」：

```kotlin
if (container.lineManager.neverProbed()) container.lineManager.refresh()
```

**但 `knownLines` 只在 `refresh()` 成功时才写入。** 于是：

```
出口 IP 被限速
  → 探测全部失败
  → knownLines 仍为空
  → 下次进设置页判定「没测过」，再探一遍
  → 继续被限速 …… 永远出不来
```

作者一眼看出来了：「如果逻辑有问题，那么这辈子都解不开，因为每次进去都会刷新一次」。
判断是对的 —— 用**成功与否**当是否重试的判据，在持续失败的环境里必然变成无限重试。

现在改成记**上次尝试的时刻**（`SettingsStore.linesProbedAt`），**无论成败都写**：

```kotlin
suspend fun autoProbeIfStale() {
    val lastAt = settings.linesProbedAt.first()
    if (now - lastAt < AUTO_PROBE_INTERVAL_MS) return
    settings.setLinesProbedAt(now)   // 先记时刻再探测，中途被杀也算「试过」
    refresh()
}
```

间隔 6 小时。**最坏情况是每 6 小时一次，不可能自锁。**
顶栏的 ↻ 不受这个间隔限制 —— 那是用户显式要求的重测。

### 顺带查了另一条可能的放大器：`withLine`

请求失败时 `withLine` 会**依次重试所有线路**，那会一个失败放大成 N 个请求。
但对限速**不受影响**：`ApiException` 是**故意不继承 `IOException`** 的
（见它的 KDoc —— 业务错误换线路没用，不该触发切换），
而 `withLine` 只 `catch (e: IOException)`。所以 `code=429` 会直接抛穿，不会 fan-out。
HTTP 层的 429（Cloudflare 返回 HTML）走 Retrofit 的 `HttpException`，同样不是 `IOException`。

这条是原设计就对的，没动。

## 三、下拉刷新

四个列表页加了 `PullToRefreshBox`：首页「推荐」「分类」「排行」和搜索结果。

### `refreshing` 必须和 `loading` 分开

`AlbumsPageState` / `HomeUiState` 新增 `refreshing` 字段。理由：

- `loading` 包含**首屏加载**和**换条件重载**，那时候转圈的应该是页面中央的 `LoadingBox`
- `refreshing` 只表示**用户自己下拉**，只有它该让顶部指示器转圈

混用的话，一进页面就会顶着一个转圈的下拉头，很怪。

### 下拉刷新不清空现有列表

`AlbumsPager.refresh()` 是「换条件」语义，会清空重来。
新增的 `pullRefresh()` **保留现有内容**，成功后整页替换成第 1 页的结果 ——
下拉的语义是「就地更新」，清空会让人看到内容闪一下变空白。

### ⚠️ 只有列表那一支拉得动

`PullToRefreshBox` 靠 **nested scroll** 收手势，而加载中 / 空 / 错误三态是静态 `Box`，
没有滚动来源，拉不动。这三种情况本来就各有出口（加载中会自己结束，
另两种有「重试」按钮）。**别为了让它能拉而给这三态套 `verticalScroll`** ——
它们内部是 `fillMaxSize()`，在无限高约束下会崩。

---

## 四、关于 `code=429`

作者问「是不是 IP 被封了」。查证：

| 测法 | 结果 |
|---|---|
| 从**电脑**直连 `https://api.wnacgapp2.date/?ctl=api&act=home` | `code:0`，7.3KB 完整数据 |
| 换 `okhttp/5.4.0` 这个 App 用的 UA | 同样 `code:0` |
| 换另一条线路 `api.wnapi1.cfd` | 同样 `code:0` |
| 从**手机**（App 内） | 恒 `code:429` |

**结论：不是 IP 封禁。** 接口按自己的设计恒返回 HTTP 200、错误写在 body 的 `code` 里，
`429` 就是**限速**信号，不是拒绝连接。

⚠️ **但上面这个对比不能证明手机那条出口 IP 没被限流**：
手机在 `172.26.233.26/19`，电脑在 `172.22.234.40`，**不在同一网段**，
出口 IP 大概率不同。所以「电脑没事」只说明服务本身活着。

最可能的成因就是本轮调试反复装包 + 重启（每次都拉一遍首页），
外加第二节那个「每次进设置页探测全部线路」的放大器。限速通常会自行解除。

`docs/reader-api.md` 早就写了「遇到 429/403 指数退避，不要重试风暴」——
所以这一轮**不是去加重试，而是把不必要的自动请求删掉**。

---

## 五、验证

- `./gradlew assembleDebug` / `testDebugUnitTest` 通过（48 个单测）
- 真机：设置页进出不再触发线路探测（顶栏 ↻ 仍可手动重测）
- 真机：列表页下拉出现指示器、松手刷新

⚠️ 限速期间首页为空，下拉刷新的实际效果**没能验证**（要等 429 过去）。
