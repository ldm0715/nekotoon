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
fun workSafeImageModel(data: Any?): Any? {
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

### ⚠️ 有的默认值是「危险」的 —— `LocalContentColor`

上面那条规则，**Compose 自己有一条没做到**：

```kotlin
val LocalContentColor = compositionLocalOf { Color.Black }
```

`MaterialTheme` **不提供**它 —— 只给 `colorScheme` / `shapes` / `typography`。
提供 `LocalContentColor` 的只有 `Surface`（`Scaffold` 内部也是靠一层 `Surface`）。

所以只要某个子树**不在任何 `Surface` 里**，里面所有

- 没写 `color` 的 `Text`
- 没写 `tint` 的 `Icon`
- `IconButton`（它的 `iconButtonColors()` 默认 `contentColor` **就是** `LocalContentColor.current`）

都会渲染成**纯黑**。浅色底上看不出任何异常，深色底上直接看不见 ——
**一个只在暗色模式下暴露的坑**。

注意 `Surface` 也不是万能的：只有当它的 `color` **恰好全等于** `colorScheme` 里某个色时，
`contentColorFor()` 才能解析出对应的 `on*`。传 `Color.Transparent`、
传自定义色、或者传主题色 `.copy(alpha = …)`，都会解析失败并**回落给
`LocalContentColor`** —— 于是又掉进上面的坑。

两条推论：

- **自己定义的 `CompositionLocal`，默认值按上面那条规则选。**
  这条踩的就是反面教材：默认值选成了"最危险的那一侧"。
- **在应用的根上放一层 `Surface`**（本项目放在 `WnacgReaderTheme` 里），
  让"不在任何 Surface 里"这种情况压根不存在。

完整案例见 [`../changes/secondary-page-content-color.md`](../changes/secondary-page-content-color.md)。

---

## 八、★ 组件不一定听你的主题

M3 的组件不是直接读 `MaterialTheme` 来决定长相的，而是读**设计 token**，
再由 token 映射回你的主题。这个映射**不是全覆盖**：

```
你写的 MaterialTheme(shapes = ...)
        ↓
ShapesKt.fromToken(你的 Shapes, CornerMedium) → 你的 shapes.medium   ✓ 听你的
ShapesKt.fromToken(你的 Shapes, CornerFull)   → CircleShape          ✗ 硬编码，不看主题
```

**后果**：改完 `Shapes` / `colorScheme`，有的组件跟着变，有的纹丝不动。
更麻烦的是**同一个组件的不同状态可能读不同的 token**。

### 实测踩到的五处

| 组件 | 不听主题的部分 | 后果 |
|---|---|---|
| `Button` / `OutlinedButton` / `TextButton` | 形状是 `CornerFull` → 硬编码 `CircleShape` | 改 `Shapes` 对按钮完全无效，永远是胶囊 |
| **同上，按下态** | 形状读 `Shapes.small` | 改了 `small` 之后，按钮**一按下去会从胶囊突变成圆角矩形** |
| `SegmentedButton` | 形状是 `CornerFull` | 分段控件永远是胶囊 |
| `Tab` | `unselectedContentColor` 的默认值**就是** `selectedContentColor` | 几个 tab 的标签全是一个颜色，看不出选中哪个 |
| `NavigationBar` | `tonalElevation` 默认 3dp，会把 `surfaceTint`（= primary）叠上去 | 底栏被染上一层主色调 |

`Tab` 那条尤其阴 —— 两个参数的默认值互相引用，光看函数签名看不出来。
`Button` 那条也阴 —— 静止态和按下态读两个不同的 token，改圆角时只想到静止态就会漏。

### 怎么查

**别猜，也别只信文档 —— 反编译你现在实际装的那个版本**
（方法见 [12 · 反编译看你用的库到底是什么样](12-testing-debugging.md)）：

```bash
unzip -o material3.aar classes.jar

# 看某个组件读哪些 token
javap -p -c -classpath classes.jar androidx.compose.material3.tokens.ButtonSmallTokens
#   ContainerShapeRound   = ShapeKeyTokens.CornerFull
#   PressedContainerShape = ShapeKeyTokens.CornerSmall   ← 按下态读 Shapes.small！

# 看 token 映射到什么
javap -p -c -classpath classes.jar androidx.compose.material3.ShapesKt | grep -A40 fromToken
```

`tokens/` 目录下每个组件都有一个 `XxxTokens` 类，字段名就是它的 token。
这是**唯一可信的答案来源** —— 文档会过时，你装的这个版本不会。

### 应对

1. **形状/颜色和主题对不上的组件，包一层自己的组件**，把 `shape` / `colors` 显式传死，
   别在页面里裸用。本项目 `ui/common/Buttons.kt` 存在的**唯一**理由就是这个。
2. **改了 token 要连带检查它的所有消费者**，包括那些"看不到"的（比如按下态）。
   本项目把 `Shapes.small` 从 12dp 改成 6dp 时，同批转换了 9 处 `Button`/`OutlinedButton` ——
   不换的话，用户每次按按钮都会看到形状跳变。

---

## 九、本项目的主题文件

```
ui/theme/
├── Colors.kt    色值常量
├── Shape.kt     AppShapes（命名 token）+ 映射到 M3 的 Shapes 槽位
├── Spacing.kt   间距阶梯
├── Type.kt      排版（只改 letterSpacing + 标题字重）
└── Theme.kt     接线：colorScheme / shapes / typography + 根上那层 Surface
```

**分成五个文件而不是一个 `Tokens.kt`**：这四类的变化频率和审查方式不同 ——
颜色要对着对比度核、圆角要对着 M3 槽位核（见上一节）、间距要对着网格算式核、
字号要对着中文排版核。分开之后每次改动的 diff 天然按关注点分开。

### ⚠️ 许可提示

配色取值来自 [OpenMinis](https://github.com/OpenMinis/OpenMinis)，它是 **GPL-3.0**。
本项目复用的是**设计取值**（色值、圆角尺度），文件结构是自己写的并注明了出处。

严格讲 GPL 是否传染取决于怎么定性这次复用。若要完全规避，要么把本项目也按
GPL-3.0 发布，要么自行取一套相近但不同的色值。

---

## 十、本项目里的位置

| 文件 | 看什么 |
|---|---|
| `ui/theme/Colors.kt` | 色值常量、分组卡片的配色思路、**颜色职责表** |
| `ui/theme/Shape.kt` | 命名圆角 token、映射到 M3 槽位、`CornerFull` 的说明 |
| `ui/theme/Spacing.kt` | 间距阶梯，以及为什么用普通 `object` 而不是 `CompositionLocal` |
| `ui/theme/Type.kt` | 中文字距归零、为什么**不**钉 `fontFamily` |
| `ui/theme/Theme.kt` | 接线，以及根上那层 `Surface` —— 全 App `LocalContentColor` 的唯一来源 |
| `ui/common/Buttons.kt` | 因为 `CornerFull` 而不得不用包装件的例子 |
| `ui/common/WorkSafe.kt` | `CompositionLocal` 的完整例子 |
| `MainActivity.kt` | 主题模式解析（跟随系统 / 暗色 / 亮色） |
| `res/values{,-night}/themes.xml` | 窗口底色与 Compose 主题对齐 |

## 延伸

- [Material 3 配色系统](https://m3.material.io/styles/color/system/overview)
- [Compose 主题](https://developer.android.com/develop/ui/compose/designsystems/material3)
- [CompositionLocal 什么时候该用](https://developer.android.com/develop/ui/compose/compositionlocal)
