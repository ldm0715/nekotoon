# 详情页标签块：紧凑胶囊 + 两行截断

标签从 M3 `AssistChip` 换成自绘的 24dp 小胶囊，并把显示限制在两行、超出给「展开」。

```
标签                                     展开
[榎本ひでひら] [全彩] [FullColor]
[空気系☆漢化] [中文] [巨乳] [短篇]
```

## 为什么做

### 行距是「写着 8dp，实际 24dp」

原来的写法是 `FlowRow` 两个方向都 `Arrangement.spacedBy(Spacing.sm)`，看着应该是 8dp
行距。但 M3 的 chip 自带 `minimumInteractiveComponentSize()`：视觉高 32dp、
**触达区 48dp，上下各 8dp 是透明的**。于是两行之间的真实间距是
8(触达) + 8(spacedBy) + 8(触达) = **24dp**，每行实际占 48dp。

这条本仓库自己早就记过（`SearchHistoryBlock.kt:101-104`），只是当时接受了它 ——
那边是搜索结果页，胶囊**可点**（点击重搜、长按删除），48dp 触达区是必须的。

### 但标签不可点，就不该背交互组件的几何

详情页的标签写的是 `AssistChip(onClick = {})` —— 一个空回调。M3 对 chip 的定位是
enter / select / filter / trigger，**静态元数据不属于这四类**。借了它的 48dp 触达区、
14sp 的 `labelLarge` 和水波纹，却什么交互都没有，这是行距和体量双双偏大的根因。

顺带一提，它也是全 App 唯一不符合自家胶囊规范的地方：`SearchHistoryBlock.HistoryChip`
和 `ListToolbar.FilterButton` 都用 `surfaceContainerLow` 底 + `AppShapes.Chip` 圆角 +
`labelLarge`，而 `AssistChip` 走 M3 默认的描边样式。（`AssistChip` 现在全 App
零引用，这次改动之后就彻底没有了。）

### 标签最多 20 个

实测样本里有 17 个、20 个标签的。按 48dp 一行算，20 个胶囊能铺 6 行、约 290dp ——
详情页最占地方的块反而是一堆不点也不看的元信息。

## 做了什么

| 位置 | 改动 |
|---|---|
| `ui/detail/TagBlock.kt` | **新增**。`TagBlock`（区块）+ `TagChip`（胶囊）+ `fitInLines`（纯函数） |
| `ui/detail/DetailScreen.kt` | 标签那段整块换成 `TagBlock(tags = detail.tags)`；删掉 `AssistChip` / `FlowRow` / `ExperimentalLayoutApi` 的 import 与 `@OptIn` |
| `ui/detail/TagBlockTest.kt` | **新增**，11 条，测 `fitInLines` |

尺寸（都取既有 token，没有新造值）：

| 项 | 改前 | 改后 |
|---|---|---|
| 高 | 32dp 视觉 / 48dp 触达 | **24dp**（`TAG_HEIGHT`） |
| 字 | `labelLarge` 14sp | **`labelSmall`** 11sp |
| 左右内边距 | 12dp（M3 spec） | `Spacing.sm` 8dp |
| 底 / 圆角 | M3 默认描边 | `surfaceContainerLow` + `AppShapes.Chip` |
| 行距 | 24dp（8+8+8） | `Spacing.xs` **4dp** |
| 列距 | `Spacing.sm` 8dp | 不变（M3 规定的最小值） |
| 行数 | 不限 | 最多 2 行，「展开」可铺开 |

## 几个刻意的决定

### 用没有 `onClick` 的 `Surface`，不调 `minimumInteractiveComponentSize()`

不可点的 `Surface` 重载**不会**自动套最小触达区，所以 24dp 就是 24dp、4dp 就是 4dp。

⚠️ **别给 `TagChip` 补 `minimumInteractiveComponentSize()`。** 以后真要把标签做成可点的，
正解是**换回** 32dp 胶囊 + 触达区，而不是在 24dp 上叠一层看不见的边 ——
叠上去就回到了这次要修的那个问题。

### 「前两行放得下几个」自己算，不用 `FlowRow` 的 `overflow`

`FlowRow` 从 1.7 起有 `overflow` 参数，但**官方已经弃用**（compose-ui 发布说明原话：
"The use of this parameter has been deprecated, and the overloads without this parameter
can be used instead"）。而只用 `maxLines` 是**悄悄裁掉**的，调用方无从知道有没有被裁 ——
「展开」按钮就没法判断该不该出现（编出来一个点了没反应的按钮比没有更糟）。

所以：`TextMeasurer` 量出每个标签在 `labelSmall` 下的宽度（加上左右 8dp、按
`TAG_MAX_WIDTH` 200dp 截顶），交给 `fitInLines` 算。

**`fitInLines` 抽成纯函数是有意的** —— 它是「要不要显示展开」的全部依据，算错了
要么该出现的不出现，要么点开一个标签都没多。而这个判断 Compose 侧验不了
（本工程没有 UI 测试基建），纯函数可以直接单测，就像 `ImageCacheKeyTest` 那样。

它还有一条不显眼但必须的规则：**每行的第一个元素不因为「比整行还宽」而换行**。
换行解决不了它超宽，只会白白多占一行 —— `maxLines = 1` 时甚至会把唯一的元素挤掉、
返回 0，那样调用方会渲染出一个空的标签块。

### 标题行内联写，不复用 `SectionHeader`

`ui/common/SectionHeader.kt` 的 KDoc 明确要求父容器**通栏**，因为它自带
`Spacing.lg` 水平边距。详情页外层已经加过一次了，再套一层就是双倍边距。
用 `AppTextButton`（「清空」用的同一个）放右上角，和 `SearchHistoryBlock` 的
「标题左 + 动作右」是同一个版式。

### 换作品要收起

`remember(tags) { mutableStateOf(false) }` 用 `tags` 做 key。同一个 composable 实例
在换作品时会被复用，不 key 的话，从标签多的那本划到标签少的这本会带着「已展开」
的状态过来。

## 已知的边界

### 每行右侧的参差消不掉

标签宽度不一，贪心换行必然在行尾留下填不满的空隙 —— 这是换行布局的性质，不是 bug。
这次的对策是把每行的**绝对高度**降下来（48 → 24dp）并限制行数，不是去消除参差。

真要「每行铺满」只有改成纯文本 + 分隔符（豆瓣、YouTube hashtag 那种），
那是另一个方向，本次没做。

### 展开状态不进 `rememberSaveable`

转屏、进程重建后会回到收起状态。目前没必要存 —— 收起是安全的那一侧。

### 标签仍然不可点

本项目没有 tag 页（`docs/api.md` 2.10.1 记着 `act=tag` 是 404）。
要变成「点标签 = 搜这个词」是另一件事，本次没做。

## 测试

`./gradlew :app:testDebugUnitTest` 通过，其中 `TagBlockTest` 11 条。

界面部分（截断时机、行距观感、展开状态的重置）验不出来，走
[`checklists/detail-tag-block.md`](../checklists/detail-tag-block.md)。
