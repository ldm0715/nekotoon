# 多选态工具条对齐 `ListToolbar`

## 做了什么

书架 tab 行下面那一条位置，有三种互斥形态换进换出：`ListToolbar`（平时）/ `SearchBar`（搜索中）/
`SelectionToolbar`（多选中）。后者的 KDoc 抄了前者「换进换出时位置不跳」那句话，
但**那句话只在 `ListToolbar` 上成立**。这一轮把 `SelectionToolbar` 改成 `ListToolbar` 的**同构替换**。

改的是共享件，下载页的多选工具条一起跟上（它本来就复用同一个）。

## 三处不一致（都是可见的跳）

| # | `ListToolbar` | `SelectionToolbar`（改前） | 症状 |
|---|---|---|---|
| 1 | `.padding(top = Spacing.sm)` | 无 | 一进多选，**整条 + 下面整个列表一起上跳 8dp** |
| 2 | `IconButtonSurface`（48dp 槽 / 32dp 圆底 / **20dp** 图标） | M3 `IconButton`（48dp 槽 / **24dp** 图标，容器**透明**） | 图标右缘差 2dp、图标差一档；`spacedBy(Spacing.sm)` 又把键间距从 16dp 撑成 24dp |
| 3 | 一排 `cardContainer` + `outlineVariant` 实底 | `TextButton` / `IconButton` 容器**默认透明** | 同一条位置上「一排有底」和「一排没底」 |

第 2、3 条是同一件事的两面：**多选态用了 M3 原生控件，平时用项目自己的件**。

## 最终形态

```
平时：  ╭──────────────╮
        │ 全部類型   ▾ │              ⌕   ☑   ▦
        ╰──────────────╯
多选：  ╭──────────╮
        │ 已选 3 项 │                  ✓✓  ✕
        ╰──────────╯
        ↑ 左缘/高度/圆角/底 与上面那枚完全同位
```

- 左格 `SelectionCountPill`：**不可点**的中性取值胶囊。
- 右格两枚 `IconButtonSurface` —— 和平时那三个键**同一个件，一个参数都不用传**。
  这本身就是「是同一个件」的证据：要传参数就说明它俩不是一回事。
- **不加 `horizontalArrangement`**：`ListToolbar` 是默认的 0 间距，靠每个 48dp 槽自己的内缩
  形成 16dp 视觉间距；多这 8dp 两排就不是一家人了。
- 权重挂在包胶囊的 `Box` 上，理由同 `ListToolbar`：两枚图标键作为非权重子项**先**按整行宽测完。

### 左格那三个数抄自 M3，不是自造的

| 值 | 来源 |
|---|---|
| 高 32dp | `FilterChipDefaults.Height` = `FilterChipTokens.ContainerHeight` = 32dp = `Sizes.ChipHeight` |
| 文字左边距 16dp | `FilterChipPadding`(8dp) + label 自己的 `HorizontalElementsPadding`(8dp) |
| 圆角 / 描边 | `FilterChipDefaults.shape` = `Shapes.small` = `AppShapes.Chip`(6dp)；`outlineVariant` 1dp |

⚠️ 这三个值是从 `FilterChip` 源码里读出来的，**M3 那边一改就得跟着重算** ——
它们没有编译期约束，靠注释里的出处撑着。

## 「已选 N 项」为什么不是某个 M3 组件

用户直接问过「这个我不知道用 Material3 的什么合适」。答案是**没有合适的**，逐个否掉：

| 候选 | 否掉的理由 |
|---|---|
| `Badge` / `BadgedBox` | M3 唯一显示数字的件，但语义是「未读 / 待处理，**要你注意**」：容器色默认 `error`，且用法是**挂在某个图标上**（`BadgedBox`）。这里没有那个图标。改色成 `secondaryContainer` 之后得到的只是一个带数字的药丸 —— 和项目自己的中性胶囊同形，白担一个 `error` 的名字 |
| `AssistChip` / `SuggestionChip` / `InputChip` | M3 的 chip **全部强制 `onClick`**。计数不是按钮。`InputChip` 那个尾随 ✕ 的语义是「删掉这个 chip」，不是「退出多选」 |
| `FilterChip(selected = …)` | 二元 toggle，不是读数 |

**计数是读数、不是控件**，所以走项目自己的「取值胶囊」定义（`ui-design.md` §二：底色恒有、
恒中性 = `cardContainer` + `outlineVariant`），且**不 `clickable`** —— 顺带也就绕开了
那批 chip 的强制点击。先例：`SettingsValueBadge` 也是不可点的胶囊。

不 `clickable` 还有一个好处：32dp 小于 48dp 触达下限，**不用做触达区补偿**。

## 图标

`DoneAll` ↔ `RemoveDone`（都确认存在于 `material-icons-extended:1.7.8`）。
沿用 `ListToolbar` 的切换键约定：**图标写的是「点下去会变成什么」**，不是当前状态。
同一个键点两下就是选全和取消全，不是两个按钮。

备选是 M3 原生配对的 `SelectAll` / `Deselect`（两个也在）。选前者是因为它俩都是**双勾**，
和 `ListToolbar` 那个 `Checklist` 入口键区分得开。

## 别踩回去

- ⛔ **不要给 `SelectionToolbar` 加 `spacedBy`** —— 见上，两排会立刻不像一家人。
- ⛔ **不要「统一」顶部和底部的多选件。** 底部 `SelectionActionBar` 里的项**继续保持无底色**，
  那是刻意的：那层胶囊自己已经是浮起面，里面再放实心按钮就是一层底套一层底
  （见 `cover-corners-and-selection-bar.md`）。两处不一样是**对的**。
- ⛔ **不要给 `allSelected` 加 `secondaryContainer` 高亮。** `ListToolbar` 那排刻意
  「没有谁该更抢眼」，而「全都选上了」的反馈已经在列表里（每一项的勾都在）。
  真要标就得给 `IconButtonSurface` 加一个**没有任何其它调用点需要**的状态变体。
- ⛔ **`SearchBar` 不跟着改。** 它是 M3 `OutlinedTextField`，那枚 `Close` 是**输入框的**
  尾随图标、容器是输入框自己；而且它比 48dp 高是有意的（`SearchBar.kt` 已记录）。
- `ListToolbar` 是这一排的**基准**，不是被对齐的一方，一个字没动。

## 验收清单

| # | 通过的样子 | 失败的样子 |
|---|---|---|
| S1 | 书架点「多选」：左边那格和右边最右那枚键**位置完全不变**，下面第一张卡片也不动 | 整条或列表上跳/下跳（说明那 8dp 没补上） |
| S2 | 多选态左胶囊与平时的「全部類型 ▾」**看起来是同一个东西**：左缘、高度、圆角、底色、描边全同，只有文字不同 | 一个实底一个透明 / 高度不同 / 左缘差一截 |
| S3 | 右边两枚键是**实底圆形 + 描边**，与平时的 `⌕ ☑ ▦` 同尺寸、同间距、同右缘 | 裸图标没底 / 比旁边那排大一圈 / 间距更宽 |
| S4 | 点「全选」：图标从**双勾**变**划掉的双勾**，列表里所有项同时被勾上；再点回到空选 | 图标不变 / 变化方向反了 / 列表没反应 |
| S5 | 两枚图标在 20dp 下**一眼分得清**（双勾 vs 划掉的双勾） | 糊成一团 → 换 `SelectAll` / `Deselect` |
| S6 | 下载页 → 浮起舱 → 多选：同一条工具条（含左上胶囊、双勾键）。多出那 8dp 读起来没问题 | 列表下跳得很突兀 |
| S7 | 深色 + 浅色各看一遍：胶囊底与页面底的明度差够，描边承担了分界，**与平时那枚筛选胶囊观感一致** | 浅色下胶囊看不见（说明底色用错槽位）/ 深色下糊在页面里 |
| S8 | 计数变大（如「已选 128 项」）时胶囊文字走省略号，两枚键**不被挤瘪** | 键被压小 / 胶囊把键挤出屏幕 |
| S9 | `./gradlew assembleDebug` + `./gradlew testDebugUnitTest` 全绿 | —— |
