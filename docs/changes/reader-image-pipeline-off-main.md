# 图片管线挪出主线程（「只要下一张图在加载就滑不动」）

> # ⛔ 已被推翻，正文结论全部作废
>
> **2026-09-19：这篇的根因判断是错的，而它的修改本身就是回归的来源。**
> 请读 [`reader-perf-regression-and-placeholder.md`](reader-perf-regression-and-placeholder.md)。
>
> 错在哪：本文声称「拦截器、fetcher、decoder 三段的默认值都是 `Main.immediate`」。
> Coil 3.5.0 `ImageRequest.Defaults` 的原文是
> `interceptorCoroutineContext = EmptyCoroutineContext`、
> `fetcherCoroutineContext = ioCoroutineDispatcher()`、
> `decoderCoroutineContext = ioCoroutineDispatcher()` ——
> **fetcher / decoder 本来就在 IO 上**，那两行是空操作。
>
> 而唯一真正生效的 `interceptorCoroutineContext(Dispatchers.Default)` **恰恰不能动**：
> 默认的 `EmptyCoroutineContext` 继承 `Main.immediate`，是 Coil **刻意**的设计 ——
> 内存缓存查询跑在那一段，只有留在主线程内存命中才能**同一帧同步返回**、
> `AsyncImage` 才不经过 `Loading` 态。挪走之后**每一页滚进视口都要先闪一次 Loading**，
> 叠上 `e199c6a` 放进 Loading 态里的转圈（无限动画）和每秒重组一次子树的计时器，
> 就是用户反馈的「改完反而更糟」。
>
> 顺带证伪：本文说「最容易致命的是拦截器，因为 `ThrottleInterceptor` 里是阻塞的
> `Semaphore.acquire()`」—— `ThrottleInterceptor` 是 **OkHttp 的 application
> interceptor**，经 `Call.enqueue` 跑在 OkHttp 自己的线程池上，
> **从来没有**跑在 Coil 的 interceptor 上下文里。
>
> ⚠️ 下面「别踩回去 #1：不要为了少一个参数把这三个上下文删掉」**已作废** ——
> 前提被证伪，那三行就该删。保留本文只为留下踩坑记录。

## 症状

进阅读器之后**只要下一张图还在加载，就滑不动**；图一出来就顺了。不是"卡一两秒恢复"，
而是**跟着加载走**：一直在加载就一直卡。

## 为什么不是别的原因（都验过）

这条走得比较绕，先把排除掉的记下来，省得下次再走一遍：

| 假设 | 证据 | 结论 |
|---|---|---|
| 占位没给够，列表没得滚 | `ZoomablePage` 按 `aspectRatio(w/h)` 预分配，`w`/`h` 为 0 还有 `0.72f` 兜底 | ❌ 占位是对的 |
| 渲染慢 | 隔离窗口的 `gfxinfo`：中位 **8ms**、90 分位 11ms，掉帧 3.6%（预算 16.67ms） | ❌ 渲染不是瓶颈 |
| 主线程被网络阻塞 | Coil 用 `Call.enqueue`（反编译确认），不是阻塞的 `execute()` | ❌ 网络不在调用线程上 |
| 位图解码卡 | 当时是马赛克档，解出来的是 24px | ❌ |
| 没内容 / 缩放锁 | `zoomed` 初值 false，只由缩放手势写 | ❌ |
| 顶栏/底栏吃触摸 | M3 非点击 `Surface` 确实会挂 `pointerInput`（见 [`reader-chrome-and-zoom.md`](reader-chrome-and-zoom.md)） | ✅ 真实，但只覆盖两条栏的范围，解释不了"一直在卡" |

`gfxinfo` 上唯一异常的是 `Number High input latency` —— 隔离窗口里 **2007 / 2003 帧**，
几乎每帧。也就是说：帧画得很快，但应用**迟迟不处理触摸**。

## 根因：Coil 的三个执行上下文默认全挂在主线程

反编译 3.5.0 的 `ImageLoader$Builder`：

```kotlin
private static final kotlinx.coroutines.MainCoroutineDispatcher build$lambda$0();   // 默认值
public final coil3.ImageLoader$Builder interceptorCoroutineContext(CoroutineContext);
public final coil3.ImageLoader$Builder fetcherCoroutineContext(CoroutineContext);
public final kotlinx.coroutines.CoroutineContext getFetcherCoroutineContext();      // ImageRequest
```

`EngineInterceptor` 里是 `withContext(request.fetcherCoroutineContext) { fetcher.fetch() }` ——
**拦截器、fetcher、decoder 三段各自一个上下文，而三段的默认值都是 `Main.immediate`**。

对普通列表页无所谓（一屏一两张图）。但**阅读器一屏三四张、滚动还带预取，翻页时同时有
若干请求在飞**，于是「只要下一张图在加载，主线程就一直有活干」。其中最容易致命的是
**拦截器**那一段：我们的 `ThrottleInterceptor` 内部是**阻塞的 `Semaphore.acquire()`**。

## 改了什么

`di/AppContainer.kt` 的 `imageLoader`：

```kotlin
.interceptorCoroutineContext(Dispatchers.Default)   // 请求编排 + ThrottleInterceptor
.fetcherCoroutineContext(Dispatchers.IO)            // 网络下载
.decoderCoroutineContext(Dispatchers.Default)       // 位图解码
```

同一批里还顺手修了 `workSafeImageModel`（`ui/common/WorkSafe.kt`）：它在**每次重组**
都会重建一个 `ImageRequest`，而 `ImageHostMapper.cacheKey` 里是两次正则匹配 —— 同样是
"图片相关的主线程开销"，乘上可见项数乘上重组次数。加了 `remember(data, mode, context)`。

> ⚠️ 别把这条写成"不 remember 会让 Coil **反复重发请求**"——**不会**。
> `ImageRequest` 是实现了 `equals`/`hashCode` 的（`javap -p coil3.request.ImageRequest`
> 能看到），Coil 按相等性判断要不要重开。省下来的是主线程的分配与正则，不是网络。

## 为什么这么改是对的

- **三段各管一段，职责别混。** interceptor 管请求编排、fetcher 管网络、decoder 管解码 ——
  分成三个参数不是冗余，是把"哪一段慢"变成可调的。
- **不能只改 fetcher。** 网络本来就快（字节流是流式的），真正压主线程的是**编排**：
  每个请求至少一次主线程 hop，一屏好几个请求同时进来就叠成一串。
- **`Dispatchers.Default` 而不是 `IO` 给 interceptor/decoder**：这两段是 CPU 活
  （正则、缓存 key、解码缩放），`Default` 的并行度按核数走才对；`IO` 是给阻塞等待的。

## 别踩回去

1. **不要为了"少一个参数"把这三个上下文删掉。** 删了就是回到全默认 = 全主线程。
2. **新增任何 Coil 组件（拦截器 / fetcher / decoder）时，先问它跑在哪段上下文上。**
3. **`workSafeImageModel` 上的 `remember` 不要摘**，理由见上（省的是主线程，不是网络）。

## 验收清单

**通过的样子：**

1. 进阅读器，正常滚动 —— **图片一张张往下加载的过程中滚动始终跟手**，不再"图在转就滑不动"。
2. 快速连续翻页（纵向滚 + 左右翻页都试）—— 同样跟手。
3. 已下载完整的作品（离线、零网络）—— 表现一致。
4. 图片仍然正常显示、正常淡入，缓存命中（第二次进同一本明显更快）。

**失败的样子：**

- 又是"图在加载就卡" → 三个上下文被删了，或者有人新加了一条走主线程的图片路径。
- 图片不显示 / 崩溃 → 某个自定义组件假设了自己在 Main 上（本项目目前没有这种）。
- 滚动跟手但图片显示明显变慢 → 上下文挪过头了（比如把 decoder 也丢到单线程上）。
