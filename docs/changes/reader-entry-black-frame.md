# 阅读器进场：黑底就位 + 加载路径离开主线程

## 症状

从详情页（或书架的浏览记录 / 已缓存）点进阅读器时：

- 转场衔接断裂 —— 会**突然看到上一个 tab 的画面**（在首页点的书，就"回到首页"）
- 那个画面中间浮着一个**转圈的加载条**
- 然后才"啪"地变黑、出内容，全程 1～2 秒

## 根因 A：黑底在 `ready` 门禁**里面**

路由那边是 `ReaderEnter = EnterTransition.None`，它成立的**前提是阅读器那一层
第一帧就不透明**。但 `ReaderScreen` 的门禁是：

```kotlin
when {
    !state.ready && state.error == null -> LoadingBox(...)   // ← 完全透明的 Box + 转圈
    ...
    else -> ReaderContent(...)                               // ← 黑底在这里面（:194）
}
```

`LoadingBox` 是 `Box(fillMaxSize) + CircularProgressIndicator`，**没有任何背景**；
`pageChrome()` 也是刻意不挂的（`AppNav.kt:550`）。所以从导航发生到 `ready` 翻成
true 之间，阅读器那一层是个**透明的洞**，直接透出下面常驻的 tab 层 —— 而底栏已经
被 `atTabLevel` 硬切掉了。看到的正是「首页内容 + 一个转圈」。

同时这也解释了为什么"不丝滑"：详情页在做 `PageExit`（淡出），它是**淡进 tab 层**，
不是淡进黑底。

### 回归来源

`40f2695`（tab 层改成 pager 那次）同时干了两件互相拆台的事：

1. 让阅读器路由用 `EnterTransition.None` 第一帧就出现；
2. 把书架变成常驻在 NavHost **下面**、不参与任何转场的一页。

而那层黑底从来就没在路由上，一直在 `ReaderContent` 里 —— 前提从第一天起就是空的。

### 四处 KDoc 都把这个前提写成了既成事实

- `AppNav.kt` 的 `ReaderEnter`：「**黑底第一帧就到位**」
- `ReaderScreen.kt` 的进场动画：「第一帧就已经是纯黑」
- `AppNav.kt` 的 NavHost 注释：「阅读器则自己铺纯黑」
- `AppNav.kt:550`：「不挂 `pageChrome()` —— 它自己铺纯黑」

**没有一处是真的。** 现在这四处都补上了「这条依赖什么」，并在
`ReaderScreen` 最外层加了无条件黑底。

## 根因 B：1～2 秒花在哪

### 主项：一个**不能缓存**的网络往返

`act=pages` 返回的就是图片 URL，而 URL 带 `verify` 签名、实测按 **6 小时 UTC 网格轮换**
（`ReaderRepo` 的 KDoc）。所以每次进阅读器都必须重新拉，**这是设计使然，不是 bug**。
加上 `ThrottleInterceptor` 的同域名 200ms 间隔（从详情页进来前刚打过 `act=detail`），
这一笔就是那 1～2 秒的主体。

### 可避免的两笔（这次修掉了）

`load()` 的 `viewModelScope.launch` **没有指定 dispatcher**，恢复点就在主线程上，
而它里面做了三件阻塞的事：

| 位置 | 做了什么 | 量级 |
|---|---|---|
| `downloads.localPagesOrNull` | 读 `meta.json` + JSON 解析 + `listFiles` | 纯磁盘 IO |
| `ReaderRepo.pages` 的 `mapIndexed` | 每页两次 `ImageHostMapper.map`（`HttpUrl` 解析 + 重建） | **495 页 ≈ 990 次** |
| `downloads.overlayLocal` | 每页两次文件系统调用（`isFile` / `length`） | 2×N 次 |

这不是"慢 1 秒"的量级，但它是**掉帧**，而且把"终于画出那一帧"整体往后推。
现在分别丢到 `Dispatchers.IO` / `Dispatchers.Default`。

顺带把 Room 的 `progressOf`（读上次读到第几页）改成**和页列表并行**取 ——
它俩谁也不依赖谁，原来是串行叠在**网络往返之后**的。

## 改了什么

| 文件 | 改动 |
|---|---|
| `ui/reader/ReaderScreen.kt` | 无条件黑底提到 `when` 门禁**外面**；三个分支不再各自接收 `modifier` |
| `ui/reader/ReaderViewModel.kt` | `load()` 里的磁盘 IO / URL 解析移到 `Dispatchers.IO` / `Default`；进度查询改 `async` 与页列表并行 |
| `ui/nav/AppNav.kt` | `ReaderEnter` 的 KDoc 补上前提说明 |

## 别踩回去

1. **`ReaderEnter = None` 依赖「阅读器第一帧不透明」。**
   改 `ReaderScreen` 的门禁结构时，先确认黑底还在门禁**外面**。
2. **`load()` 里的三件阻塞事不许放回主线程**。`viewModelScope.launch` 不指定
   dispatcher 就是在 Main 上恢复 —— 这是很容易忘的一点。
3. **`ReaderContent` 里的黑底是第二道防线**，别把最外层那道挪走。

## 已知局限

**网络往返仍然存在，没法消除。** URL 不可缓存是接口的硬约束，1～2 秒里的大头是它。
真要把这一下也去掉，只有一条路：**在详情页就把 `act=pages` 预取好**。但那会让
"点开详情页却不读"的用户也付一次请求，而这个项目的接口是限流敏感的
（见 `docs/rate-limit.md`）—— 要不要换这一下，是个独立的取舍，这次没做。

这次修的是**观感**：点击后第一帧就是纯黑（不再是上一个 tab），转圈坐在黑底上，
内容出来时 0.94 → 1.0 缩放着淡入。等待时间本身还是那么长，但"看起来"是连贯的。

## 验收清单

**通过的样子：**

1. 首页点某本书 → 详情页 → 点「阅读」：**第一帧就是纯黑**，**绝不出现首页内容**。
2. 黑底上有一个居中的转圈；页图拉回来后**缩放着淡入**（0.94 → 1.0 + 透明度）。
3. 书架的「浏览记录」/「已缓存」直接点进阅读器 → 同样**看不到下面那个列表**。
4. 已下载完整的作品（离线路径）→ 同上，且全程**零网络请求**（logcat tag `Http`）。
5. 整个过程中**不掉帧**（长列表作品尤其明显 —— 以前主线程要解析近千个 URL）。
6. 返回时列表原样露出、滚动位置一字不差。
7. 加载失败时 → 黑底 + 错误文案 + 「重试」，不是透出底下的 tab。

**失败的样子：**

- 又看到上一个 tab 的画面 → 黑底被挪回了 `ready` 门禁里面。
- 黑底一闪而过就出内容 → 正常（离线路径很快），不算失败。
- 长列表作品进场掉帧 → `load()` 里某件事又回到主线程了。
- 黑底没铺满（状态栏下有一条别的颜色）→ 最外层少了 `fillMaxSize()`。
