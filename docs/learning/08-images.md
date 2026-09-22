# 08 · 图片加载

> 加载网络图片看起来简单，但**尺寸**这一件事没做对，内存就会爆。

## 一、为什么不用手写

「下载 → 转成 Bitmap → 显示」自己写会很难：

- 图片解码必须**在后台线程**，否则界面卡
- 列表滚动时同一张图可能被请求多次，需要**去重**
- 列表快速滚动时，**已经划走的请求应该取消**
- 需要缓存（内存 + 磁盘），否则每次滚动都重新下载
- 图片尺寸不固定，要按显示大小**下采样**，否则大图直接 OOM

图片库（Coil / Glide / Picasso）就是把这些都做好了。本项目用 **Coil 3**
（Kotlin 写的，对 Compose 支持最好）。

---

## 二、最简用法

```kotlin
AsyncImage(
    model = "https://example.com/a.jpg",
    contentDescription = null,
    modifier = Modifier.fillMaxSize(),
)
```

`AsyncImage` 内部会自动：

1. 检查内存缓存 → 有就直接用
2. 检查磁盘缓存 → 有就解码
3. 都没有 → 下载 → 解码 → 存缓存 → 显示

`model` 参数接受很多东西：URL 字符串、本地文件、`Uri`、`ImageRequest` 对象。

> `contentDescription` 是**无障碍朗读**用的。纯装饰性的图片传 `null`
> （因为 `AlbumCard` 的文字已经把内容说清楚了，图片再读一遍是噪音）。

---

## 三、★ 请求尺寸 —— 本项目最大的坑

### 先理解：Bitmap 有多占内存

一张图片解码成 Bitmap 后，内存占用是：

```
宽(px) × 高(px) × 每像素字节数
```

ARGB_8888 格式每像素 4 字节。本项目的样本图是 `1813×2560`：

```
1813 × 2560 × 4 = 18,571,520 字节 ≈ 17.7 MB     ← 一张！
```

### 坑在哪

```kotlin
// ❌ 没指定尺寸 —— Coil 只能按【原图尺寸】解码
ImageRequest.Builder(context)
    .data(url)
    .build()
```

**没指定尺寸时，Coil 不知道你要显示多大，只能按原图尺寸解码。**

当时本项目的预加载代码一次加载 4 张 → **4 × 17.7MB ≈ 71MB**。
在内存受限的手机上，这很容易 OOM。

> 那份手写的预加载后来**整套删掉了**：现在左右翻页交给 `HorizontalPager` 的
> `beyondViewportPageCount`，竖排交给 `LazyColumn` 自带的预取，
> 尺寸则交给 `AsyncImage` 从布局约束算。「不要手写预加载」是这一节留下的结论。

雪上加霜的是：这个尺寸和真正显示时的尺寸**不一致**，
Coil 的内存缓存 key 里包含尺寸 —— 所以等真正显示时，**这份缓存还用不上**，纯浪费。

### 正确做法

**用 `AsyncImage`（而不是手动构造 `ImageRequest`）**，它会自动取布局约束作为尺寸：

```kotlin
// ✅ AsyncImage 从布局约束拿到「实际会显示多大」
Surface(modifier = Modifier.fillMaxWidth().aspectRatio(0.72f)) {
    AsyncImage(model = url, modifier = Modifier.fillMaxSize())
}
```

因为外层有 `fillMaxWidth().aspectRatio(...)`，约束是明确的，
Coil 就能算出目标尺寸（比如 1264×1756 而不是 1813×2560），解码时直接下采样。

### 如果确实需要手动指定尺寸

```kotlin
ImageRequest.Builder(context)
    .data(url)
    .size(widthPx, heightPx)     // 明确告诉 Coil 目标尺寸
    .scale(Scale.FIT)            // 保持宽高比缩放到这个尺寸内
    .build()
```

本项目「工作场合模式」的马赛克效果就是用这个实现的：

```kotlin
// 本项目 ui/common/WorkSafe.kt
ImageRequest.Builder(context)
    .data(url)
    .size(24, 24)          // 强制解码到 24px
    .scale(Scale.FIT)
    .build()
// 然后 Compose 把它放大到几百 dp 显示 → 变成马赛克
```

> **这是一个很有用的技巧**：把「马赛克」实现成「解码到极小尺寸」而不是
> 高斯模糊 —— 前者是**真的把信息销毁了**，后者对漫画这种高对比线稿
> 往往还能看出形状和内容。

---

## 四、缓存

### 两层缓存

| | 存什么 | 大小 | 特点 |
|---|---|---|---|
| **内存缓存** | 解码后的 Bitmap | 小（受 RAM 限制） | 快，但 App 一关就没了 |
| **磁盘缓存** | 下载的原始字节 | 大（几百 MB 也行） | 慢一点，但持久 |

理想路径：内存命中（最快）→ 磁盘命中（快，省流量）→ 下载（慢）。

### 配置

```kotlin
// 本项目 di/AppContainer.kt
val imageLoader = ImageLoader.Builder(context)
    .memoryCache {
        MemoryCache.Builder()
            .maxSizePercent(context, 0.25)      // 占可用内存的 25%
            .build()
    }
    .diskCache {
        DiskCache.Builder()
            .directory(cacheDir.resolve("image_cache").absolutePath.toPath())
            .maxSizeBytes(256L * 1024 * 1024)   // 256 MB
            .build()
    }
    .crossfade(true)
    .build()
```

**内存缓存的比例要权衡**：

- 太小 → 滚动时反复重新解码，卡顿
- 太大 → 挤压其他部分内存，可能 OOM

本项目 25% 是个常见值。按前面的计算，一张图显示时约 1264×1756×4 ≈ 8.9MB，
25% 的中端机堆（约 512MB）= 128MB → 能缓存十几页，够用。

### 让 Coil 用你自己的 OkHttpClient

Coil 默认自己建一个 `OkHttpClient`。但本项目需要**复用网络层**（自定义 DNS、限速）：

```kotlin
ImageLoader.Builder(context)
    .components {
        add(OkHttpNetworkFetcherFactory(callFactory = { imageClient }))
    }
    .build()
```

**`callFactory` 传的是 `() -> Call.Factory`（一个 lambda）而不是直接传 client** ——
这样可以延迟创建，也方便替换。

### 注册成全局单例

```kotlin
class App : Application(), SingletonImageLoader.Factory {
    override fun newImageLoader(context: PlatformContext): ImageLoader = container.imageLoader
}
```

这样**所有 `AsyncImage` 都自动用这个配置**，不用每处都传 imageLoader。

---

## 五、缓存标识：`cacheKey` 为什么必须去掉域名和签名

同一张图换域名后 URL 不同，`verify` 签名还会轮换：

```
https://img5.qy0.ru/data/3849/90/001.webp?verify=1789603200-uFsujBVZ…
https://img1.wnimg1.cfd/data/3849/90/001.webp?verify=1789624800-Wg1ylDk8…
```

Coil **默认拿整个 URL 当缓存 key**，所以这两个会被当成不同的图，各存一份。
后果比「多占一点磁盘」严重得多：

- **用户换图片域名**（设置页切换）→ 缓存全部 miss
- **`verify` 轮换**（6 小时 UTC 网格，一天 4 次）→ 缓存全部作废

也就是说，用完整 URL 当 key 等于**周期性地把整个图片磁盘缓存清空一次**，
重读同一本书要整本重下。

### 解法：照官方的 `imgCacheKey`

官方 APK 里图片的「身份」是 `(子域名, 路径)` —— 域名和 query 都用
`reDeriveImg()` 重新推导，那个函数和 `imgCacheKey()` 用的是**同一个正则**。
本项目在 `ImageHostMapper.cacheKey()` 里做了等价实现：

```
https://img5.qy0.ru/data/3849/90/001.webp?verify=…    ┐
https://img1.wnimg1.cfd/data/3849/90/001.webp?verify=… ├→ img/data/3849/90/001.webp
//img5.wnacg.download/data/3849/90/001.webp?verify=…   ┘
```

同一张图换域名、换签名都是**同一条缓存**。它是安全的，因为换域名换的是同一份字节
（实测 `img1.wnimg1.cfd` 与 `img5.qy0.ru` 字节数一致），而签名只在 query 里。

### ⚠️ 只设 `diskCacheKey`，不要设 `memoryCacheKey`

两者都挂在 `WorkSafe.kt` 的 `workSafeImageModel()` 里，但它只设磁盘 key：

| | 存什么 | key 里能不能去掉尺寸 |
|---|---|---|
| 磁盘缓存 | **原始编码字节** | 能 —— 同一份字节与解码尺寸无关 |
| 内存缓存 | **按尺寸解码后的位图** | **不能** |

马赛克档把长边压到 24px、正常档按显示尺寸解码，**同一张图两种解码尺寸**。
一旦指定了 `memoryCacheKey`，两者共用一条内存条目 ——
结果是把 24px 的马赛克位图当成正常图放大渲染（或反过来，马赛克失效）。

`WorkSafeGuardTest` 里有一条源码扫描测试同时钉住这两点：
必须设 `diskCacheKey`，且不许出现 `memoryCacheKey`。

---

## 六、★ 列表里的图片为什么是懒的

```kotlin
LazyColumn {
    items(pages, key = { it.index }) { page ->
        // 阅读器并不直接写 AsyncImage —— 这一层在 ui/common/ReaderPageImage.kt 里
        // （它负责失败退避重试、等待提示、本地文件优先）
        ReaderPageImage(page = page, highSpeed = highSpeed, ...)
    }
}
```

**关键在 `LazyColumn`，不在 Coil。**

`LazyColumn` 只**组合**可见项（以及预取的一两项），所以只有那些项的 `AsyncImage`
会被创建、才会发请求。划出屏幕的项离开组合，Coil 会取消它的请求（如果还在跑）。

### 那为什么需要「预加载」？

因为等用户滑到那一页**才开始下载**，会看到空白等待。

**Compose 已经内置了预取**：`LazyColumn` 滚动时会在**空闲帧提前组合下一项**，
那一项的 `AsyncImage` 于是提前发起请求。

**本项目一开始手写了预加载，反而是错的**（见第三节的坑）。删掉之后改用了两个手段：

```kotlin
// 1. 竖向：LazyColumn 内置预取，什么都不用做

// 2. 横向：HorizontalPager 显式指定
HorizontalPager(
    state = pagerState,
    beyondViewportPageCount = 1,   // 左右各提前组合 1 页
) { ... }
```

**为什么这样更好**：预取走的是**和可见项完全相同的请求路径**，
所以尺寸必定一致、缓存必定命中。手写的预加载很容易在尺寸上对不齐。

---

## 七、图片 URL 的处理

API 返回的图片 URL 不能直接用，本项目有一层转换：

```kotlin
// 1. 换成**全局图片域名**（原始域名 DNS 里不存在）—— 只在拉页图列表时做一次
val mapped = ImageHostMapper.map(rawUrl, imgDomain)

// 2. 根据模式选原图或低画质版
fun urlFor(highSpeed: Boolean): String =
    if (highSpeed && !lowQualityUrl.isNullOrBlank()) lowQualityUrl else url
```

然后在 Compose 里：

**本地文件优先**用 `dataFor()`，别直接用 `urlFor()` —— 后者只返回远程 URL，
离线时会让已经下好的页**白白发一次网络请求**：

```kotlin
AsyncImage(model = workSafeImageModel(page.dataFor(highSpeed)), ...)
```

`workSafeImageModel` 会根据「工作场合模式」决定：

- 正常 → 返回一个按**布局约束**定尺寸的 `ImageRequest`（不手动 `.size()`）
- 马赛克 → 返回一个解码到 24px 的 `ImageRequest`
- 不出图 → 返回 `null`（**不发任何请求**），显示页码占位

⚠️ **正常档也是 `ImageRequest`，不是直接返回 URL 字符串。**
磁盘缓存 key 必须由我们指定（见第五节），而挂 key 需要先有一个
`ImageRequest.Builder` —— 返回裸字符串就没有地方挂了。
代价是调用方拿到的永远是对象；好处是三种模式走同一条构造路径。

> 把「URL 该怎么给 Coil」封装成一个函数，比在每个调用处写 if-else 清楚得多。

---

## 八、常见问题排查

| 现象 | 可能原因 |
|---|---|
| 图不显示，但没报错 | `model` 是 `null`；或 URL 不可达（看 logcat 有没有请求） |
| 图显示但很模糊 | 请求尺寸太小，或原图本身就小 |
| 滚动卡顿 | 内存缓存太小；或请求尺寸太大导致解码慢 |
| OOM | **请求尺寸没指定**，按原图解码了；或内存缓存比例太大 |
| 流量消耗大 | 没用低画质版本；或磁盘缓存太小导致反复下载 |
| 图重复下载 | 缓存 key 不稳定（比如 URL 里有时间戳 / 签名） |

**排查手段**：给图片用的 OkHttpClient 挂上日志拦截器。
本项目一开始**漏挂了**，导致没法确认图片请求是否发出。

```bash
adb logcat -s Http:V     # 会打出每个图片请求的 URL 与响应码
```

### ★★ logcat 里一条请求都没有？先看这两个误区

**误区一：工作场合模式是「不出图」。**

```kotlin
fun workSafeImageModel(data: Any?): Any? {
    if (data == null) return null
    if (mode == WorkMode.NO_IMAGES) return null    // ← Coil 收到 null，压根不发请求
    ...
}
```

这个档位下 logcat **本来就是空的**，看起来像「加载失败」，其实是「没请求」。
排查前先确认显示级别是「正常」或「马赛克」（马赛克仍然会发请求）。

**误区二：用 `curl` 判断图片能不能下 —— 会误判。**

调试下载功能时踩过：用 `curl`（PC 和手机上的 `/system/bin/curl` 都试过）请求图片 URL，
**拿到的是 Cloudflare 的 403 拦截页**，而同一时刻 API 域名返回 200 ——
一度让人以为「域名替换失效了」。

实际上 **403 是 Cloudflare 拦脚本流量**（UA / TLS 指纹特征），跟 App 的请求路径无关。
换成 OkHttp 请求就一路 200，整本 67 页都下下来了。

> **结论：验证「图片能不能加载」要用真实路径（`logcat -s Http:V`），不要用 `curl` 代理判断。**
> CDN / WAF 对命令行工具和真实 App 的待遇经常不一样。

---

## 九、`model` 不一定是 URL

`AsyncImage(model = ...)` 的 `model` 参数类型是 `Any?`，Coil 会按类型找对应的
`Fetcher`。常见能直接传的：

| 类型 | 说明 |
|---|---|
| `String` | URL |
| `Uri` / `File` | 本地文件 |
| `Drawable` / `Bitmap` | 已经在内存里的 |
| `ImageRequest` | 需要指定尺寸、占位、变换时 |
| `Int` | 资源 ID（`R.drawable.xxx`） |

本项目**离线阅读**用的就是这条：下载好的页图是本地 `File`，直接喂给 Coil 即可，
不需要任何网络。

```kotlin
data class ReaderPage(
    val url: String,
    val localFile: File? = null,
) {
    /** 本地优先 —— 离线时一个请求都不发 */
    fun dataFor(highSpeed: Boolean): Any = localFile ?: urlFor(highSpeed)
}
```

⚠️ 注意配套的两件事：

1. **本地文件不要重试** —— 文件不在就是不在，重试毫无意义。`ReaderPageImage`
   对 `localFile != null` 的页只给一次机会。
2. `workSafeImageModel` 的参数是 `Any?`（不是 `String?`），才能同时接受 URL 和 `File`。
   它内部用 `if (data is String)` 区分两者 —— **只有远程 URL 才设 `diskCacheKey`**，
   本地 `File` 不设：本地文件没有域名/签名问题，而拼出来的 key 反而可能和远程那条撞上。

---

## 十、动图（GIF / 动态 WebP）

**Coil 3 默认不带动图解码能力**，要单独引 `io.coil-kt.coil3:coil-gif`（版本跟 `coil` 一致）。
引了之后 ImageLoader 会按**文件头**自动识别，不需要看扩展名 —— 这也是本项目敢把下载的页文件
统一叫 `page_%05d.img` 的同一件事。

### 两个解码器，能力不同

```kotlin
if (Build.VERSION.SDK_INT >= 28) add(AnimatedImageDecoder.Factory())
else add(GifDecoder.Factory())
```

| Android | GIF | 动态 WebP |
|---|---|---|
| 28+ | 动 | 动 |
| 26 / 27 | 动 | **只有第一帧** |

`AnimatedImageDecoder` 走系统的 `ImageDecoder`（28+），也支持动态 HEIF（30+）；
`GifDecoder` 是纯 Kotlin 实现，全 API 可用但慢。

⚠️ **两者都不会抢走静态图。** 这是加依赖前最该确认的一条，文档里查不到，要读源码：

```kotlin
// AnimatedImageDecoder.Factory
private fun isApplicable(source: BufferedSource) =
    DecodeUtils.isGif(source) || DecodeUtils.isAnimatedWebP(source) ||
        (SDK_INT >= 30 && DecodeUtils.isAnimatedHeif(source))

// GifDecoder.Factory.create
if (!DecodeUtils.isGif(result.source.source())) return null
```

静态 WebP 两条都不命中，继续走 Coil 自带的 `StaticImageDecoder` / `BitmapFactoryDecoder`。

### ★ 播放由谁驱动 —— 「离屏停」是白拿的

`DrawableImage` 经 Accompanist 的 `DrawablePainter`（`coil-compose-core` 的 `Image.asPainter()`）
变成 Compose 的 `Painter`，而它是个 `RememberObserver`：

```kotlin
override fun onRemembered() { drawable.setVisible(true, true); if (drawable is Animatable) drawable.start() }
override fun onForgotten() { if (drawable is Animatable) drawable.stop(); drawable.setVisible(false, false) }
```

所以**离开组合就自动停**。`LazyColumn` 里滚出视口的 item 会被回收 —— 纵向列表什么都不用写。
只有 `HorizontalPager` 的 `beyondViewportPageCount` 会留下「已组合但不可见」的页，那些要显式按住。
本项目用 `LocalPlayingPages: Set<Int>?`（`null` = 不限）表达这件事，见
`ReaderPageImage.kt` / `ReaderScreen.kt`。

⚠️ **停播只能切 `start()` / `stop()`，不要重建图片节点** —— 重建等于重新解一遍。

⚠️ **两端拿到的 `Animatable` 不是同一个类**，恢复语义也不同：

| 档 | 实际 drawable | 恢复位置 |
|---|---|---|
| 28+ | `ScaleDrawable`（实现 `Animatable`，转发给 `AnimatedImageDrawable`） | 从当前帧继续 |
| 26/27 | `MovieDrawable`（实现 `Animatable2Compat`，而它 `extends android.graphics.drawable.Animatable`） | `start()` 重置 `startTimeMillis` = **从头播** |

`Animatable` 是 `android.graphics.drawable.Animatable`（不是 Compose 的 `Animatable`）。

### 默认无限循环

```kotlin
if (options.repeatCount != ENCODED_LOOP_COUNT) drawable.repeatCount = options.repeatCount
```

`repeatCount` 的默认值是 `REPEAT_INFINITE`(-1)，`ENCODED_LOOP_COUNT` 是 -2 —— 那个 `if` **恒真**，
于是文件里编码的循环次数会被覆盖。想播一次要显式 `ImageRequest.Builder.repeatCount(n)`。

### 单条请求上换解码器

`ImageRequest.Builder.decoderFactory(factory)` 的语义是把它 **`addFirst`** 进这条请求的解码器链，
只改优先级、不动后备。本项目用它给马赛克档锁死静态首帧
（`builder.decoderFactory(BitmapFactoryDecoder.Factory())`）。

---

## 十一、本项目里的位置

| 文件 | 看什么 |
|---|---|
| `di/AppContainer.kt` | ImageLoader 配置：缓存大小、复用 OkHttpClient、**动图解码器的 SDK 分档** |
| `App.kt` | 注册成全局单例 |
| `ui/common/WorkSafe.kt` | 马赛克 / 不出图的实现；`diskCacheKey`；**马赛克档换静态解码器** |
| `ui/common/AlbumGrid.kt` | `AsyncImage` 的典型用法 |
| `ui/reader/PageImage.kt` | 重试到顶后的重试入口、等待提示开关 |
| `ui/common/ReaderPageImage.kt` | 失败退避重试 + 等待提示；**不换图片域名**；`LocalPlayingPages` 的播放控制 |
| `data/net/RetryBackoff.kt` | 退避公式 `min(30000, 2000×2^min(attempt-1,4))`，阅读器与下载共用 |
| `ui/reader/ReaderScreen.kt` | LazyColumn / Pager 里的图片、`beyondViewportPageCount`、两个 pager 模式的 `LocalPlayingPages` |
| `ui/reader/ZoomablePage.kt` | 按 `w`/`h` 预分配占位 |
| `data/net/ImageHostMapper.kt` | 图片域名替换（用全局域名换一次） |
| `data/net/HttpClients.kt` | 图片 client 的并发限制与日志拦截器 |


## 延伸

- [Coil 3 文档](https://coil-kt.github.io/coil/)
- [Android 图片加载最佳实践](https://developer.android.com/topic/performance/graphics)
