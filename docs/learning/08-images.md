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

本项目的预加载代码一次加载 4 张 → **4 × 17.7MB ≈ 71MB**。
在内存受限的手机上，这很容易 OOM。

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

## 五、缓存标识：为什么「换过域名」不影响缓存

同一张图换域名后 URL 不同：

```
https://img5.qy0.ru/data/3849/90/001.webp?verify=...
https://img1.wnimg1.cfd/data/3849/90/001.webp?verify=...
```

Coil 默认用 **URL 作为缓存 key**，所以这两个会被当成不同的图，各存一份。

本项目还叠加了一个更棘手的问题：**`verify` 签名按天轮换** ——
同一张图每天的 URL 都不一样。这意味着**磁盘缓存每天都会失效一次**，
重新下载全部图片。

> 本项目目前的取舍：接受这个代价（磁盘 256MB 会淘汰旧数据），
> 没有做自定义缓存 key。如果要优化，可以用 `memoryCacheKey` / `diskCacheKey`
> 指定一个不含签名的稳定 key。

---

## 六、★ 列表里的图片为什么是懒的

```kotlin
LazyColumn {
    items(pages, key = { it.index }) { page ->
        AsyncImage(model = page.urlFor(highSpeed), ...)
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
// 1. 换域名（原始域名 DNS 里不存在）
val mapped = ImageHostMapper.map(rawUrl, imgDomain)

// 2. 根据模式选原图或低画质版
fun urlFor(highSpeed: Boolean): String =
    if (highSpeed && !lowQualityUrl.isNullOrBlank()) lowQualityUrl else url
```

然后在 Compose 里：

```kotlin
AsyncImage(model = workSafeImageModel(page.urlFor(highSpeed)), ...)
```

`workSafeImageModel` 会根据「工作场合模式」决定：

- 正常 → 直接返回 URL 字符串
- 马赛克 → 返回一个解码到 24px 的 `ImageRequest`
- 不出图 → 返回 `null`（**不发任何请求**），显示页码占位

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

1. **离线时不要走「域名降级链」** —— 本地文件加载失败，换域名重试毫无意义
2. `workSafeImageModel` 的参数要从 `String?` 放宽到 `Any?`，才能同时接受 URL 和 `File`
   （现有传 `String` 的调用点源码兼容）

---

## 十、本项目里的位置

| 文件 | 看什么 |
|---|---|
| `di/AppContainer.kt` | ImageLoader 配置：缓存大小、复用 OkHttpClient |
| `App.kt` | 注册成全局单例 |
| `ui/common/WorkSafe.kt` | 马赛克 / 不出图的实现；`LocalImgDomains` |
| `ui/common/AlbumGrid.kt` | `AsyncImage` 的典型用法 |
| `ui/reader/PageImage.kt` | 域名降级链、全失败时的重试入口、本地文件不走降级 |
| `ui/reader/ReaderScreen.kt` | LazyColumn / Pager 里的图片、`beyondViewportPageCount` |
| `ui/reader/ZoomablePage.kt` | 按 `w`/`h` 预分配占位 |
| `data/net/ImageHostMapper.kt` | 图片域名替换 |
| `data/net/HttpClients.kt` | 图片 client 的并发限制与日志拦截器 |

## 延伸

- [Coil 3 文档](https://coil-kt.github.io/coil/)
- [Android 图片加载最佳实践](https://developer.android.com/topic/performance/graphics)
