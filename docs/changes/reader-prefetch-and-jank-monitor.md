# 搜索/阅读「加载期卡顿」的测量与修复：JankMonitor + 上下滚动页预热

这一篇接续 [`reader-perf-regression-and-placeholder.md`](reader-perf-regression-and-placeholder.md)
「还没结案的部分」。那篇留下的要求是：**动手前先要数据**。这篇就是数据 + 数据引出的修复。

## 症状（用户原话）

1. 「搜索界面得到搜索结果后的第一时间不能滑动」
2. 「阅读界面也一样，还是会因为加载而卡顿」
3. 「不能直接用子线程吗，非得全部放在主线程阻塞界面？」

第 3 条是个误解，值得记录：**重活早就不在主线程上**（网络在 OkHttp 线程池、解析随
Retrofit 在后台、图片解码在 Coil 的 IO dispatcher、本地扫描在 `withContext(IO)`）。
主线程上剩下的只有界面本身的活（组合/测量/绘制/输入分发），那是平台约束，搬不走。
解这类问题只能「减量」或「错峰」，换个线程没用。

## 测量手段：为什么造了 JankMonitor

原有的两把尺子都够不着「100~500ms 的偶发卡顿」：

- Choreographer 自带的 `Skipped N frames` 只在掉帧超过 **30 帧（约 500ms）** 才打印；
- `dumpsys gfxinfo <pkg>` 在实测机型（PKG110）上直接报 `Failure while dumping the app`，
  直方图拿不到（多试几次也一样，不是偶发）。

所以加了 `JankMonitor`（`ui/common/JankMonitor.kt`）：Choreographer 逐帧回调里比较
帧间隔，≥67ms（4 帧）且距上一条日志 ≥500ms 才打 `Log.d("JankMonitor", ...)`。
每帧开销是一个减法加一个分支。

### ⚠️ 别踩回去：JankMonitor 必须分前后台

第一版没有前后台判定，app 退后台后 Choreographer 不产帧，回前台第一帧的间隔 =
**整个后台时长**，实测打出过一条 `掉帧 31327ms（≈1957 帧）`。已用
`ActivityLifecycleCallbacks` 计数：全部 activity paused 时停表，resume 时重置上一帧
时间。**看到几千毫秒的记录先查是不是没带这套判定，不要当成掉帧去排查。**

## 实测数据（两轮，`adb logcat -s JankMonitor ReaderLoad Http ReqCount wnacgReader`）

| 时刻 | 掉帧（JankMonitor） | 备注 |
|---|---|---|
| 首页 `act=home` 数据落地 | 166~288ms | 推荐流首帧组合 |
| **搜索结果落地** | **122ms** | 结果网格首帧组合 —— 「第一时间滑不动」的实测值 |
| 详情页预览九宫格落地 | 122ms | |
| 阅读器 `ready` 首帧 | 111ms | |
| **阅读器连续翻页 19 秒（33 页）** | **0 次 ≥67ms** | 帧管线是顺的 |

网络侧（同一份日志）：

- 进书等待 = 页列表网络往返（`ReaderLoad`：`取页共 876ms / 2209ms`，来源 NETWORK）
  —— 这是**等待**（LoadingBox），不是掉帧；
- 快速翻页时页图请求**串行**：下一页等上一页回来才开始（每张 120~300ms，越翻越慢，
  最长 2405ms），供给追不上翻页速度 —— **「翻页因为加载而卡顿」的体感 =
  每页落地时都是「刚加载出来」**，帧并没有掉；
- 首次搜索某结果页的封面图延迟 ~1.3s：进程首次解析新 CDN 域名（DoH 冷启动），
  同域名第二次 ~300ms。属于一次性成本。

## 修复一：上下滚动模式预热后两页

`VerticalReader` 挂 `snapshotFlow { firstVisibleItemIndex }`，对后面 2 页
`imageLoader.enqueue` 与真实显示**等价**的请求。翻页间隔（秒级）足够网络取完，
滚到位时直接命中内存缓存。

### 为什么推翻了「不要手写预加载」

文件头那条 KDoc 否掉的是**没指定尺寸**的预加载（按原图解码，4 张 ~74MB），
不是「预加载」这个动作本身。现在这版是**定长有界**的：只 2 页、按显示尺寸解码
（≈20MB），上面还有 `AppContainer` 内存缓存的上限兜底。左右翻页 / 双页模式不需要
—— `beyondViewportPageCount = 1` 已经在组合层面提前了一页。

### ⚠️ 等价性是命门

Coil 内存缓存按 `(data, size, extras)` 找条目。预热与显示必须走**同一条**
`buildWorkSafeRequest`（从 `workSafeImageModel` 抽出的非组合内核）：同样的磁盘 key、
同样的 workMode extras、**同样的解码尺寸**。尺寸按「屏宽 × 页面宽高比」算，
必须与 `ZoomablePage` 的 `fillMaxWidth + aspectRatio` 在组件里解析出的约束尺寸一致
（缺 `w`/`h` 时两边用同一个回落值 `0.72f`）。**改任何一边的请求构造，另一边必须跟。**

### 顺带

- `page.localFile != null`（离线页）不预热 —— 本地解码瞬时，预热白占一份缓存；
- `WorkMode.NO_IMAGES` 不预热（`buildWorkSafeRequest` 返回 null）；
- 用 `remember(pages, highSpeed, workMode) { mutableSetOf<Int>() }` 记已预热下标，
  挡住 `snapshotFlow` 连续发值造成的重复 enqueue。

## 修复二：JankMonitor 前台判定

见上「别踩回去」节。`App.onCreate` 改为 `JankMonitor.start(this)`（传 Application）。

## 这轮没做 / 被否掉的

- **`imageLoader` 的三个 `*CoroutineContext`** —— 一行没动，理由见
  [`reader-perf-regression-and-placeholder.md`](reader-perf-regression-and-placeholder.md)
  「别踩回去 #1」；
- **封面占位的明灭动画、crossfade** —— 数据里没有「图片到达导致掉帧」的证据
  （翻页 19 秒零掉帧），不动；
- **搜索页 IME 内边距**（键盘收起时逐帧重排整页）—— 与结果首帧组合叠加的那 122ms
  里它占多少没量过，先不动；若改完预热后「第一时间滑不动」仍明显，下一个查它；
- **页列表解析耗时**（`取页共 2209ms` 中网络仅 592ms，其余是 188 页的解析 +
  每页两次 `HttpUrl` 解析，跑在 Default 上）—— 属于进书等待，不影响帧；
  要缩短进书时间再单独处理。

## 验收清单

**通过的样子：**

1. 快速连续翻页（上下滚动模式），每页落地**不再是「刚加载出来」的黑块** ——
   预热页是直接出现的；慢速阅读时感知不到加载。
2. `adb logcat -s Http` 里翻页时的页图请求**不再严格串行**（滚动停止后仍会补拉后两页）。
3. `JankMonitor` 在退后台再回前台后**不会**打出几千毫秒的记录。
4. 内存无异常增长（预热只 +2 页；`dumpsys meminfo` 的 graphics 一档与改前同量级）。

**失败的样子：**

- 翻页等图时间没变 → 预热请求与显示请求不等价（尺寸/extras 对不上，缓存没命中），
  查 `buildWorkSafeRequest` 两边的调用参数；
- OOM / 内存暴涨 → 预热变成了无尺寸解码（有人把 `size` 参数去掉了）；
- 又出现几千毫秒的 JankMonitor 记录 → 前后台判定被人删了；
- 上下翻页变卡但左右翻页不卡 → 预热的 enqueue 在滚动热路径上干了重活
  （它应该只做集合查找 + 构造请求）。
