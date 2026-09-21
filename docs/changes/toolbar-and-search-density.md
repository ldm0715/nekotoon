# 工具条图标键降密度 + 筛选 chip 补底色 + 首页搜索框收高

## 做了什么

1. 新增共享件 `ui/common/Buttons.kt` 的 **`IconButtonSurface`** —— 图标键的唯一入口。
2. `ListToolbar` 右边那三个**裸图标**（`IconButton`，24dp 图标、无底）换成
   **32dp 圆形实底图标键**（`cardContainer` + `outlineVariant` 描边，图标 20dp）。
3. `FilterChip` 的**未选中态补上 `cardContainer` 底色**（原来只有一圈描边、透明底）。
4. 首页搜索框 `.height` 从 M3 的 `SearchBarDefaults.InputFieldHeight`（**56dp**）
   收到 `Sizes.ToolbarHeight`（**48dp**）。
5. `QueueActionsMenu` 里那份私有的圆形钮删除，改用 `IconButtonSurface`
   （只差 `Sizes.TouchTarget` + `Sizes.IconBar`，形状跟着默认值走）。
6. **工具条上下留白重排**：`ListToolbar` 加 `padding(top = Spacing.sm)`，列表的顶部
   `contentPadding` 从 16dp 收到 8dp（`AlbumList` / `AlbumGrid` / `CachedTab` 四处）。
   合起来是「32dp 的控件上下各 16dp」—— 原来上 8 / 下 24，工具条读起来像挂在 tab 行上。
7. **筛选胶囊的前导图标整个删掉**（`ListToolbar` 的 `leadingIcon` 参数一起删）。

## 那个前导图标为什么「没跟着调大小」

因为它**根本不在我们的梯子里**，我上一轮也确实没动它 —— 那是个漏掉的地方：

它是 M3 的 `FilterChipDefaults.IconSize` = **18dp**（`FilterChipTokens.kt:66`），
而我们的四档是 16 / 20 / 24 / 32。上一轮我只把三个图标键的图标从 24 收到 20，
**FilterChip 的内部我一个字没改**（只改了未选中的底色），于是它成了这一排里唯一一个
「不是我们自己的尺寸」，旁边的键一缩小就更显眼。

去掉了，两个理由：

1. 尺寸来历不明（见上），而它占的正是窄屏下最紧张的那段宽度。
2. 胶囊上的文字（「全部分類」「默认」「日榜」）已经说明了它是什么，图标是纯装饰。

⚠️ 要加回来的话必须显式传 `Modifier.size(Sizes.IconInline)` —— 别让 M3 的 18dp 漏进来。
这条已经写进 `.claude/rules/ui-design.md` §二。

**影响面**：`ListToolbar` 是共享件 —— 首页的「分类」「排行」、搜索页、书架三列**一起变**。
这是对的（本来就是同一个控件），但改一处等于改四个页面。

## 依据：官方 App 的逆向数据

来源 `office/work/wnacg.js`（Hermes v98 反编译的组件代码，样式对象是单行字面量）：

| 元素 | 官方 App |
|---|---|
| 工具条取值胶囊 | `{height:32, paddingHorizontal:11, borderRadius:9, backgroundColor:'#fff'}` |
| 胶囊内图标 | Ionicons **size 12** |
| 胶囊内文字 | `fontSize:12, fontWeight:'600', marginLeft:4, maxWidth:160` |
| 视图切换键 | `{width:32, height:32}` + `hitSlop:6`，图标 **size 19**，**没有 `backgroundColor` / `borderRadius`** |
| 首页搜索框 | `{height:40, borderRadius:999, paddingHorizontal:14}`，图标 **17**，文字 **13** |

## 为什么只参考、不照抄

**官方 App 不是 Material 3**，它用 Ionicons + RN 自己那套档位（12 / 13 / 14.5 / 17 / 19 / 23）。
照抄会往我们的 token 梯子里塞一批新字面量，破坏「图标只有四档」「字号只有一梯」这两条。

落点改成我们自己的档位：

- **图标键 32dp 见方** —— 取 `Sizes.ChipHeight`。巧的是官方也是 32，这一档不用协商。
- **图标 20dp** —— 取 `Sizes.IconRow`（官方的 12 / 19 都不在我们的四档里）。
- **圆角 `AppShapes.Chip`(6dp)** —— 官方是 9dp。我们的圆角阶梯是「越小越方」，不单为这个开一档。
- **圆形** —— 这也是 M3 对图标键的定义（`IconButtonDefaults.shape` = `CircleShape`），
  而这三个位置**原来用的就是圆形的 M3 `IconButton`**，换成圆形等于改回正轨。
  初版画的是 6dp 方角（`AppShapes.Chip`），用户否掉：本项目浮起那一套本来就是圆的
  （浮起舱、底栏胶囊），方角在这一排里没有出处。
- **首页搜索框 48dp** —— ⚠️ **不是**官方的 40。`.claude/rules/ui-design.md` §一 白纸黑字写着
  「工具条 / 搜索条高 **48dp**」，而首页那个搜索框当时用的是 M3 的 56dp ——
  它偏离的是**我们自己的规范**，不是官方。按自己的规范收口，不按官方数字。

**搜索框的图标与字号没动**：官方 图标17/高40 = 0.425、我们 图标20/高48 = 0.417；
官方 文字13/高40 = 0.325、我们 16/48 = 0.333 —— **比例本来就基本一致**，
只有绝对高度该收。这条也是「不要照抄」的直接推论：只对齐该对齐的那一维。

## 一处判断更正（别按旧说法改回去）

初版把「给筛选 chip 补底色」写成了「推翻 `ListToolbar` KDoc 里那条决定」。**那是错的**：
「全部分类」「默认分组」本身就是**被选中的那一个取值**，不是「没选」。旧 KDoc 的前提
（默认 = 非选中 = 不该上色）才是问题所在。

正确的模型是 **底色与选中色是两件事**：

- **底色**恒有、恒中性（`cardContainer` + `outlineVariant`）—— 它说明「这是个取值控件」。
- **选中色** `secondaryContainer` 只标「**偏离了默认值**」—— 用户改过之后才亮。

## 踩到的坑

1. **`cardContainer` 是 `Colors.kt` 里的扩展属性**，用 `MaterialTheme.colorScheme.cardContainer`
   必须显式 import。`ListToolbar` 里再次踩到（同 `queue-actions-dial.md` 记的那条）——
   它的定义在 `ui/theme/Colors.kt`，不在 `ColorScheme` 成员里。
2. **`minimumInteractiveComponentSize()` 与 `size()` 的顺序不能反。**
   M3 自己的注释（`InteractiveComponentSize.kt:58`）写着：这个修饰符**不影响触达区**，
   只负责「在布局里让出空间」；触达区由系统在输入层扩展。
   所以外层放它（让出 48dp 槽位）、内层放 `size`（定住 32dp 的可见底）。
   反过来外层会把整棵子树钉死在 32dp 上，槽位就没了。

## 已知代价

- **三个图标键之间是 16dp 的视觉间隙**（48dp 的触达槽 − 32dp 的可见底）。
  比原来的 24dp 更紧 —— 好处是它们开始读成**一组**，不是三枚孤立的图标。
- **上下留白是两边分着给的，别合并。** 上面那 8dp 在 `ListToolbar`，下面那 8dp 在列表的
  `contentPadding`。合并进工具条的话内容会被**永久**推下去 8dp，而不是留出一段可滚动的留白
  —— 滚起来时第一张卡片应该能贴到工具条下面。
- 工具条那排现在**整排都有底**，包括原来裸着的搜索 / 多选 / 视图。这与官方
  （两个带底的胶囊 + 一个裸图标混排）**不一致**，是我们主动选的自洽，不是没对齐。
- 首页 tab 行随之上移 8dp（56 → 48）。它与书架那条 tab 行的 52dp 落差仍然存在
  （见 `queue-actions-dial.md`）。

## 验收清单

**工具条**（首页的分类 / 排行、搜索页、书架三列都要看，它们共用同一个组件）

| # | 通过的样子 | 失败的样子 |
|---|---|---|
| T1 | 右边三个是**有底、有描边**的 32dp **圆形**键，图标明显比原来小 | 还是裸图标 / 底铺满 48dp / 圆变成了方 |
| T2 | 左边筛选 chip 也有底、和右边三个键**同一种底**、高度也对得上；胶囊上**只有文字 + 下拉箭头，没有图标** | 「筛选」空心、或还留着一个图标 |
| T3 | 筛选**生效中**（切到非默认分组 / 非全部分类）时 chip 变 `secondaryContainer` 高亮 | 高亮消失，或默认态也高亮 |
| T4 | 三个键的点击区域**明显比看到的底大**：按在底旁边 8dp 内也能触发 | 只有精确按在 32dp 内才行（说明 `minimumInteractiveComponentSize` 没生效） |
| T5 | 窄屏 / 长分类名时筛选 chip 先省略号，右边三个键**一个都不瘪** | 右边某个键被挤扁 |
| T6 | 深色主题下三个键的底与页面底拉得开（`cardContainer` 深色是 tone 24） | 三者糊进页面底 |
| T7 | 工具条距**上面 tab 条**与距**第一张卡片**看着差不多（各约 16dp） | 一边贴死、另一边空一大块 |
| T8 | 列表**向下滚**时，第一张卡片能贴到工具条下面（说明下面那 8dp 是可滚动的留白） | 滚到头也留着一截空隙 —— 说明那 8dp 被写死在工具条上了 |

**首页搜索框**

| # | 通过的样子 | 失败的样子 |
|---|---|---|
| H1 | 搜索框比原来矮一档，和下面 tab 条不再是两条等高的横杠 | 高度没变 |
| H2 | 搜索框仍是全胶囊，图标与占位文字**比例看着和以前一样** | 图标或文字显得过大 / 过小（说明动了不该动的那一维） |
| H3 | 上面留白 8dp、下面 12dp 的关系还在 | 搜索框和 tab 条贴在一起读成一条 |

**共用的**

| # | 通过的样子 | 失败的样子 |
|---|---|---|
| C1 | 系统字号 1.3 / 1.5：三个键不变形，筛选 chip 文字不被吞 | 键被撑扁 |
| C2 | `./gradlew testDebugUnitTest` 全绿（`WorkSafeGuardTest` 必须过） | —— |
