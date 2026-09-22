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
`Spacing.lg` 水平边距。这一块自己已经带了同一个边距（详情页的左右边距现在由各块自己加，
见 [`detail-recommend-row.md`](detail-recommend-row.md)），再套一层就是双倍边距。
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
本文末尾的「验收清单」。


---

## 验收清单

> ⚠️ `TagBlockTest` 只守住了「算几行」这个纯函数。**截断时机对不对、行距观感、
> 换作品有没有收起、胶囊是不是真的 24dp** —— 全都只能肉眼验。

## A. 行距与尺寸 ← 这次要修的就是这个

- [ ] **A1** 打开作品**甲**，盯住两行胶囊之间的空隙
  - ✅ 明显很紧（**4dp**），两行几乎贴在一起
  - ❌ 还是松垮的一大段（~24dp）→ 胶囊被套上了最小触达区，
    检查 `TagChip` 是不是误用了可点的 `Surface` 重载，或被加了
    `minimumInteractiveComponentSize()`
- [ ] **A2** 单个胶囊的高度（拿直尺感，或者对着旁边的文字行比对）
  - ✅ 约 **24dp** —— 比「标签」这个 `titleMedium` 标题的整行（24sp 行高）差不多高
  - ❌ 明显更厚 → 高度常量没生效，或 M3 的最小尺寸又插进来了
- [ ] **A3** 胶囊里的字
  - ✅ 是小字（`labelSmall` 11sp），和封面下面那行「24P · 0 评论」差不多大
  - ❌ 还是 14sp 的大字 → 文字的 style 没换
- [ ] **A4** 胶囊的底色和圆角
  - ✅ 浅色下是淡灰白底、无描边，圆角 6dp —— 和搜索页的历史胶囊**同一套观感**
  - ❌ 还带一圈边框 → 还是 M3 的 `AssistChip`，没换掉

## B. 两行截断 ← 重点

- [ ] **B1** 作品**甲**（14 个标签）
  - ✅ 最多只显示**两行**，右上角出现「展开」
  - ❌ 铺了三行以上 → `TAG_LINES` 没接上，或 `fitInLines` 的结果没被用于 `take`
  - ❌ 只显示一行且右侧「展开」在，但点开只多出一两个 → 量宽度的时间点不对
- [ ] **B2** 点「展开」
  - ✅ 全部标签原地铺开（甲应该铺到 4 行左右），按钮文案变「收起」
  - ❌ 点了没反应 → `expanded` 没接到渲染分支
  - ❌ 标签消失了 / 变少 → `visible` 的 if-else 写反
- [ ] **B3** 点「收起」
  - ✅ 回到两行，按钮变回「展开」
- [ ] **B4** 作品**乙**（3 个标签，一行放得下）
  - ✅ **没有「展开」按钮** —— 一行就装得下
  - ❌ 出现了一个点了没反应的「展开」→ `hasOverflow` 判断反了，
    或 `fitInLines` 把放得下的也算成溢出

## C. 换作品要收起 ← 容易漏

- [ ] **C1** 在作品甲上点「展开」（保持铺开状态）→ 返回 → 打开作品**乙**
  - ✅ 乙的标签块是**收起**状态（而且本来就没有展开按钮）
- [ ] **C2** 在作品甲上点「展开」→ 返回 → **再打开甲**
  - ✅ 收起状态（`remember(tags)` 会因为重新进入而重置）
  - ℹ️ 如果你觉得「重新进同一本应该记住展开」，那是**另一个需求**，不是失败

## D. 不该受影响的东西 ← 反向验证

- [ ] **D1** 作品甲、显示级别 = 正常
  - ✅ 简介、内容预览九宫格、下载块、元信息行**全都还在原位**
- [ ] **D2** 显示级别 = 马赛克 / 不出图
  - ✅ 标签**照常显示**（标签本来就不遮），行距与正常档一致
- [ ] **D3** 标签块与上下区块的间距
  - ✅ 和改动前一样是 16dp（`Spacing.lg` 段间距），没有变成双倍或塌成 0
- [ ] **D4** 断网进详情页（预览拿不到）
  - ✅ 「内容预览没加载出来 + 重试」那行仍在标签**下方**
- [ ] **D5** 打开一本标签为空的作品
  - ✅ 「标签」标题和整块都不出现

## E. 极端值

- [ ] **E1** 翻几本标签特别长的（带 `[中国翻訳] [機翻]` 字样的那种）
  - ✅ 单个胶囊最宽不超过 200dp，超出的部分**省略号**收尾
  - ❌ 一个胶囊横穿整屏把后面全挤到下一行 → `widthIn(max = TAG_MAX_WIDTH)` 没生效
- [ ] **E2** 横竖屏切换（或折叠屏展开）
  - ✅ 重新按新宽度算行数，没有出现「明明还有空位却换行」或反过来

---

## 出问题时往哪看

| 现象 | 大概位置 |
|---|---|
| A1 行距还是很松 | `TagChip` 用了可点 `Surface` 重载，或多加了 `minimumInteractiveComponentSize()` |
| A3/A4 还是 M3 那套 | 详情页没走到 `TagBlock`，`AssistChip` 没删干净 |
| B1 超过两行 | `fitInLines(..., TAG_LINES)` 的返回值没用上，直接 `tags.forEach` 了 |
| B1 明明还有空位却截断 | `BoxWithConstraints` 拿到的 `maxWidth` 比实际可用宽小 —— 外层是不是又套了一层 padding |
| B4 空按钮 | `hasOverflow = fitCount < tags.size` 反了 |
| C1 带着展开状态过去 | `remember` 的 key 不是 `tags` |
| E1 超长胶囊 | `TAG_MAX_WIDTH` 没接上 `widthIn`，或量宽度时没截顶 |

## 本机执行记录

（跑完在这里记一笔：日期、设备 / Android 版本、哪几组通过、跳过了哪些）
