# 书架与下载页收尾：分组走弹层、筛选与多选统一、动作按钮恢复语义

> 2026-09-21。卡片与列表重做的最后一块。前面几轮改了这两页的**头部、容器、
> 标题排版**；这次收掉剩下的「局部还有两套写法」。

## 一、收藏列的工具栏：自绘胶囊条 → 通用 `ListToolbar`

`FavoriteGroupBar`（87 行）删掉，收藏列改用和另外两列**同一个** `ListToolbar`：
分组变成一个筛选 chip，点开就是原来那个 `⌕` 的弹层。

### 为什么原来那条常驻胶囊条是对的，后来又不对了

它当初的理由写在文件头上：「换分组是这个页面最高频的动作，收进弹层要多走两步并吃一次全屏遮罩」。
那条理由**本身没错**，但代价是：

1. **它是全 App 最后一个自绘工具栏。** 分类 / 排行 / 搜索 / 书架另外两列都走 `ListToolbar`，
   只有这一列是例外，维护上一直要「记得那边也要改」。
2. **它的横滑和页面内 tab 的横滑在同一个方向上。** 分组多到要滚的时候，
   用户很容易在不该翻页的地方把整页翻走 —— 这也是它当初必须挂
   `isolateHorizontalScroll()` 的原因（那个修饰符的第一个调用点）。
3. **分组一多就不成立。** O(n) 的横滚条，三五个分组一步切完，三十个要横着滚七屏。
   原来靠「只显示钉住的」压住数量，而钉住本身又是个要维护的概念（见 §二）。
   弹层里有搜索框，是**纵向、可打字定位**的一条扫描路径。

⚠️ 代价：换分组从**一步**变成**两步**。这是有意的取舍 ——
用「偶尔多一次点击」换「分组多的时候仍然找得到」。

### 收藏列的分组标签

`ListToolbar` 的 `filterLabel` 传当前分组名（`DEFAULT_GROUP_NAME` 兜底 = 「默认」），
`filterActive = selectedGroupId != null` —— 「默认」是全部收藏，属于默认条件，不高亮。
和分类页那条「高亮只用来标筛选正在生效」同一条规则。

## 二、「钉住」清掉

钉住是 [`favorites-pin-and-multiselect.md`](favorites-pin-and-multiselect.md) 加的概念：
分组能被钉在顶部胶囊条上，**条上只显示钉住的**。条没了，它的**唯一用处**也就没了
（那个概念存在的全部意义就是决定条上显示谁）。

清掉的范围（用户 2026-09-21 拍板）：

| 层 | 处理 |
|---|---|
| `FavoriteGroupBar.kt` | 删文件 |
| `FavoriteGroupSheet` 的「钉住 / 取消钉住」菜单项 + `onSetPinned` 参数 | 删 |
| `LibraryDao.setGroupPinned` / `LibraryRepo.setGroupPinned` / `ShelfViewModel.setGroupPinned` | 删（三层写入口） |
| `FavoriteGroupItem.pinned`（repo 的 UI 模型） | 删 |
| **`favorite_groups.pinned` 列 + `MIGRATION_3_4`** | **保留** |
| **`BackupFile.BackupGroup.pinned`** | **保留** |

### 为什么 DB 列和备份字段保留

备选方案是连 schema 一起清（写 v5 迁移重建 `favorite_groups` 表 + 改备份格式）。
没选，理由：**一个没人读的列不花任何代价**，而 SQLite 删列要建新表、搬数据、
删旧表、改名，迁移写错的症状是「升级后分组归属乱了」—— 很难在开发机上发现。
备份格式同理：它是**只读输入，没有迁移的机会**。

所以现在是一个**没人读的写入口被删掉、存储留着**的状态。这是有意的。

⚠️ **`FavoriteGroupEntity.pinned` 上的 `@ColumnInfo(defaultValue = "1")` 不能删**，
理由在那个字段的 KDoc 里（Room 的 schema 校验会把 `PRAGMA table_info` 的
`dflt_value` 和导出的 schema 逐项比对，对不上就 `Migration didn't properly handle`）。

## 三、下载页

### 1. 多选标记从行首 `Checkbox` 挪到封面左上角

原来行首挂一个 M3 `Checkbox`，它会把封面**整体右推** —— 多选态和平时是两种行布局，
进 / 出多选时整行会横移一下。现在和 `AlbumRow` 一样画在封面左上角。

顺带一致的还有两点：标记是自绘的小圆（不带 48dp 触达热区，整行已经是点击目标），
`badgeSize` 用 `Sizes.BadgeList`（16dp，配 88dp 缩略图）。

### 2. 「全部开始 / 全部暂停」从筛选胶囊壳换成真按钮 ★

这两个以前是 `ChipButton(label, selected = false)` —— **借的是筛选控件的壳**。
原注释自认了：「借的是形状和触达高度，不是『选中态』语义」。当初筛选控件撤走、
左半边空出来，就把两个全页操作塞进去了：**抄了位置和形状，没抄语义**。

后果是它们长得像两个**没在生效的筛选项**（筛选胶囊的未选中态就是中性灰底、不上色），
而不是能按的动作。

改法（照项目的按钮语言，`Buttons.kt`）：

| 按钮 | 组件 | 为什么 |
|---|---|---|
| 全部开始 | `PrimaryButton` + `▶` | **这一页的主动作** —— 队列存在的意义就是下载 |
| 全部暂停 | `TonalButton` + `⏸` | 不抢主色的那一档。⚠️ **实心不是描边** —— 描边会被读成「不能点」 |

和下载行那一对（`▶开始` 主色 + `删除` tonal）、多选操作条是同一套分工。

### 3. 顺带补上「不可用」这个状态

它们以前**永远可点**（`ChipButton` 没有 `enabled`）。现在按 DAO 的 SQL 条件置灰：

| 按钮 | 可点条件 | 对应 |
|---|---|---|
| 全部开始 | 有 `PAUSED` / `FAILED` / `CANCELLED` 的条目 | `DownloadDao.requeueAllPending` 的 `WHERE` |
| 全部暂停 | 有 `QUEUED` / `RUNNING` 的条目 | `DownloadDao.pauseAll` 的 `WHERE` |

⚠️ 两个谓词抽成了 `DownloadStatus.isPending` / `isActive`（`ui/common/DownloadFormat.kt`），
KDoc 里写明**必须和那两条 SQL 一致** —— 不一致的症状是「按钮亮着但点下去什么都不发生」，
或者反过来「有东西可开始却置灰」。

⚠️ **不可用时置灰，不隐藏。** 同一组里的按钮忽隐忽现会让旁边那个跳位；
这条也是列表页多选操作条早就定下的做法（「禁用比点了没反应实在」）。

## 四、四处筛选统一成 M3 `FilterChip`

§一 把收藏列换成 `ListToolbar` 之后露出一个旧账：**同一个「筛选」在两页是两副长相**。

| 页面 | 筛选控件 | 未选中长相 |
|---|---|---|
| 首页 分类 / 排行 | M3 `FilterChip` | 透明底 + `outlineVariant` 描边 |
| 书架 收藏（§一 新加的） | 自绘 `ChipButton` | **实心白底、无描边** |

根源是首页那一轮留的 `FilterStyle { Compact, Material }` 开关 —— 当时只允许动分类 / 排行，
书架和搜索页要走旧路径。现在收藏列也有了筛选，这个开关就没意义了。

**做法是把分叉整个删掉**，不是给书架传一个参数：

- 删 `enum class FilterStyle` + `ListToolbar` 的 `filterStyle` 参数
- 删自绘的 `ChipButton` 和它的别名 `FILTER_HEIGHT`（调用点只剩 `ListToolbar` 自己）
- `MaterialFilterChip` 改名 `FilterChipButton`，KDoc 里写明**这是唯一一条筛选路径**
- `BrowseScreen` / `RankingScreen` 里那两行 `filterStyle = FilterStyle.Material` 删掉

### ⚠️ 未选中态仍然是中性的，这是对的

顺手记一条**看起来像 bug 其实不是**的事：那个 chip 未选中时取不到任何强调色，
换种子色它纹丝不动。

原因是 `Palette.kt` 的 `remapNeutrals` 把中性族钉在**固定明度档**上，而
`surfaceContainerLow` 在浅色下是 **tone 100** —— HCT 里 L\*=100 会把彩度强制压到 0，
也就是**纯 `#FFFFFF`，任何种子色都一样**。深色下是 `tone(12)` + 彩度 6，能看出一点点色相。

**这是刻意的**：这套配色的层次靠**明度差**而不是色相，中性族整体钉死；
只有**选中态**（`secondaryContainer`）跟种子色走 —— 那正是「筛选正在生效」的信号。
M3 对未选中的 `FilterChip` 的定义也是这样（透明底 + `outlineVariant` 描边）。

## 五、别踩回去

1. **收藏列和另外两列用同一个 `ListToolbar`。** 再给它单独做一个工具栏之前，
   先想清楚 §一的三个理由。
2. **`favorite_groups.pinned` 列和 `BackupGroup.pinned` 是刻意留着的。**
   看到「没人读」不要顺手删 —— 删它们要写迁移 + 改备份格式，见 §二。
3. **`FavoriteGroupEntity.pinned` 的 `@ColumnInfo(defaultValue = "1")` 不能删。**
4. **`isPending` / `isActive` 和那两条 SQL 必须一起改。**
5. **下载页两个按钮是动作，不是筛选。** 别借筛选控件的壳 —— 筛选的未选中态是中性灰底，
   借过去看起来就是「没生效」。用 `PrimaryButton` / `TonalButton`。
6. **下载页的多选标记画在封面左上角**，不要在行首另开一列（会把封面右推、行布局跳）。
7. **筛选控件只有一条路径：`ListToolbar.FilterChipButton`（M3 `FilterChip`）。**
   不要再加自绘的第二种 —— §四 刚把那条分叉删掉。
8. **不要给未选中的筛选控件上色。** 它取中性族是刻意的（层次靠明度差不靠色相），
   只有选中态跟种子色走。见 §四 末尾。

## 六、验证

```bash
# 只编 debug
./gradlew assembleDebug testDebugUnitTest
```

真机：

| 场景 | 通过的样子 | 失败的样子 |
|---|---|---|
| 收藏列工具栏 | 和浏览记录 / 已缓存**长得一样**，只是多一个分组 chip | 还是有横滚的胶囊条 → 没换干净 |
| 分组 chip 上的字 | 显示当前分组名；选「默认」时**不高亮** | 选「默认」也高亮 → `filterActive` 写成了恒 true |
| 点分组 chip | 打开分组弹层；点一行 = 切过去并关闭 | 打开的是别的东西 |
| 分组弹层 | 每行只有 `⋯`（重命名 / 删除），**没有「钉住」** | 还有「钉住」→ §二 没清完 |
| 下载页多选 | 标记在**封面左上角**；进 / 出多选时行**不横移** | 行首还有勾选框 → 没换 |
| 「全部开始」 | 主色实心 + ▶；队列里全是「排队中 / 下载中」时**置灰** | 永远可点 → `isPending` 没接 |
| 「全部暂停」 | tonal 实心 + ⏸；队列全是「等待下载」时**置灰** | 同上 |
| 两个按钮同时看 | 队列里既有等待的又有在跑的 → **两个都亮** | 一亮一灰 → 谓词写反了 |
| 四处筛选 | 首页分类 / 首页排行 / 书架收藏列**长相完全一致**（透明底 + 描边，选中变 `secondaryContainer`） | 有一处是实心白底 → 还留着旧的 `ChipButton` |
| 换配色 | 选中态跟着种子色变 | 选中态也不变 → 用了中性族槽位 |
