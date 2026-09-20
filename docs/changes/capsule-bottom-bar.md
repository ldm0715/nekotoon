# 底栏换成浮动胶囊 TAB

> 2026-09-21。把 AVBox 的 `FloatingBottomBar` 的**外形**抄了过来，
> **不含液态玻璃**。`ui-refresh.md` §三.2 两次否掉的是含玻璃的版本，
> 本文记这次和那次差在哪、以及为什么有一处故意不照抄。

## 一、抄了什么、没抄什么

AVBox 那个底栏（`AVBox/.../ui/navbar/FloatingBottomBar.kt`，428 行）是四样东西叠在一起：

| 组成 | 本次 | 为什么 |
|---|---|---|
| 浮起的胶囊容器 + 每 tab「图标 + 文字」 | ✅ 抄 | 这是「胶囊 TAB」的本体 |
| 滑动的高亮胶囊指示器 | ✅ 抄（**只点击，不跟手拖**） | 拖拽要 AVBox 那 131 行的 `DampedDragAnimation` + 一套按压/速度物理 |
| `ContinuousCapsule` 超椭圆形状 | ❌ 用 `RoundedCornerShape(percent = 50)` | 要引 `kyant/capsule`；64dp 高的条上两种形状肉眼无差 |
| 液态玻璃（blur / lens / vibrancy） | ❌ 不做 | 要引 `kyant/backdrop`；blur 压在滚动列表之上在这台 60Hz 设备上是明确的性能风险 |

**结论：不引任何新依赖。** 这也正是它和 `ui-refresh.md` §三.2 那次否决的区别 ——
那次的否决理由（「要引 `capsule` + `backdrop` 两个依赖」）对**玻璃**部分仍然成立。

## 二、结构：留在 `Scaffold.bottomBar`，不做浮层

⚠️ **这是唯一一处故意不照抄 AVBox 的地方。**

AVBox 把底栏放在 `Box` 里 `align(BottomCenter)` 当浮层，代价是**内容内边距要手算常量
再逐页传下去**（它给每页加了个 `pageBottomPadding`，还要在浮层上方垫一层渐隐 scrim）。

本项目靠 `Scaffold` 量出的 `inner.bottom` 给 tab 层 pager 让位（`AppNav` 的
`Modifier.fillMaxSize().padding(inner)`）—— 那是四个 tab 页**不被底栏压住的唯一保证**，
四个页面自己没有任何为底栏留的 padding。挪成浮层就要把这套内边距重新接一遍。

留在 slot 里 → **内边距免费，四个页面一个字不用改**。
**观感上不亏**：胶囊是不透明的，内容从它下面滚过去也看不见 ——
玻璃版的「内容在胶囊后面糊过去」才是浮层的价值所在，而我们没有玻璃。

⚠️ **`.navigationBarsPadding()` 必须自己加。** M3 的 `NavigationBar` 自带
`windowInsets = NavigationBarDefaults.windowInsets`，换成自绘 `Surface` 之后这一层没了，
不加胶囊会压在系统导航栏上。

⚠️ **要确认不会和 `Scaffold.contentWindowInsets` 双重内边距。** `Scaffold` 默认的
`contentWindowInsets` 是 system bars，而 `inner.bottom` 取的是 bottomBar 高度 ——
两者是否都把导航栏那段算进去，得看真机。表现是胶囊离屏底**偏高**。

## 三、选中态：推翻了「不要用 `secondaryContainer`」

### 前提变了

`AppNav.TabBar` 原来写着：

> 选中态用**低饱和的近底色**，而不是默认的 `secondaryContainer`。
> 默认值是一整块明显的色块，在只有四个 tab 的底栏上太抢眼。
> ⚠️ 这是一条**保留**的既有决定，不要翻回 `secondaryContainer`。

那条理由（来源 `settings-ia-and-screen-polish.md`）建立在
**「底栏是一条通栏色带」**这个前提上。换成浮起的胶囊之后，指示器是胶囊里的
一枚小药丸，不再是一整条色带上的色块 —— **前提不成立了**。

而且 AVBox 就是 `secondaryContainer`：它选中态的图标/文字取 `onSecondaryContainer`，
那正是 `secondaryContainer` 上的配套前景色。

### 连带：选中色从 `primary` 换成 `onSecondaryContainer`

不只是「抄得像」。`secondaryContainer` 上的 `primary` 对比度**不保证**
（取决于种子色），而 `onSecondaryContainer` 是 M3 按构造配对的那一个。

### 字号与字重保留

- `labelMedium`(12sp)，不是 AVBox 的 `labelSmall`(11sp) ——
  「11sp 在中文下偏小」这条理由和底栏形态无关，继续成立。
- 选中加一档字重（SemiBold）：只靠色块时「选中了哪一个」要逐个数才看得出来。

## 四、尺寸

| 项 | 值 | 出处 |
|---|---|---|
| 胶囊高 | `Sizes.NavBarHeight` = **64dp** | AVBox 的外条 64dp。⚠️ 比 M3 `NavigationBar` 的 **80dp 矮**，这是有意的：胶囊形态已经把它和内容分开了，不用靠高度占位，省下的 16dp 还给内容 |
| 左右留白 | `Spacing.lg` = 16dp | AVBox 同值 |
| 离底边 | `Spacing.md` = 12dp | AVBox 的 `FLOATING_NAV_BOTTOM_MARGIN_DP` |
| 指示器内缩 | `Spacing.xs` = 4dp | AVBox 的 `Row.padding(4.dp)` 同量级 |
| 图标 | `Sizes.IconBar` = 24dp | |
| 图标↔文字 | `Spacing.hairline` = 2dp | 24dp 图标 + 16dp 行高在 56dp 的内高里本来就紧，紧贴会糊成一坨 |

## 五、陷阱

| 坑 | 后果 |
|---|---|
| 忘了 `.navigationBarsPadding()` | 胶囊压在系统导航栏上、手势条区域点不到 |
| 与 `Scaffold.contentWindowInsets` **双重**内边距 | 胶囊离屏底过高、内容多空一截 |
| 给那个 `Surface` 加 `tonalElevation` | `surfaceTint`（= primary）在胶囊上染一层淡蓝，和「靠明度差分层」的主题冲突 |
| 选中色用 `primary` | 压在 `secondaryContainer` 上对比度不保证 —— 用 `onSecondaryContainer` |
| 指示器 `clip` 写在 `background` 之后 | 方角色块露在胶囊圆角外面 |
| 把底栏挪出 `bottomBar` slot | tab 层内容被胶囊压住（见 §二） |
| 把 `ContinuousCapsule` 引进来 | 为一个肉眼看不出的形状差引一个库 |

## 六、明确不做的

| 项 | 为什么 |
|---|---|
| 液态玻璃 | 用户明确说不做；见 §一 |
| 指示器跟手拖动 | 用户明确说不做 |
| 底栏跟随二级页收放的位移动画 | 独立课题，要先解决「底栏高度变化会让 `inner` 跳」（`tab-pager-navigation.md` 已列为未做） |
| 半透明 / 透明底 | 没有玻璃就没有东西可透 —— 半透明只会让胶囊后面的内容糊成一片 |

## 七、验证

```bash
# 只编 debug
./gradlew assembleDebug testDebugUnitTest
```

`PaletteContrastTest` 应全绿：本次用的是 M3 按构造配对的
`secondaryContainer` / `onSecondaryContainer`。若它变红，说明有人把选中色改回了 `primary`。

真机：

| 场景 | 通过的样子 | 失败的样子 |
|---|---|---|
| 底栏外形 | 一条浮起的胶囊，左右离屏边 16dp、离底边 12dp，**在系统导航栏之上** | 贴屏底 / 被手势条压住 → `navigationBarsPadding()` 漏了 |
| 离底边的距离 | 约 12dp（+ 系统导航栏那一段） | 明显偏高 → 与 `contentWindowInsets` 重复计算了（见 §二） |
| 与内容的分隔 | 深色下比页面底**亮**，周围一圈细描边 | 看不出边界 → 描边没加 / 颜色取错槽位 |
| 选中态 | 背景一块 `secondaryContainer` 胶囊，图标/文字 `onSecondaryContainer` | 文字发灰看不清 → 用了 `primary` |
| 切 tab | 指示器**滑**过去，不硬跳；页面仍是原来的横扫动画 | 瞬间跳 → 动画没接 |
| 深色 + 换配色 | 指示器跟着种子色变，可读 | 不跟着变 → 用了中性族槽位 |
| tab 层内容 | 列表/网格滑到底时**最后一项不被压住** | 被压住 → `inner.bottom` 没把留白算进去 |
| 进二级页 | 底栏消失（仍是硬切）；**内容不跳** | 抽动一下 → 双重 inset |
| 系统字号调大 | 图标 + 文字仍放得下 | 文字被裁/换行 → 调 `NavBarHeight` 或去掉文字 |
| 阅读器 | 全屏纯黑，底栏不出现 | 底栏浮在阅读器上 |
