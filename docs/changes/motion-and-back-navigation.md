# 动效基础设施与返回导航

> 2026-09-18 · 动效 token、页面转场参数、「再返回一次退出」、搜索页去掉返回箭头
>
> **这是动效改造的第一阶段（P0）**。后续阶段（tab 层改跟手 `HorizontalPager`、
> 封面共享元素飞行、搜索框原地展开、各处微交互）另有文档。

## 起因

界面被指「页面切换动画又慢又不实用」。核实成立，而且根因比想象中更基础：

**全项目根本没有配过转场参数。** `AppNav.kt` 的 `NavHost` 四个方向全走
navigation-compose 的库默认值。我反编译了实际参与构建的
`navigation-compose-release`（`NavHostKt`）确认：

```
0: sipush 700
8: invokestatic AnimationSpecKt.tween$default   // tween(durationMillis = 700)
17: invokestatic EnterExitTransitionKt.fadeIn$default
```

也就是说**每一次页面切换都是 700ms 的交叉淡入淡出，而且前进和返回完全一样**。

两个问题：

1. **700ms 太长。** Material 3 的建议是标准转场 300ms、长转场上限 500ms。
   700ms 在每次切页时都读作「卡了一下」。
2. **四个方向无差别。** 用户无法从动画判断自己是「深入一层」还是「退回上一层」——
   这是转场动画最主要的信息量，白白丢了。

顺带核实出另外两件事：

- **全项目没有任何 `BackHandler`**（`BackHandler` / `OnBackPressedCallback` /
  `onBackPressedDispatcher` 在 `app/` 下零命中）。在首页按返回键会**直接退出 App**，
  没有任何确认。
- `ui/theme/` 里只有 Colors / Shape / Spacing / Type / Theme，**没有 Motion**。
  全项目唯一的动画时长字面量是 `AlbumCover.kt` 的 `900`。

---

## 一、新增 `ui/theme/Motion.kt`

和 `Spacing.kt` / `Shape.kt` 同一套路：普通 `object`、只在这里取值、
KDoc 写清「为什么是这个值」。

### 三条使用规则 ★

1. **位移 / 尺寸 / 缩放 → spring。** 固定时长的曲线在任何一次手势打断下都会
   「从头重放」，弹簧是速度连续的 —— 这才是这次要的手感。
2. **透明度和颜色 → tween。** 弹簧对这两个量没有物理意义，而且过冲会让 alpha
   越过 1 再弹回来，看起来是「闪一下」。
3. **跟手拖拽 → 不要用任何 spec**（直接赋值）。手指位置是**输入**不是动画终点。

### 具体 token

| token | 值 | 用途 |
|---|---|---|
| `Duration.Instant` | 80ms | 颜色、tint、图标 crossfade |
| `Duration.Fast` | 160ms | 淡入淡出、三态切换 |
| `Duration.Medium` | 240ms | 页面转场、底栏进出 |
| `Duration.Slow` | 320ms | 共享元素飞行（后续阶段） |
| `Spatial` | spring(0.9, MediumLow) | 位移 / 尺寸 / 缩放，默认 |
| `Snappy` | spring(1.0, Medium) | 小元素，不过冲 |
| `Settle` | spring(0.82, Low) | 展开收起、底部操作条升起 |
| `Flight` | spring(0.88, MediumLow) | 共享元素飞行（作用在 `Rect` 上） |
| `Floor` | spring(0.9, Low) | 阅读器进出的内容缩放 |
| `fade(ms)` | tween | 透明度 / 颜色 |
| `page` / `pageOffset` | tween(240) | 页面转场里的位移分量 |

### ★ 坑一：嵌套 `object Easing` 会遮住库里的 `Easing` 类型

```kotlin
import androidx.compose.animation.core.Easing
object Motion {
    object Easing {                       // ← 这个名字把上面那个导入遮住了
        val Standard: Easing = ...        // ← 解析成 Motion.Easing，编译不过
    }
}
```

报错是 `Initializer type mismatch: expected 'Motion.Easing', actual 'CubicBezierEasing'`。

修法用**导入别名**，保留 `Motion.Easing` 这个对外的名字：

```kotlin
import androidx.compose.animation.core.Easing as ComposeEasing
```

### ★ 坑二：`spring()` 不能给 `Rect` 传 `visibilityThreshold`

`SpringSpec` 的 `visibilityThreshold` 会被 `vectorize()` 换算成收敛判据。
给 `Rect` 传 `Rect.Zero` 等于「四个分量都要精确为 0」，**动画永远结束不了**。
所以 `Motion.Flight` 不传这个参数，走默认的逐分量阈值。

### 手写了 `RectConverter`

库里的 `Rect.VectorConverter` 在哪个 artifact（`animation` 还是 `animation-core`）
随版本变过。手写 10 行（`RectConverter`）省掉一类「升级后编译不过」的噪音。

---

## 二、转场参数

### 二级页：从右侧短距推入

```kotlin
private val PageEnter    = slideInHorizontally(Motion.pageOffset) { it / 8 } + fadeIn(Motion.fade())
private val PageExit     = slideOutHorizontally(Motion.pageOffset) { -it / 8 } + fadeOut(Motion.fade())
private val PagePopEnter = slideInHorizontally(Motion.pageOffset) { -it / 8 } + fadeIn(Motion.fade())
private val PagePopExit  = slideOutHorizontally(Motion.pageOffset) { it / 8 } + fadeOut(Motion.fade())
```

位移只有 1/8 屏而不是整屏 —— 整屏在 240ms 内走完会很赶，而且旧页反向移 1/8
形成的**视差**已经足够表达层级，不需要真的把整页推出去。

⚠️ 详情页后续会改成「封面飞入 + 页面淡入」，届时这里的位移会移除。
**不要**在位移上再加花样。

### ★ 转场参数是按 destination 取的，不是按 NavHost

这是本次最需要知道的一条：`composable(enterTransition = ...)` 设的值
**覆盖** NavHost 上的默认值，而且 `popEnter` / `popExit` 也各自独立。

后果：四个 tab 路由如果不管，就会继承上面的横向位移。但**四个 tab 是平级的**，
横向位移会暗示「有前后顺序」，而「返回键把非首页 tab 送回首页」这条规则
又和「顺序」矛盾 —— 横滑是这里唯一会撒谎的表达。所以四个 tab 各自覆盖成纯淡入淡出。

（tab 层下一步会换成 `HorizontalPager`，届时这几个路由连同覆盖一起删掉。）

### 阅读器：只淡化，不移位

它是整屏纯黑（`immersive`，不吃 Scaffold 内边距）。横向位移会让**黑色的边缘
在浅色详情页上扫过去**，看得出「一条黑边在走」。淡化则读作「画面沉入黑底」。

时长用 `Medium` 而不是默认的 `Fast` —— 整屏的东西 160ms 会读作「闪进来」。

---

## 三、「再返回一次退出」

在这之前首页按返回**直接退出**，没有确认。

```kotlin
BackHandler(enabled = currentRoute == Routes.HOME) {
    val now = SystemClock.elapsedRealtime()
    if (now - lastBackAt < EXIT_WINDOW_MS) onExit()
    else { lastBackAt = now; Toast.makeText(context, "再返回一次退出", Toast.LENGTH_SHORT).show() }
}
```

三个决定：

1. **`enabled` 必须限定在首页。** 有二级页时关掉它，让 NavController 自己的回调
   处理 pop —— 否则会抢掉详情页 / 搜索页的返回。
2. **「非首页 tab 返回回到首页」不用写代码。** 底栏切换用的是
   `popUpTo(HOME) { saveState = true }`，HOME 始终留在返回栈底，
   NavController 自然会 pop 回它。
3. **用 `Toast` 而不是 Snackbar。** 这一层没有 `SnackbarHost`，加一个会和底栏的
   位置纠缠；这条提示是瞬时的，也不需要操作入口。这是全项目第一处 Toast。

补了一个 `onExit: () -> Unit` 参数（默认空实现），由 `MainActivity` 传 `finish()`——
`AppNavHost` 依旧不持有 Activity。这和项目既有约定一致：界面只接收回调，
跳转与退出的意图全部集中在 `AppNav.kt`。

---

## 四、搜索页：删掉返回箭头

用户要求。核实成立：这一页的布局是「输入框在最顶、结果占满下面」，
左上角再摆一个箭头既和输入框抢横向空间，又是纯冗余的
（Android 上返回手势本来就覆盖了这一页的全部退出路径）。

连带改动：

- `SearchScreen` 的 `onBack` 参数整个删掉（不留死参数），`AppNav.kt` 的调用点同步
- 删掉后那一行的 `padding(start = 4.dp, end = 12.dp, top = 8.dp, bottom = 8.dp)`
  换成 `Spacing.lg / Spacing.sm`，和页面左右边距对齐
- 原来包着「返回键 + 输入框」的 `Row` 只剩一个孩子，整个去掉，
  `OutlinedTextField` 直接 `fillMaxWidth`

### 顺带修掉：键盘盖住结果列表

`enableEdgeToEdge()` 之后窗口不再被系统 resize，**不处理 IME inset 的话
键盘会直接盖住搜索结果**（全项目没有任何 `imePadding()`）。

```kotlin
Modifier.windowInsetsPadding(WindowInsets.ime.exclude(WindowInsets.navigationBars))
```

⚠️ **必须 `exclude(navigationBars)`**。外层 `Scaffold` 已经给过导航栏的内边距了，
直接 `imePadding()` 会把导航栏那一段算两遍，键盘弹出时多出一条空白。
`Modifier.padding(inner)` 是普通 padding、不消费 insets，所以这里叠不出正确的差值，
只能显式扣。

---

## 五、验证

- `./gradlew :app:compileDebugKotlin` 通过
- `./gradlew :app:testDebugUnitTest :app:assembleDebug` 通过
  （含 `WorkSafeGuardTest` 那几条源码扫描）

### ⚠️ 真机尚未人工确认

本次改动**全部是动画与手势，单测覆盖不到**，只能人肉走一遍。
具体项见本文末尾的「验收清单」：

- 转场是否真的变快、前进/返回是否看得出方向
- tab 之间是淡入淡出而不是横滑
- 首页按返回是否出现「再返回一次退出」、连按两次是否退出
- 非首页 tab 按返回是否回到首页
- 搜索页没有返回箭头后，系统返回手势能否正常退出
- 键盘弹出时搜索结果是否被顶上去而不是被盖住

另外有一条**不能靠肉眼判断的**待实测项：`targetSdk = 36` 下预测性返回
（predictive back）是否默认开启。如果开启了，系统会在返回手势拖动过程中
对 NavHost 的转场做 seek，表现会和上面的静态动画不同。
`AndroidManifest.xml` 里**没有**声明 `android:enableOnBackInvokedCallback`，
但不同 Android 版本对 targetSdk 35/36 的默认行为不一致 —— 以实测为准。

---

## 六、这次没做的

| 项 | 属于 |
|---|---|
| tab 层换成跟手 `HorizontalPager` | 下一阶段（P1） |
| 底部导航栏跟随二级页收放 | P2 |
| 封面从卡片飞到详情头图（共享元素） | P3 |
| 搜索框原地展开 | P4 |
| 各页面的微交互（三态切换、封面淡入、阅读器控制层显隐……） | P5 |

详见 `C:\Users\宫城楠木\.claude\plans\` 下那份动效设计（尚未落到 `docs/`，
实施过程中会逐步拆成 `changes/` 下的文档）。

## 七、别踩回去

1. **不要删掉 `NavHost` 上的四个转场参数** —— 删了就是回到 700ms 交叉淡化，
   而且没有任何注释之外的线索提示这件事。
2. ~~**四个 tab 的转场覆盖不能省。**~~ ⚠️ **已作废**：四个 tab 早就不是四个
   Nav destination 了，那几处 `composable(...)` 连同覆盖一起删掉了
   （见 [`tab-pager-navigation.md`](tab-pager-navigation.md)）。
   现在 tab 之间**就该**是横扫。
3. **`BackHandler` 的 `enabled` 必须限定在首页。** 放宽到所有路由会抢掉
   详情页 / 搜索页的返回。
4. **`Motion.Easing` 的成员类型标注必须写别名 `ComposeEasing`**，
   否则被同名嵌套 object 遮住、编译不过。
5. **`Motion.Flight` 不能传 `visibilityThreshold`**（对 `Rect` 没有合适的常量）。
6. **`SearchScreen` 的 IME inset 必须 `exclude(navigationBars)`**，
   直接 `imePadding()` 会和 Scaffold 的导航栏内边距叠成两倍。
7. `Motion.kt` 是**所有**动画时长的唯一来源，不要在页面里现写 `tween(247)`。


---

## 验收清单

> ⚠️ **这一轮全部是动画与手势，单测覆盖不到**，只能人肉走。
> 判断标准是「方向感」和「时长」这类主观量，所以**每一条都写了失败的样子** ——
> 失败的样子比通过条件有用，出问题时直接照着定位。

## A. 二级页转场（本次最主要的一项）

- [ ] **A1** 首页 → 点一本书进详情
  - ✅ 明显**比 700ms 快**，从右侧滑入一点点（约 1/8 屏）同时淡入
  - ❌ 整页从右边推进来 → 位移量没生效，还是旧代码
  - ❌ 只是慢慢淡化、看不出方向 → 转场参数没配上（回到库默认了）
- [ ] **A2** 详情 → 按返回
  - ✅ 详情往**右侧**滑出 1/8 并淡出，首页从**左侧**滑回
  - ❌ 和 A1 的方向一模一样 → `popEnter` / `popExit` 没配
- [ ] **A3** 首页 → 搜索框 → 搜索页：同上，方向正确
- [ ] **A4** 设置 → 点进任一个二级页：同上，方向正确
- [ ] **A5** 详情页那行下载状态 → 下载页
  - ✅ 方向与 A1 一致（也是 push）

## B. ~~tab 之间必须是「淡」不是「滑」~~ ← ⚠️ 整组已作废

> **这一组描述的架构已经不在了。** 四个 tab 早已不是四个 Nav destination，而是同一个
> `HorizontalPager` 的四页（见 [`tab-pager-navigation.md`](tab-pager-navigation.md)），
> 于是"按 destination 覆盖转场"这套说法连同下面三条用例一起失效 ——
> 现在 tab 之间的切换**就是横扫**，而且是刻意的。
> 2026-09-18 起横滑只切页面内 tab，见 [`inner-tab-swipe.md`](inner-tab-swipe.md)。

- [ ] **B1** 底栏 `首页 → 书架`
  - ✅ **纯淡入淡出，没有任何横向位移**
  - ❌ 有横向滑动 → `AppNav.kt` 里四个 tab 的转场覆盖没生效
    （转场参数是**按 destination 取**的，覆盖写在该 `composable(...)` 上）
- [ ] **B2** `书架 → 下载`、`下载 → 设置` 同样都是淡
- [ ] **B3** 从任意 tab 按系统返回回到首页
  - ✅ 也是淡
  - 注：这条**不需要专门写代码** —— 底栏切换的 `popUpTo(HOME) { saveState = true }`
    让 HOME 始终留在返回栈底

## C. 阅读器：只淡不滑

- [ ] **C1** 详情 → 开始阅读
  - ✅ 黑色画面**整体淡入**，160ms 以上、不慌不忙
  - ❌ 看到「一条黑边从右往左扫过」→ 阅读器转场没覆盖成纯淡化
  - ❌ 黑底是「啪」地出现（几乎没有过渡）→ 时长退回了 `Fast`
- [ ] **C2** 阅读器 → 按返回：同样是淡化
- [ ] **C3** 阅读器里**不受** Scaffold 内边距影响这一点没变
  （顶部状态栏区域不出现主题色的条）

## D. 「再返回一次退出」

- [ ] **D1** 首页按一次返回
  - ✅ 底部弹出 Toast「再返回一次退出」，App **不退出**
  - ❌ App 直接退到桌面 → `BackHandler` 没生效
- [ ] **D2** 紧接着（2 秒内）再按一次 → **退出 App**
- [ ] **D3** 按一次之后**等 3 秒以上**再按
  - ✅ 又弹一次 Toast，仍然不退出（窗口过期了）
- [ ] **D4** 在**书架 / 下载 / 设置** tab 按返回
  - ✅ 回到首页 tab
  - ❌ 弹出「再返回一次退出」→ `enabled` 没限定在首页
- [ ] **D5** 在**详情页 / 搜索页 / 阅读器 / 设置二级页**按返回
  - ✅ 正常返回上一页，**不弹 Toast**
  - ❌ 弹了 Toast / 退到首页 → `BackHandler` 抢了 NavController 的回调
- [ ] **D6** 详情页打开「分组选择器」弹层时按返回
  - ✅ 关的是弹层，不是详情页

## E. 搜索页

- [ ] **E1** 首页点搜索框进搜索页
  - ✅ **左上角没有返回箭头**，输入框从左边距 16dp 开始、占满整行
  - ❌ 还有一个 `←` → 新版没装上
- [ ] **E2** 在搜索页用系统返回手势 / 返回键
  - ✅ 正常回到首页（没有箭头不等于出不去）
- [ ] **E3** 点输入框调出键盘
  - ✅ 输入框和下方结果**整体被顶上去**，键盘**没有盖住**结果列表
  - ❌ 结果被键盘盖住 → `imePadding` 没生效
  - ❌ 键盘上方多出一条**空白带**（约一个导航栏高）→ `exclude(navigationBars)`
    没写，导航栏内边距被算了两遍
- [ ] **E4** 从详情页点标签进搜索页（带词那条路径）：E1~E3 同样成立

## F. 辅助功能：动画缩放

- [ ] **F1** 开发者选项把「动画时长缩放」设为**关闭**，重进 App
  - ✅ 所有转场变成瞬时切换，App 照常能用，没有卡死或白屏
  - 这测的是「所有 spec 都走了系统缩放」这条 —— 如果哪个动画是手写
    `Animatable` 而没读缩放，这里会露出「只有它还慢吞吞」的样子

## G. 预测性返回（★ 结论待定，只为摸清行为）

- [ ] **G1** 在详情页做**返回手势**（不要松手）
  - 记录现象：页面是**立即消失**，还是**跟着手指往右挪**、松手才完成？
  - 注：`AndroidManifest.xml` 里**没有**声明 `android:enableOnBackInvokedCallback`，
    但 targetSdk 36 的实际默认行为各版本不一致。这条只是把现状记下来，
    **不是失败项**。

---

## 出问题时往哪看

| 现象 | 大概位置 |
|---|---|
| 整体还是慢吞吞的交叉淡化 | `AppNav.kt` 的 `NavHost` —— 四个转场参数是不是被删了 |
| ~~tab 之间会横滑~~ | ⚠️ **已作废**：现在 tab 之间**本来就该横扫**（`HorizontalPager`）。见 `tab-pager-navigation.md` |
| 页内 tab 滑不动 / 底栏反而能滑 | 手势归属写反了 —— 见 `inner-tab-swipe.md` |
| 横向列表滚到头会误翻页 | 那块区域缺 `Modifier.isolateHorizontalScroll()` |
| 阅读器出现「黑边扫过」 | `Routes.READER` 的 `composable(...)` 没覆盖成 `ReaderEnter` / `ReaderExit` |
| 时长想统一调 | `ui/theme/Motion.kt` 的 `Duration` 与各 spring 的 `stiffness` |
| 首页返回直接退出 | `AppNavHost` 顶部的 `BackHandler`；`MainActivity` 有没有传 `onExit` |
| 二级页返回被抢 | `BackHandler` 的 `enabled` 条件（应只有 `Routes.HOME`） |
| 键盘盖住 / 多一条空白 | `SearchScreen` 根 Box 的 `windowInsetsPadding(...)` |
