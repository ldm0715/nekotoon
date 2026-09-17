# 04 · 主题与 Material 3

> 怎么让整个应用「看起来是一套东西」，而不是每页各写各的颜色。

## 一、Material 3 是什么

**Material 3（M3）** 是谷歌的设计系统，Compose 里的 `androidx.compose.material3`
包实现了它：一整套组件（Button、Card、Chip…）+ 一套**配色规则**。

核心思想是：**组件不写死颜色，而是从「主题」里按语义取名。**

```kotlin
// ❌ 写死颜色 —— 换主题、切深色就全乱
Text("标题", color = Color(0xFF333333))
Surface(color = Color.White) { ... }

// ✅ 按语义取色 —— 主题变了自动跟着变
Text("标题", color = MaterialTheme.colorScheme.onSurface)
Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) { ... }
```

`MaterialTheme` 里有三样东西：

```kotlin
MaterialTheme.colorScheme     // 配色
MaterialTheme.shapes          // 圆角
MaterialTheme.typography      // 字体
```

---

## 二、`ColorScheme` 的命名规则

M3 的颜色不是「红黄蓝」，而是**按用途命名**的。理解命名规则比背名字有用：

### 基本对

```
primary          / onPrimary           主色 / 主色上的文字
secondary        / onSecondary         次要色
tertiary         / onTertiary          点缀色
error            / onError             错误
```

**`onXxx` 的意思是「画在 Xxx 上的内容（文字、图标）应该用什么颜色」** ——
它保证对比度足够。

```kotlin
Surface(color = colorScheme.primary) {
    Text("文字", color = colorScheme.onPrimary)   // 自动和背景有足够对比
}
```

### 容器对

```
primaryContainer / onPrimaryContainer
```

「容器色」是主色的淡版本，用来画不那麼抢眼的色块（比如选中的 chip 背景）。

### Surface 家族

这是最容易晕的一组：

```
surface                  页面/组件的默认底色
surfaceVariant           变体表面（见下面的坑）
surfaceContainerLowest   最低层
surfaceContainerLow      低层
surfaceContainer         标准层
surfaceContainerHigh     高层
surfaceContainerHighest  最高层
```

**它们是「同一块表面，靠明度差分层」** —— 从 Lowest 到 Highest 越来越亮
（深色模式下则越来越亮/越浅）。

M3 组件默认用哪一层是规定好的，比如：

| 组件 | 默认用 |
|---|---|
| `Card`、`NavigationBar` | `surfaceContainer` |
| `BottomSheet` | `surfaceContainerLow` |
| `Dialog` | `surfaceContainerHigh` |

---

## 三、★ 本项目的关键手法：覆盖 `surfaceVariant`

本项目移植了 OpenMinis 的一套 **iOS 系统分组卡片**风格，核心是：

> 页面底色用灰色，卡片用白色，**靠明度差分层次，不用阴影**。

实现方式就是覆盖 M3 的默认映射：

```kotlin
// 本项目 ui/theme/Theme.kt（有删减）
private val LightColors = lightColorScheme(
    background = GroupedBg,          // #F2F2F7  灰底页面
    surface = GroupedBg,

    surfaceVariant = GroupedCard,    // #FFFFFF  ← 关键
    onSurfaceVariant = OnSurfaceVariantLight,

    surfaceContainerLowest = GroupedBg,
    surfaceContainerLow = GroupedCard,         // 卡片用这一层 → 白
    surfaceContainer = GroupedCard,
    surfaceContainerHigh = GroupedCardElevated,
    surfaceContainerHighest = GroupedCardElevated,
)
```

**为什么必须覆盖 `surfaceVariant`？**

M3 默认会给这些「表面」色**掺一点 primary 的色调**，让整体有品牌感。
但这个项目的 primary 是蓝色 —— 不覆盖的话，所有卡片都会泛蓝，
就不是「白卡片压在灰底上」那个味道了。

### ⚠️ 覆盖之后的连带影响

**`surfaceVariant` 现在等于卡片色了**，所以不能再拿它当「占位/次要区域」的底色。

本项目就踩了这个：

```kotlin
// ❌ 浅色模式下 surfaceVariant 是白色，图片占位会看不见
Surface(color = colorScheme.surfaceVariant) { AsyncImage(...) }

// ✅ 改用 outlineVariant（#D1D1D6 浅灰），这才是合适的占位色
Surface(color = colorScheme.outlineVariant) { AsyncImage(...) }
```

> **教训**：覆盖主题色时，一定要把所有用到那个色的地方都过一遍。

---

## 四、`Shapes` —— 圆角

```kotlin
private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),   // DropdownMenu、TextField
    small = RoundedCornerShape(12.dp),        // Chip
    medium = RoundedCornerShape(20.dp),       // Card、Snackbar
    large = RoundedCornerShape(24.dp),        // NavigationDrawer
    extraLarge = RoundedCornerShape(28.dp),   // Dialog、BottomSheet
)
```

用法：

```kotlin
Surface(shape = MaterialTheme.shapes.medium) { ... }
```

**大圆角是这套观感的一半** —— 同样的颜色配小圆角，感觉完全不同。

---

## 五、深色主题

### 基本做法：准备两套配色，按条件选

```kotlin
@Composable
fun WnacgReaderTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        shapes = AppShapes,
        content = content,
    )
}
```

写成 `@Composable` 函数并让它**包住内容**（`content: @Composable () -> Unit`），
是标准的「主题提供者」写法。

### 深色不是把浅色反过来 ★

深色模式下需要**单独调**，不能靠计算。本项目 Dark 配色里几个刻意的选择：

| | 浅色 | 深色 | 为什么 |
|---|---|---|---|
| 页面底 | `#F2F2F7` 灰 | `#000000` 纯黑 | OLED 省电、也是 iOS 的深色分组底色 |
| 卡片 | `#FFFFFF` | `#1C1C1E` | 比页面**亮**，靠这个分层 |
| 强调色 | `#528AD2` | `#6A94CE` | 深底上要稍微提亮，否则对比不够 |

> 注意深色下「卡片比页面亮」，浅色下也是「卡片比页面亮」（白 vs 灰）。
> **分层方向是一致的** —— 都是卡片更亮。

### 用 `@Preview` 同时看两种

```kotlin
@Preview(uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun PreviewDark() {
    WnacgReaderTheme(darkTheme = true) { MyScreen() }
}
```

---

## 六、动态取色（Material You）以及为什么本项目关了它

Android 12+ 提供了 **动态取色**：从用户壁纸里提取颜色，生成整套配色。

```kotlin
// 打开方式（本项目没有采用）
val colorScheme = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
    if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
} else {
    if (darkTheme) DarkColors else LightColors
}
```

**本项目刻意不用。** 理由：

> 这套配色是有明确取向的 —— 降饱和蓝 + 中性分组底。
> 动态取色会把它**整个覆盖掉**，开了就等于没做这套主题。

**什么时候该用动态取色**：如果你的设计本来就是「跟着系统走」的中性风格，
动态取色能让应用和用户的壁纸融为一体，是加分项。

**什么时候不该用**：设计有明确的品牌色或风格取向时。

---

## 七、`CompositionLocal` —— 跨层级传值

### 问题

假设有一个「工作场合模式」的值（正常 / 马赛克 / 不出图），**几乎所有图片组件都需要它**。
一层层往下传参数会很痛苦：

```kotlin
HomeScreen(mode) → RecommendPane(mode) → AlbumGrid(mode) → AlbumCard(mode) → AsyncImage(mode)
```

### 解法

`CompositionLocal` 是 Compose 的「**隐式向下传递**」机制：

```kotlin
// 1. 定义（本项目 ui/common/WorkSafe.kt）
val LocalWorkMode = compositionLocalOf { WorkMode.MOSAIC }   // 括号里是默认值

// 2. 在某个高层提供
CompositionLocalProvider(LocalWorkMode provides workMode) {
    Scaffold { ... }        // 这一整棵子树里都能读到
}

// 3. 任意深处读取，不用改中间任何函数的签名
@Composable
fun workSafeImageModel(url: String?): Any? {
    val mode = LocalWorkMode.current
    ...
}
```

### 什么时候该用 ★

**用**：

- 主题相关（颜色、形状、字体 —— `MaterialTheme` 本身就是几个 CompositionLocal）
- 全局的、几乎每个组件都需要的配置（本项目的工作场合模式）
- Android 平台对象（`LocalContext`、`LocalDensity`）

**不要用**：

- 业务数据。业务数据应该显式传参或用 ViewModel，否则数据来源变得难以追踪
- 只在两三层之间传的值 —— 直接传参更清楚

### 默认值的选择有讲究

```kotlin
val LocalWorkMode = compositionLocalOf { WorkMode.MOSAIC }
```

本项目默认值是 **MOSAIC（糊掉）而不是 OFF（正常）**：

> 万一哪处忘了 `provide`，宁可糊掉也不要先亮出一屏 18+ 原图。

**默认值应该选「错的那一侧也不危险」的那个。**

---

## 八、本项目的主题文件

```
ui/theme/
├── Colors.kt    色值常量 —— 从 OpenMinis 移植，带出处与许可说明
└── Theme.kt     LightColors / DarkColors / AppShapes / WnacgReaderTheme
```

### ⚠️ 许可提示

配色取值来自 [OpenMinis](https://github.com/OpenMinis/OpenMinis)，它是 **GPL-3.0**。
本项目复用的是**设计取值**（色值、圆角尺度），文件结构是自己写的并注明了出处。

严格讲 GPL 是否传染取决于怎么定性这次复用。若要完全规避，要么把本项目也按
GPL-3.0 发布，要么自行取一套相近但不同的色值。

---

## 九、本项目里的位置

| 文件 | 看什么 |
|---|---|
| `ui/theme/Colors.kt` | 色值常量、分组卡片的配色思路 |
| `ui/theme/Theme.kt` | ColorScheme 覆盖、`Shapes`、主题函数、为什么关掉动态取色 |
| `ui/common/WorkSafe.kt` | `CompositionLocal` 的完整例子 |
| `MainActivity.kt` | 主题模式解析（跟随系统 / 暗色 / 亮色） |
| `res/values{,-night}/themes.xml` | 窗口底色与 Compose 主题对齐 |

## 延伸

- [Material 3 配色系统](https://m3.material.io/styles/color/system/overview)
- [Compose 主题](https://developer.android.com/develop/ui/compose/designsystems/material3)
- [CompositionLocal 什么时候该用](https://developer.android.com/develop/ui/compose/compositionlocal)
