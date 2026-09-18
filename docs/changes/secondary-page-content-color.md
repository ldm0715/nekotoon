# 二级页的 contentColor 没人给（暗色下大片文字图标发黑）

## 背景

暗色模式下，**二级页**（搜索 / 详情 / 设置子页 / 阅读器）里一大批文字和图标是**纯黑**的，
而页面底色是近黑（`GroupedBgDark` = `#101112`），等于看不见。

最先被注意到的是搜索页：输入关键词后「联想词没有出现」。
实际是**出现了** —— 那个 `Text` 没写 `color`，渲染成纯黑贴在深色底上。
同一个原因还让搜索页右上角的视图切换按钮、详情页的返回箭头、
阅读器的顶栏 / 底部面板一起"消失"。

**亮色下完全看不出异常**：背景是浅的，黑字本来就该是黑的。
这也是它从 `40f2695` 一直活到现在没被发现的原因。

## 根因

`MaterialTheme` 只提供 `colorScheme` / `shapes` / `typography`，
**不提供 `LocalContentColor`** —— 后者的默认值是 Compose 里写死的 `Color.Black`。
提供它的只有 `Surface`（`Scaffold` 内部也是靠一层 `Surface`）。

而 `AppNavHost` 里二级页那一层 `NavHost` 是 `Scaffold` 的**兄弟节点**
（压在它上面，为了让底栏"沉到详情页下面"而不是从上面滑过去 ——
见 [`tab-pager-navigation.md`](tab-pager-navigation.md)），
**不坐在 Scaffold 的 `Surface` 里**。于是整块二级页拿到的 `LocalContentColor` 都是纯黑。

哪些东西吃这个默认值：

| 情况 | 受影响 |
|---|---|
| `Text` / `Icon` **没写** `color` / `tint` | ❌ 回落到 `LocalContentColor` |
| `IconButton` —— `iconButtonColors()` 的默认 `contentColor` **就是** `LocalContentColor.current` | ❌ |
| M3 自带组件（`OutlinedTextField` / `Switch` / `Chip` …） | ✅ 它们直接读 `colorScheme` |
| `Surface(color = 某个主题色)` | ✅ `contentColorFor()` 能解析出对应的 `on*` |
| `Surface(color = 非主题色 / 带 alpha / Color.Transparent)` | ❌ `contentColorFor()` 返回 `Unspecified`，`Surface` 回落给 `LocalContentColor` |

最后一行就是**阅读器的顶栏和底部面板**：它们是
`Surface(color = colorScheme.surfaceContainerHigh.copy(alpha = CHROME_ALPHA))`
—— `.copy(alpha=…)` 之后颜色与主题色不再全等，解析不出 `on*`，于是也让 `LocalContentColor` 决定。
`ui/common/ChipButton` 里那句「Surface 会把 contentColor 解析成对应的 on* 色，
从这里透下去即可」说的正是这个机制，只是它在 alpha 场景下**不成立**。

## 回归来源

`tab-pager-navigation`（`40f2695`）把 NavHost 从 Scaffold 的内容区里挪了出来。
`pageChrome()` 和 `blockTouches()` 都是那次加的 ——
作者当时意识到"二级页的**底色**没人给了"（`PageChrome.kt` 的 KDoc 原话），
但漏了底色的**另一半：contentColor**。

## 改了什么

`ui/theme/Theme.kt`：`WnacgReaderTheme` 在 `MaterialTheme` **里面**补一层 `Surface`，
包住全部 content：

```kotlin
MaterialTheme(colorScheme = …, shapes = …, typography = …) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        content = content,
    )
}
```

## 为什么

### 修在主题这一层，而不是给各处补颜色

否掉的方案：给 `ListToolbar` 的图标、联想词的 `Text`、`AppTopBar` 的返回箭头各写死一个颜色。

那是打地鼠 —— 漏一处就是一屏黑字，而且**下一次新写的裸 `Text` 又会踩**。
真正出错的是"主题没给 contentColor"这一件事，就在给颜色的地方补上。

### 为什么包在 `MaterialTheme` **里面**

写反了会读到**外层默认配色**（`WnacgReaderTheme` 之外那个 `MaterialTheme`），
`background` 就不是 `GroupedBg` 了。`Surface` 必须能读到本项目这套 `colorScheme`。

### 为什么不是只包 NavHost

覆盖面是一样的（二级页和阅读器都在 NavHost 里），但主题层是"颜色从哪来"的唯一定义处：
主题给的不只是色板，还有**底色 + 内容色**。放在这一层，以后谁再引入一层平行结构都不会重演。

### 为什么不让 `pageChrome()` 负责

`pageChrome()` 是 `Modifier` 扩展函数 —— modifier 只能**画**，不能提供 `CompositionLocal`。
要它负责 contentColor 就得改成 `@Composable` 的包装函数，4 个调用点全得改，
收益和现在这一层完全一样。

## 别踩回去

- **不要把 `LocalContentColor` 当成「默认就是对的」。** 默认值是纯黑，只在浅色底上碰巧正确。
- **新增页面层级时确认它在某个 `Surface` 里面。** 一级页面靠 `Scaffold` 自己那层；
  你要是再造一层"压在 Scaffold 上面"的结构，就自己补 `Surface`。
- **非主题色 / 带 alpha 的 `Surface` 不会替你解析 contentColor。**
  这种情况要显式写 `contentColor = …`，别指望 `.copy(alpha=…)` 的那套。
- **别把主题层这层 `Surface` 删掉**，理由不要写成"页面自己会铺底" ——
  `pageChrome()` 铺的是**底色**，这层给的是 **contentColor**，两件事。

## 行为变化

亮色下 `LocalContentColor` 从纯黑 `#000000` 变成 `onBackground`（`OnSurfaceLight`）。
理论上是几乎无差别的近黑色。如果哪里在亮色下看起来颜色变了，回来看这一条。

## 验收清单

**通过的样子：**

1. 系统切到**暗色**，搜索页输入几个字 → 联想词**能看见**（浅色字）。
2. 搜索页右上角的视图切换 / 放大镜图标可见。
3. 详情页顶栏的返回箭头可见。
4. **阅读器**（暗色）顶栏和底部面板的文字图标可见 —— 这两处之前也是黑的。
5. 设置二级页（配色 / 显示级别 / 隐私 / 三个网络页）文字图标正常。
6. 切回**亮色**，以上各处颜色与改动前目视无差别。

**失败的样子：**

- 暗色下仍然黑字黑底 → 那处是被显式写死了 `Color.Black`，
  或者它落在了另一个 `Surface(color = 非主题色)` 里且没传 `contentColor`。
- 亮色下出现浅色字贴在浅底上 → `Surface` 被写到了 `MaterialTheme` **外面**，
  读的是外层默认配色。
- 整个 App 底色变了（不是 `GroupedBg`）→ 同上。
