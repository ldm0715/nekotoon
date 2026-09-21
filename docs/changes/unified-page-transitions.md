# 页面转场统一：左滑进入、右滑退出

> 2026-09-21。**真机尚未验证**（写这份时手机不在手边）。
> 本文记改动、被推翻的三条既有决定、以及明天要盯的那个风险点。

## 一、起因

用户要求「统一一下几乎所有的进入和退出逻辑，改成和 TVBox 一样的左滑进入、右滑退出，
包括多级页面，除了搜索栏」；随后补了一句「**使用 Material3 自带的动画**」。
最后搜索页也一并改，不再有例外。

### ⚠️ 方向的语义其实早就是对的

改之前 `AppNav` 里那四个:

```kotlin
PageEnter    = slideInHorizontally { it / 8 }  + fadeIn   // 新页从右滑入 —— 就是「左滑进入」
PageExit     = slideOutHorizontally { -it / 8 } + fadeOut
PagePopEnter = slideInHorizontally { -it / 8 } + fadeIn
PagePopExit  = slideOutHorizontally { it / 8 } + fadeOut  // 往右滑出 —— 就是「右滑退出」
```

**方向本身没错**，问题是位移只有 **1/8 屏**、外面罩着一层交叉淡入 ——
看起来更像「轻微错位 + 淡入淡出」，不像滑动。

### ⚠️ TVBox 没有导航转场可抄

核过 `AVBox/`：那两处 `slideInHorizontally`（`ConfigManagePage` / `SearchActivity`）
都是 `AnimatedContent` 做**页内分栏切换**（VOD/Live 模式、搜索结果横竖布局），
用的是 `full / 4` + `spring(StiffnessMedium)`，**不是** `NavHost` 的转场。

所以「和 TVBox 一样」只能取**位移的量级**（1/4 屏），取不到一套现成的导航规范。
曲线改用 M3 自己的。

## 二、改成了什么

```kotlin
@Composable
private fun pageTransitions(): PageTransitionSpec {
    val scheme = MaterialTheme.motionScheme
    val spatial = scheme.defaultSpatialSpec<IntOffset>()   // 位移
    val effects = scheme.defaultEffectsSpec<Float>()       // 透明度

    return PageTransitionSpec(
        enter    = slideInHorizontally(spatial) { it / 4 } + fadeIn(effects),
        exit     = slideOutHorizontally(spatial) { -it / 4 } + fadeOut(effects),
        popEnter = slideInHorizontally(spatial) { -it / 4 } + fadeIn(effects),
        popExit  = slideOutHorizontally(spatial) { it / 4 } + fadeOut(effects),
    )
}
```

**四个二级页 destination 与阅读器共用这一套**（统一在 NavHost 那一层给，
阅读器那处不再单独覆写）。

### ⚠️ 接线上的坑：`motionScheme` 是 composable，NavHost 的 lambda 不是

`MaterialTheme.motionScheme` 的那几个 spec 是 `@Composable` 的，
而 `NavHost` 的 `enterTransition` / `exitTransition` 那几个 lambda **不是** composable ——
在 lambda 里直接读会编译不过。

正解是在外面读好再捕获进去（`AppNavHost` 里那句 `val pages = pageTransitions()`）。
在这里读顺带保证了「换主题 / 换深浅会跟着重组」。

## 三、推翻了三条既有决定

| 被推翻的 | 原本的理由 | 现在 |
|---|---|---|
| `Motion` 里「**刻意不接** `MaterialTheme.motionScheme`」 | 「那个 API 还挂着 `@ExperimentalMaterial3Api`，本项目对实验 API 一贯克制，等它稳定再一次性接」 | 接上了。理由本身没错，用户为了和 M3 组件的动感一致而接受这个实验 API |
| 阅读器 `ReaderEnter = EnterTransition.None` | 「黑底必须**第一帧**就铺满，否则会闪过下面那个常驻的 tab 层」 | 阅读器也走同一套滑入。**这是本次最大的风险点**，见 §四 |
| `Motion.page` | 页面转场的位移分量 | 改用它之后没人读，**已删**。KDoc 里留了一句「不要因为『页面转场需要一个 spec』把它加回来」 |

⚠️ **`Motion` 里手写的那些 spec 仍然有效**（`Spatial` / `Snappy` / `Settle` / `fade` /
`pageOffset` …）—— 它们服务的是**页面内部的小元素**（指示器、色条、展开收起、
阅读器上下栏）。那些地方 `motionScheme` 要么读不到（非 composable 上下文），
要么粒度不对（它只有「空间 / 效果 × 快中慢」六档）。**两套并存是有意的，别去统一。**

## 四、⚠️ 明天要盯的：阅读器

阅读器原来是 `EnterTransition.None`，理由是**它下面压着 tab 层，而 tab 层不在 NavHost 里、
不参与任何转场** —— 任何「从 0 淡入」都会让上一屏在头 100ms 里原样露出来。

**滑入会不会复现这个问题？** 理论上不会**同一种**问题：淡入是「整屏半透明地露出后面」，
而滑动是「新页从右边推进来、左边露出的那块随它移动而收窄」—— 后者正是滑动的正常长相。

但**没在真机上验过**。最容易看出来的路径是**从书架「已缓存」或「浏览记录」直接点进阅读器**
（下面是那个列表本身，不是空页面）。

**退路**：把阅读器那四个 transition 换回
`enter = { EnterTransition.None }` / `popExit = { fadeOut(...) }`（改动前的写法见 git 历史），
其余页面保留新的。`pageTransitions()` 是分开算的，回退只动阅读器那一个 `composable`。

## 五、验收（真机）

| 场景 | 通过的样子 | 失败的样子 |
|---|---|---|
| 首页 → 详情 | 详情从**右侧**推进来，旧页往左让；明显看得出是在滑 | 还是那种「轻微错位 + 淡入」→ 位移没改到 1/4 |
| 详情 → 返回 | 详情往**右**滑出去，列表从左滑回 | 进退看起来一样 → `pop*` 那两条没反向 |
| 详情 → 详情 → 详情 | 每一层都是同一套，连点三层观感一致 | 中间某层不同 → 那个 destination 单独覆写了 transition |
| 设置 → 任一二级页 | 同上 | — |
| **阅读器** | 滑动过程中露出的那块是**正常滑动**的样子 | 像「闪一下上一屏」→ 退回 `None`（见 §四） |
| 搜索页 | 也走同一套（本次取消了它的例外） | — |
| 点底栏切 tab | **仍然是整屏横扫**（`Motion.tabSwitch`，相邻 240ms / 跨页 320ms） | 变短了 → 那是另一条路径，别和页面转场混了 |
| 换深浅 / 换配色 | 转场时长跟着主题动（`motionScheme` 提供了不同的档） | 报错 / 不动 → `motionScheme` 没读到 |
| 系统「动画时长缩放」设为 0 | 转场瞬时完成 | 还在动 → spec 没走系统缩放（`motionScheme` 自带这条） |

⚠️ **「点底栏切 tab」和「页面转场」是两条独立路径**，不要因为后者改了就去动前者 ——
tab 层的切换动画从来不走 NavHost（tab 层根本不在 NavHost 里）。
