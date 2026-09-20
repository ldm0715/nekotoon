# 首页 M3 重构：推荐 / 分类 / 排行

> 2026-09-20。设置页在 `2d0075f` / `21d4f2b` / `00fbcdf` 三个 commit 里已经完成
> M3 Expressive 改造，首页是最后一块没跟上的地方 —— 同一个 App 里并存两套组件语言。
> 本文记「为什么这么选」和「别踩回去」，页面语言总纲见 [`ui-refresh.md`](ui-refresh.md)。

## 一、起因

用户的原话：「推荐、分类、排行这三者的样式明显不是 material3 的风格，搜索按钮也是一样」。
逐条核实，首页上确实还有四件 M2 时代的自绘件：

| 位置 | 改造前 | 问题 |
|---|---|---|
| 顶部搜索入口 | `BarButton`：10dp 圆角的假输入框，`surfaceContainerLow` 底 | 既不是 M3 搜索框的形状，也不是它的容器槽位 |
| 推荐页每个分组 | `Column`+`Row` 手搭的 2×2 网格 | 一组占掉整屏高度，一屏看不到第二个分组 |
| 分类 / 排行工具栏 | 自绘的胶囊 `ChipButton` | 不是 M3 组件 |
| 区块标题行右侧「更多 →」 | `AppTextButton` | 组件本身没问题（最终**保留**）。但它的右边距和页面边距叠了一层，看着不贴边；且中途一度被删掉、换成横向行末位的一张卡片 —— 那一版退回来了，见「被否掉的方案」6 |

## 二、做了什么

### 1. 搜索入口 → M3 搜索框的 token

`BarButton` 换成 `SearchEntry`，形状 / 底色 / 高度**直接取 M3 搜索框自己的取值**：
`SearchBarDefaults.inputFieldShape`（整胶囊 `CornerFull`）、
`colorScheme.surfaceContainerHigh`、`SearchBarDefaults.InputFieldHeight`。

**没有直接用 `SearchBar` / `SearchBarDefaults.InputField`**，理由见下面「被否掉的方案」。

⚠️ 形状**故意不取 `AppShapes`**：项目那套圆角阶梯是「越小越方」（标签 6 / 卡片 12 / 弹层 20），
里面没有「整胶囊」这一档，硬套会让搜索框看着像个别的东西。

### 2. tab 切换条 → **保持 `PrimaryTabRow`，并与书架逐字对齐**

tab 切换条**没有换组件**。核实过一件事：原来的 `PrimaryTabRow` **本来就是 M3 的**
—— 被废弃的是旧的 `TabRow`，`PrimaryTabRow` 正是它的 M3 替代。所以「不像 M3」这个
感觉不来自这里。

真正修的是**与书架的错位**：两页是同一层级的同类控件，首页改完之后曾经一个用
`SecondaryTabRow`（胶囊指示器）、书架还是 `PrimaryTabRow`（细下划线），
同一种东西两种长相。现在两页都传同样的 `divider = {}` +
`containerColor = colorScheme.background`。

⚠️ `divider = {}` 和两个 `contentColor` 照旧必须显式传，理由见「别踩回去」。
`containerColor` 也不能省 —— 虽然默认值 `surface` 在本项目的 `remapNeutrals` 下
与 `background` 同档，但显式传才与书架对齐，且不依赖那个巧合。

### 3. 推荐页 → 横向卡片行

```
改造前                              改造后
┌──────────────────────┐            ┌──────────────────────┐
│ ▍最新更新     更多 → │            │ ▍最新更新      更多 →│
│ ┌────┐ ┌────┐        │            │ ┌──┐┌──┐┌──┐┌─╌╌     │
│ └────┘ └────┘        │            │ └──┘└──┘└──┘└─╌╌     │
│ ┌────┐ ┌────┐        │            │ ▍同人誌        更多 →│
│ └────┘ └────┘        │            │ ┌──┐┌──┐┌──┐┌─╌╌     │
│ ▍同人誌（要下滑）    │            │ ...                   │
└──────────────────────┘            └──────────────────────┘
```

- 每行 **6 张**作品卡，`LazyRow` 横向滑动。
- 卡片宽 `Sizes.CardRow`（140dp），一屏露出约 2.5 张 —— **露那半张就是「还能往右滑」的提示**。
  高度不另给，`AlbumCard` 外层自带 `aspectRatio(Sizes.CoverAspect)`。
- **跳分类的入口是区块标题行右侧那个「更多 →」按钮**（`AppTextButton`），
  走原来那套 `onMore(section)` → `pendingCateId` → 切到分类 tab 并选中该组的 `cate_id`。
  末位**没有**「查看更多」卡片 —— 那一版做过又退回来了，见「被否掉的方案」6。
- 数量不足 6 张时**不补占位** —— 横向行按内容排布
  （原来的网格必须补 `Spacer(weight(1f))`，否则最后一行会被拉变形，横向行没有这个问题）。

#### 「更多 →」的右边距：单独去掉按钮那一份

`SectionHeader` 自带左右各 `Spacing.lg`(16dp)，而 `AppTextButton` 里包的 M3 `TextButton`
**又自带左右各 12dp 的 `contentPadding`** —— 两份叠起来，箭头右缘落在距屏幕 **28dp** 处，
比下面卡片行的 16dp 多缩进一圈，看着就是不贴边（用户当场报的）。

修法：`AppTextButton` 新增 `contentPadding` 参数（**默认值仍是 M3 原样**，
另外 8 个调用点一个像素没动），首页这一处传
`PaddingValues(start = Spacing.md, end = 0.dp)` —— **只去掉右边那一份**，
左边保留（文字与图标之间要有呼吸）。

于是这三样东西的右/左缘落在同一条 16dp 竖线上：
区块标题的左侧竖线、卡片行的 `contentPadding`、以及「更多」箭头。

### 4. 分类 / 排行筛选控件 → M3 `FilterChip`

> ⚠️ **2026-09-21 更新：`filterStyle` 开关和自绘的 `ChipButton` 都已删除。**
> 当时只允许动分类 / 排行两页，所以留了个开关让书架 / 搜索页走旧路径；
> 后来书架收藏列也加了筛选，「同一个筛选两副长相」就露出来了 ——
> 现在是 **M3 `FilterChip` 一条路径**。见
> [`shelf-and-downloads-polish.md`](shelf-and-downloads-polish.md) §六。
> 下面这段描述的是当时的过渡做法。

`ListToolbar` 新增 `filterStyle` 参数 + `enum class FilterStyle { Compact, Material }`，
**默认 `Compact`**。分类 / 排行传 `Material`，搜索页 / 书架页一个字符没改。

两种形态的**选中色是同一个 token**（`secondaryContainer`），所以「筛选条件生效中」
在全 App 仍是同一副长相。唯一可见的差别是未选中态：`FilterChip` 是
`outlineVariant` 描边 + 透明底，`ChipButton` 是 `surfaceContainerLow` 实心底。

## 三、被否掉的方案

### 1. M3 `Carousel` 而不是 `LazyRow`

`material3 1.5.0-alpha28` 里 `androidx.compose.material3.carousel` 是齐的
（`Carousel` / `CarouselState` / `CarouselPageSize` / `KeylineList` / `CarouselItemScope`），
自带吸附对齐和露边视差，是这个需求的「官方答案」。

**没选它**：那套 keyline API 太新、文档极少，而且 alpha 之间改过（`preferredItemWidth`
换成了 `CarouselPageSize`），拿它换来的只有吸附动画。要的只是「一排等宽卡片 + 能横滑」，
`LazyRow` 够用且零 alpha 风险。**如果以后真机上觉得横滑手感不够「M3」，这里是第一顺位。**

### 2. 直接用 `SearchBar` / `SearchBarDefaults.InputField`

两个理由，任一条都够：

1. **语义对冲。** 这两套 API 的前提是**就地展开**（点击 → `expanded = true` → 同屏弹结果层），
   而首页刻意不展开 —— 搜索页有联想词和结果列表，内联展开会把三个 tab 挤没。
   alpha28 里唯一还推荐用的组合是 `SearchBar` + `SearchBarState` + `ExpandedFullScreenSearchBar`，
   一次都用不上。
2. **alpha28 把这套标成 deprecated 了。** 编译实测两条弃用警告：
   *"Use SearchBar with SearchBarState, and ExpandedFullScreenSearchBar or ExpandedDockedSearchBar
   to display results."* 把 `expanded` 钉死为 `false` 也能跑，但走的是弃用重载。

改成「用它的 token 画一个可点 `Surface`」之后，观感与真的 `InputField` 收起态一致
（那三样取值就是它自己的），同时不背弃用 API、不碰展开状态机，
连「点一下会不会弹键盘」这个未知数一并消掉了。

### 3. ~~把 `ChipButton` 直接换成 `FilterChip`~~ —— **后来还是这么做了**

当时的顾虑是 `ChipButton` 还被下载页的「全部开始 / 全部暂停」用着，
全量替换会波及范围外的页面，所以加参数而不是换组件。

⚠️ **这两个前提后来都不成立了**：下载页那两个按钮本身用错了组件
（借的是筛选控件的壳，见 [`shelf-and-downloads-polish.md`](shelf-and-downloads-polish.md) §三），
已经被换成真正的 `PrimaryButton` / `TonalButton`；书架收藏列也加了筛选。
于是 `ChipButton` 的调用点只剩 `ListToolbar` 自己 ——
**2026-09-21 整个删掉了**，筛选只剩 M3 `FilterChip` 一条路径。

### 4. `SecondaryTabRow`（选中标签背后一块胶囊）★ 试过，退回了

改完真机看过，用户反馈「不如换成三段胶囊」。核实之后退回 `PrimaryTabRow`，两个理由：

1. **和上面那条搜索框撞了。** 搜索框是**整胶囊**、56dp；`SecondaryTabRow` 的指示器
   也是块胶囊、横贯整屏。两个圆润形状同尺寸垂直叠着、中间只隔 8dp，
   读起来像两条重复的横杠。细下划线才和搜索框拉得开层级。
2. **和书架不一致。** 书架是同一层级的同类控件，用的是 `PrimaryTabRow`。
   首页改成胶囊之后，同一种东西在同一 App 里有了两种长相。

⚠️ 顺带核实掉一条误解：**原来的 `PrimaryTabRow` 本来就是 M3 组件**。
被废弃的是旧的 `TabRow`，`PrimaryTabRow` 正是它的 M3 替代 ——
「不像 M3」这个感觉不来自指示器的形状。**不要再为了「更 M3」去换指示器形状。**

### 5. `CapsuleSegmentedButton`（三段胶囊）★ 提过，否掉

看起来最「Expressive」，也是 AVBox 同款，但有三条硬伤：

1. **和滑动手势脱节。** 首页这三个 tab 是**可以左右滑的**（内层 pager 是全 App 唯一
   接横向手势的那层）。tab 条的指示器**跟着手指走**；`CapsuleSegmentedButton` 是按
   `selectedValue` 切的，滑动时高亮会**卡在旧的那一段不动**，过了一半才整块跳过去。
2. **同一个组件两种含义。** `CapsuleSegmentedButton` 在本 App 已经固定表示
   「**选一个选项**」（设置页主题模式的「主题模式 / 自定义主题」那一组）。
   拿来当页面导航会让它的语义分叉。
3. 同样有上面第 4 条那样的「和书架不一致」问题，且要修就得连书架一起改（范围外）。

### 6. 横向行末位的「查看更多」卡片 ★ 做过，退回了

第一版把「更多」入口做成横向行**末位**的一张卡片（与作品卡同宽同高、`secondaryContainer`
底、居中一个 `ArrowForward` + 「查看更多」）。真机上退回，两条理由：

1. **点了要点两次才跳转。** 写法用的是 M3 的 `Surface(onClick = …)` 重载 ——
   换成和 `AlbumCard` 一样的「普通 `Surface` + `clip().clickable()`」之后就好了
   （这才是全 App「列表里的可点卡片」的统一样板）。
   ⚠️ **新加可点卡片时照 `AlbumCard` 的写法抄，别用 `Surface(onClick = …)`。**
2. **发现性反而更差。** 得先横滑过 6 张卡才看得到那个入口，
   而标题行右侧的「更多 →」是一步可达、且**一直可见**的。
   这是最终退回它的决定性理由。

顺带被否掉的还有第三种提法：**「滑到最后一张后松手自动跳转」**。不做，理由：
把「滚动」和「导航」两个意图绑死了（滑到最右只是想看第 6 张，松手却被弹走，
而返回键在这个 App 的语义是「非首页 tab → 滑回首页」，上下文直接丢）；
甩到底时惯性未停、松手判定容易误触发；
**TalkBack / 手写笔 / 外接鼠标用户不会「滑到底松手」**，等于这个入口对他们不存在。

## 四、明确没动的

| 项 | 为什么 |
|---|---|
| `AlbumCard` / `AlbumCover` | 用户明确排除；且 `WorkSafeGuardTest` 是源码扫描，动封面要连带过守卫 |
| `SectionHeader` 的 3dp 主色竖线 | 项目自己的「区块标题」语言，且**搜索页也在用** |
| `PullToRefreshBox` / `StateViews` | 已经是 M3 组件；后者被书架 / 下载 / 搜索共用 |
| `RecommendPane` 的 `PullToRefreshBox` + `LazyColumn` 骨架 | 三态分支与滚动保活都在这里，本次只换 item 内容 |
| `DEFAULT_COLUMNS`（值仍是 2） | 推荐页不再用它，但分类 / 排行 / 搜索 / 书架四处仍在用 |

## 五、别踩回去

1. **推荐页的 `LazyRow` 必须挂 `Modifier.isolateHorizontalScroll()`。**
   首页的页内 tab 是全 App 唯一接横向手势的 pager，横向子块滚到头的剩余位移会经
   **嵌套滚动**传给外层 —— 表现是「滑到最后一张，页面自己翻到了分类」。
   这是该修饰符的第二个调用点（第一个是书架收藏页的分组条），完整推导见
   [`inner-tab-swipe.md`](inner-tab-swipe.md) 与 `GestureIsolation.kt` 的 KDoc。
2. **`divider = {}` 不能省**（`PrimaryTabRow` 默认画一条通栏 `HorizontalDivider`）。
3. **`Tab` 的 `selectedContentColor` / `unselectedContentColor` 必须显式传** ——
   默认两者相同，三个标签会全是一个颜色。
4. ~~`FilterStyle` 的默认值必须留在 `Compact`。~~ **该开关已于 2026-09-21 删除** ——
   现在只有一个 `FilterChip` 实现，没有默认值可选。
5. **`RecommendPane` 的 `rememberLazyListState()` 必须声明在任何提前返回之前**，别挪回分支里。
6. **推荐页横向行末位不要再加卡片。** 那张「查看更多」卡片试过、退回了，
   理由见「被否掉的方案」6。真要加可点卡片，高度靠 `aspectRatio(Sizes.CoverAspect)`
   跟作品卡对齐，不要写死高度。
7. **搜索入口的形状不取 `AppShapes`**（`SearchBarDefaults.inputFieldShape` 是整胶囊），
   也不要为了「统一」把它改成 `AppShapes.Button` 的 10dp。
8. **别给 `FilterChip` 的 label 加 `weight`** —— 带权重的 `Row` 在宽度有界时会撑满整行。
9. **首页的 tab 条保持 `PrimaryTabRow`，且那三行参数与 `ShelfScreen` 逐字一致。**
   换指示器形状（`SecondaryTabRow`）或换组件（胶囊分段）都试过，理由见「被否掉的方案」4 / 5。
10. **顶部这几处间距是一套单调递增的节奏，别单独改某一处**：
    搜索框→tab 12dp（`Spacing.md`）< tab→首组标题 16dp（`Spacing.lg`）
    < 组标题→卡片行 12dp（`Spacing.md`）< 组与组 24dp（`Spacing.xl`）。
    其中「搜索框下边 12 / 上边 8」是**刻意不对称**的 —— 下面紧挨着 tab 条。
11. **列表里的可点卡片不要用 `Surface(onClick = …)`。** 那个重载实测**要点击两次**
    才触发。照 `AlbumCard` / `FavoriteGroupBar.GroupFilterChip` 的样板写：
    不带 `onClick` 的 `Surface` 自己挂手势，`clip(shape)` 在 `clickable` **之前**。
12. **推荐页跳分类的入口只有区块标题行那个「更多 →」，别再往横向行末位塞卡片。**
    发现性更差，理由见「被否掉的方案」6。
13. **给 `AppTextButton` 传 `contentPadding` 时要**只去掉该去的那一侧**。**
    它在 `SectionHeader` 里之所以要传，是因为页面已经有 16dp 边距、按钮自带 12dp 会叠成两层；
    左边那份要留着。**默认值不要改** —— 另外 8 个调用点（清空 / 取消 / 重试 / 展开…）
    都依赖 M3 原值。

## 六、验证

- `./gradlew assembleDebug testDebugUnitTest` 全绿（含 `WorkSafeGuardTest`：
  `AsyncImage` 白名单 + 渲染 `xxx.title` 必须调 `maskedTitle`。本次不改封面，它没被动到）。
- 真机待确认（**功能对不对看 debug 就够；要验手感 / 掉帧才编 release**）：

| 场景 | 通过的样子 | 失败的样子 |
|---|---|---|
| 推荐页横滑到底 | 停在最后一张作品卡上，**页面不翻到分类 tab** | 翻走了 → `isolateHorizontalScroll()` 没挂 |
| 点某组的「更多 →」 | 切到分类 tab，且**已选中该区块的分类** | 停在「全部分類」→ `pendingCateId` 没消费 |
| 「更多 →」的右缘 | 与卡片行右边距、区块标题左竖线**同一条 16dp 竖线** | 多缩进一圈 → `contentPadding` 的 `end` 没给 0 |
| 横滑路过分类页 | logcat `tag=Http` **不出现** `act=category_tree` | 出现 → `TabPager` 的中间页拦截失效 |
| 三 tab 切换 | 选中标签下一条主色细线，未选中是弱色文字；**与书架的 tab 条长得一样** | 三个标签一个颜色 → 两个 `contentColor` 没传 |
| tab 条底部 | **没有**横穿整屏的分割线 | 有一条细线 → `divider = {}` 漏了 |
| 分类 / 排行工具栏 | 描边胶囊 chip，选中后变 `secondaryContainer` 且无描边 | 还是自绘胶囊 → `filterStyle` 没传 |
| 搜索页 / 书架页 | 工具栏**与改造前完全一致** | 变成了 `FilterChip` → 默认值被动了 |
| 切走再切回首页 | 推荐页滚动位置还在 | 回到顶部 → `remember*` 跑到分支里了 |
| 冷启动 | logcat `tag=Http` 只有一条 `act=home` | 多出 `act=albums` / `act=rank` → `visited` 门禁破了 |
