# 阅读器支持动图（GIF / 动态 WebP）

## 做了什么

站点上有一批作品的正文页是动图，GIF 和动态 WebP **两种都有**（URL 后缀就是真实后缀）。
在此之前项目只依赖 `coil-compose` + `coil-network-okhttp`，**没有任何动图解码器** —— Coil 3
默认不带，所以这些页只出第一帧。这是纯能力缺口，不是 bug。

| 文件 | 改动 |
|---|---|
| `gradle/libs.versions.toml` / `app/build.gradle.kts` | 加 `coil-gif`（版本跟 `coil = 3.5.0`） |
| `di/AppContainer.kt` | `components {}` 里按 SDK 注册解码器 |
| `ui/common/WorkSafe.kt` | MOSAIC 档加 `decoderFactory(BitmapFactoryDecoder.Factory())` |
| `ui/common/ReaderPageImage.kt` | 新增 `LocalPlayingPages`，按可见性 `start()` / `stop()` |
| `ui/reader/ReaderScreen.kt` | 两个 pager 模式提供当前可见页号 |

### ① 解码器按 SDK 分档，能力不同

```kotlin
if (Build.VERSION.SDK_INT >= 28) add(AnimatedImageDecoder.Factory())
else add(GifDecoder.Factory())
```

| Android | GIF | 动态 WebP |
|---|---|---|
| 28+ | 动 | 动 |
| 26 / 27 | 动 | **只有第一帧** |

`AnimatedImageDecoder` 走系统的 `ImageDecoder`，只有 28+ 有；`GifDecoder` 是纯 Kotlin 实现，
全 API 可用但慢。**minSdk 是 26**，所以 26/27 上动态 WebP 出静态首帧 —— 与加这个依赖之前
的行为一致，不是退化。

⚠️ **静态图不会被抢走**（这条当时没法从文档确认，是解 `coil-gif` 的 sources jar 读出来的）：
`AnimatedImageDecoder.Factory.isApplicable` 是 `isGif || isAnimatedWebP || (SDK>=30 && isAnimatedHeif)`，
`GifDecoder.Factory.create` 非 GIF 直接返回 null。加这两个解码器**不影响静态 WebP 的解码路径**
（仍走 Coil 自带的 `StaticImageDecoder` / `BitmapFactoryDecoder`）。排查这条时不要靠翻文档，
直接 `unzip -p` 那个 sources jar —— 见 `implementation-plan.md` 里记的本地缓存路径。

### ② 隐蔽模式冻结成静态首帧

`buildWorkSafeRequest()` 的 MOSAIC 分支加一行 `builder.decoderFactory(BitmapFactoryDecoder.Factory())`。
`decoderFactory` 的语义是把它 **`addFirst`** 进这条请求的解码器链，只改优先级、不影响后备，
所以只作用在马赛克那一档。`BitmapFactoryDecoder` 对多帧格式取第一帧。

理由是 24px 的马赛克本来就读不出内容，动起来只会额外暴露「这是一张动图」，而且每出一帧都要
重新解一次、再 invalidate 一次，是纯开销。

### ③ 进屏播、离屏停

**一半是白拿的**，别把它当成本次新增的机制：Coil 的动图经 Accompanist 的 `DrawablePainter`
（`coil-compose-core` 的 `Image.asPainter()`），它是 `RememberObserver` ——

```kotlin
override fun onRemembered() { drawable.setVisible(true, true); if (drawable is Animatable) drawable.start() }
override fun onForgotten() { if (drawable is Animatable) drawable.stop(); drawable.setVisible(false, false) }
```

**离开组合就停。** 纵向阅读器是 `LazyColumn`，滚出视口的 item 会被回收 → 自动停，
**那条路一行代码都不需要**（`VerticalReader` 刻意不提供 `LocalPlayingPages`）。

要补的只有 `HorizontalPager` 的两个模式：`beyondViewportPageCount = BEYOND_VIEWPORT_PAGES`(=1)
会在左右各留一页「已组合但不可见」。动图专辑里每页都是动图，那两页会一直动 —— 原生动画 +
每帧 draw invalidation，等于常驻两个动图在烧 CPU。

新增 `LocalPlayingPages: CompositionLocal<Set<Int>?>`（`null` = 不限）。`ReaderPageImage` 读它算出
`playing`，从 `onSuccess` 拿到的 `Image` 转成 `Animatable` 后 `start()` / `stop()`。
`PagedReader` 提供 `{currentPage}`，`DoubleReader` 提供当前 spread 的两页，都用 `derivedStateOf`
包住 —— 集合只在**跨页**时换新实例，滚动途中不触发重组。

## 别踩回去

- ⛔ **不要为了「省」动图去调小 `beyondViewportPageCount`。** 它同时承担「划过去就有图」的手感，
  调小会引入新的顿挫风险。按住播放是另一件事，两件都要。
- ⛔ **不要用「重建图片节点」的方式停播。** 停播只能切 `start()` / `stop()`；重建 = 重新解一遍 +
  可能重发请求。`LaunchedEffect` 的 key 是 `(animated, playing)`，不是 `loaded`。
- ⛔ **不要给 `VerticalReader` 也提供 `LocalPlayingPages`。** 那条路的「离屏停」由 `LazyColumn`
  回收 item 天然完成，多提供一份只是白搭一套状态。
- ⛔ **`PreviewGrid`（详情页内容预览九宫格）故意不按住**，`lq` 对动图页确实是动图，会动。
  用户 2026-09-22 明确拍板「会动，但是不用改」—— 不要当成漏做去「修」。
- ⚠️ **`Animatable` 这条路两端都通，但恢复语义不一样**，写注释别写成一句「接着播」：
  28+ 的 `AnimatedImageDrawable`（外面包一层 `ScaleDrawable`，它也实现了 `Animatable` 并转发）
  从当前帧继续；26/27 的 `MovieDrawable.start()` 会把 `startTimeMillis` 重置，是**从头播**。
  （`MovieDrawable` 实现的是 `Animatable2Compat`，而它 `extends android.graphics.drawable.Animatable`
  —— 这条用 `javap` 验过，不是推测。）
- ⚠️ **Coil 默认就是无限循环，而且会覆盖文件里编码的循环次数。** 两个解码器都是
  `if (options.repeatCount != ENCODED_LOOP_COUNT) drawable.repeatCount = options.repeatCount`，
  而 `repeatCount` 的默认值是 `REPEAT_INFINITE`(-1)、`ENCODED_LOOP_COUNT` 是 -2 —— 所以那个
  `if` **恒真**。设计上只想播一次的原生 GIF 也会被拉成循环；这是当前行为，要改得显式传
  `ImageRequest.Builder.repeatCount(...)`。
- ⚠️ 加新依赖时构建可能整个挂掉，且与代码无关：`$GRADLE_USER_HOME/gradle.properties` 给 Gradle
  配的 `7892` 代理会把阿里云的 **404 变成 502**，而 502 会让 Gradle **禁用整个 aliyun 仓库**。
  解法是让 aliyun 直连，跑一次就行（拉完就进缓存）：
  ```bash
  ./gradlew <task> -Dorg.gradle.jvmargs="-Xmx3g -XX:MaxMetaspaceSize=1g -Dfile.encoding=UTF-8 \
    -Dhttp.nonProxyHosts=localhost|127.*|maven.aliyun.com|*.aliyun.com \
    -Dhttps.nonProxyHosts=localhost|127.*|maven.aliyun.com|*.aliyun.com"
  ```

## 没动的部分（确认过不需要动）

- **下载链路**：页文件落盘叫 `page_%05d.img`，不碰扩展名、不看 Content-Type，字节原样写 ——
  GIF 字节照原样存。Coil 靠 magic bytes 嗅探，所以离线阅读动图也照播。
- **预热**（`ReaderPrefetch.kt`）：走的是同一个 `buildWorkSafeRequest`，等价性自动保持。
  预热出来的动图解完没挂在 painter 上，不会播。
- **页图 URL 与域名**：`ReaderRepo.pages()` 定死，一个字没改。

## 验收清单

一本动图专辑 + 一本普通专辑。**注意应用数据清空后工作场合模式回到默认的「马赛克」** ——
那个档下动图是被故意冻住的，不先关掉会以为功能没生效。

**通过的样子：**

| 项 | 通过 |
|---|---|
| GIF 页 | 翻到就播、无限循环；翻走再翻回来还在播 |
| 动态 WebP 页 | Android 13+ 播；26/27 只有第一帧（预期） |
| 纵向模式 | 滚出视口的动图停；`JankMonitor` 滚动期不持续掉帧 |
| 单页 / 双页 | 翻到下一页后上一页停；翻回来接着播 |
| 马赛克档 | 整页不动、只有一张 24px 静帧；切回 OFF 能播 |
| 离线 | 下载一本动图专辑后开飞行模式，动图照样播 |
| 静态专辑 | 首帧耗时与改动前无肉眼差别，`DebugLogger` 下解码器仍是 `StaticImageDecoder` / `BitmapFactoryDecoder` |

**失败的样子（照这个定位）：**

| 现象 | 多半是 |
|---|---|
| 动图只出第一帧，完全不动（28+） | `coil-gif` 没进依赖，或 `components {}` 里那两个 `add` 没进 28+ 那一支 |
| 26/27 上 GIF 也不动 | 走错分支了（这一档必须是 `GifDecoder`） |
| 单页模式翻到下一页，上一页还在动 | `PagedReader` 的 `derivedStateOf` 没接上 / 页号对错了（注意 `pageCount = pages.size + 1`，尾页那一项没有 `ReaderPage`） |
| 双页模式只有左半页在动 | `setOfNotNull(firstPageOfSpread, secondPageOfSpread)` 里 `secondPageOfSpread` 的返回值被漏掉 |
| 马赛克档动图还在动 | `decoderFactory` 那行没进 MOSAIC 分支，或者被放在了 `else if` 之后 |
| 翻页时闪一下 Loading | 别处动了 Coil 的三个 `*CoroutineContext`，内存缓存不再是同帧同步命中（见 `reader-perf-regression-and-placeholder.md`） |
| 静态专辑变慢或内存上涨 | 动图解码器抢走了静态 WebP —— 核对上面那条 `isApplicable` 的源码依据 |
