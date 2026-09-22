# 下载页顶部那条：队列读数 + 「已缓存」入口

## 做了什么

1. **`DownloadsSummaryBar`**（新，`ui/downloads/`）：左边两颗**读数胶囊** `[↓3] [⌛5]`
   （正在下载的条数、其余待下完的条数），右边一枚可点胶囊「已缓存 →」。
2. **它与 `SelectionToolbar` 共用同一个槽位、互斥显示**（恒 56dp）—— 进 / 出多选整页零位移。
3. **`CountPill`**（新，`ui/common/`）：工具条上的读数胶囊；`SelectionChrome` 里那颗 private
   `SelectionCountPill` 整颗抽过来改名，并加了**可点版** `CountPillButton`。
4. **`LocalGoCached`**（新，`ui/common/`）：切到书架 tab **并落到「已缓存」列**。
5. 为此新增：`ShelfViewModel.tabRequest`（一次性请求通道）、`TabPager.jumpTo`（瞬移版 `select`）、
   `SHELF_CACHED_TAB`（从 `SHELF_TABS` 反查）。

## 为什么

下载页平时**顶部什么都没有** —— 整页唯一的 chrome 是多选态才插进来的 `SelectionToolbar`，
队列有几条、有多少在跑，一个字都不显示。想看一眼「还剩多少没下完」得自己数列表。

## 关键决定与坑

★ **为什么不叠，而是互斥**。`Box(weight(1f))` 的上沿就是列表的基准，它下移 56dp，
**屏幕上每一行都跟着动**；叠起来之后进多选要动 112dp。`SelectionToolbar` 的 KDoc 整段就是在讲
「两个形态接在**同一个位置**，换进换出时两端锚点都不许动」—— 叠加等于在那条契约之外再造一个位置。

⚠️ **槽位高度 56dp 是硬约束**（`Spacing.sm` + `Sizes.ToolbarHeight`）。改这一条必须同改
`SelectionToolbar`，差 8dp 就是「一进多选整页跳一下」—— `SelectionChrome.kt` 里那句
「少了它，一进多选整条连同下面的列表会一起上跳 8dp」记的就是这个坑。

★ **顺带消掉的既有位移**：改造前进多选，整页本来就下跳 56dp（`SelectionToolbar` 从无到有）。
互斥之后那条也没了。

★ **空态不会下移，而且不需要任何改动**。`StateLayout` 量的是自己离窗口顶的距离，再补
「窗口中心 − 自己中心」（`StateViews.kt`）：加了条之后它自己的中心低 28dp、补偿就多 28dp，
正好抵消，屏幕上逐像素同高。
⚠️ 这条只在「条**无条件**常驻」+「互斥而非叠加」时才成立；而且 **`EmptyBox` 必须仍然直接挂在
`Box(weight(1f))` 下** —— 为了摆条把它套进新容器，`positionInWindow()` 的测量基准就变了。

⚠️ **队列空了也常驻**。`ListToolbar` 那条「空列表不摆动作」的前提在这里不成立：那条撤掉的是
**定义上不可能执行**的动作，而右边这枚在队列空时**恰恰最有用**（都下完了才想看已缓存）。
撤掉还会让顶部这一格在删掉最后一条的**同一帧**凭空消失。

★ **读数用图标 + 数字，不用一句话**。理由与逐行状态那条同源（见下），字形也**逐行那一套**：
`RUNNING` = `Icons.Outlined.Downloading`、`QUEUED` = `Icons.Outlined.HourglassEmpty`，
尺寸 `Sizes.IconInline`、间距 `Spacing.xs`、色调 `onSurfaceVariant`，与卡片状态行
（`DownloadsScreen` 里 `Icon(item.statusIcon())` 那一段）**逐值相同**。
★ 副作用是好的：**「等待」这个词从屏幕上消失了**，只活在读屏里，之前「顶部『等待』与逐行
`PAUSED` 的『等待下载』撞词」的问题自动没有了。
⚠️ 正因为图标替代了文字，两个胶囊都**必须**传 `iconDescription`，否则读屏只念出一个光秃秃的数字。

⚠️ **右槽是带文字的胶囊，不是 `IconButtonSurface`**：⬇✓ 那个字形在 `AlbumCover` 里已经是
「这本已下完」的**角标**语义，挪到工具条右端当导航是在一个定义过的字形上叠第二层意思；
而工具条右端在这套件里的既有含义是「页内视图 / 模式动作」，一枚只有图标的键放在那儿会被读成
「切到某个视图」。

★ **两颗胶囊共用 `PillSurface`**：它们在同一个槽位的同一行里并排出现，还和 `SelectionToolbar`
那颗在换进换出时要看起来是同一个东西 —— 抄一份就是迟早差 1dp。
⚠️ 修饰符顺序**逐字照 `IconButtonSurface`**：`minimumInteractiveComponentSize()` 在最外
（它把尺寸撑到 `max(内容, 48dp)` 并报给上层 —— 只让出 48dp 槽位，**不撑大可见的底**）→
`appGlass` 在它之内（量到内容真实的 32dp）→ `clip` 与手势在玻璃**之后**。
写成 `Surface(onClick = …)` 就会在那三个重载内部的 MIS 上翻车：玻璃量到 48dp、底量到 32dp，
**32dp 的胶囊上画出两个同心药丸**。

★ **「已缓存」那条通路是本次真正的工作量**（屏幕上只是一枚小胶囊）。
它要做**两层**动作：外层切 tab（`pagerState.switchTo(1)`）+ 书架**内层**切列（`tabPager` → 索引 2），
而内层通道**原本不存在** —— `rememberTabPager` 建在 `ShelfScreen` 内部，没有任何
CompositionLocal 承载它。做法：

- **动作**走 CompositionLocal（`LocalGoCached`，形态同 `LocalGoHome`），因为它要同时做三件事：
  投请求 / `popBackStack` 弹掉二级页 / 切 tab。**一处实现、两层都对**（tab 层 popBackStack 是 no-op，
  影子路由那条路上不能省 —— 少了它症状是「点了没反应」）。
- **请求状态**放 `ShelfViewModel`（`StateFlow<Request?>` + 单调 `id`，形态同 `ReaderViewModel.SeekRequest`）。
  ★ **但必须消费**，这点和 `SeekRequest` 不同：`SeekRequest` 重放无害（新阅读器的起始页恰好就是它，
  等于空操作），这条**没有那个性质** —— 用户到了已缓存之后手滑回「收藏」，此时转屏 / Activity 重建
  会重放 `LaunchedEffect`，把他从收藏又拽回已缓存。放 VM 而不是 `remember`，冷启动与重建两种重放
  一起解决。
- ⚠️ `ShelfViewModel` 因此提到 `AppNavHost` 顶层建一次，**依赖 `LocalViewModelStoreOwner` 是
  Activity** 这条既有契约（`Routes.DOWNLOADS_PAGE` 的 KDoc 是同一份契约的既有记录）。
  这层断了，症状同样是「按钮点了没反应」（请求投进一个没人读的 VM）。
- ★ **内层用 `jumpTo`（瞬移）而不是 `select`**：请求到达时书架还在屏外。用带动画的 `select`
  会在外层转场的同时看到内层**又滑一次**，而且内层比外层晚 80ms 收尾、尾巴露在转场之后。
  瞬移 = 「书架滑进来时本来就在那一列」，这次切换从头到尾没被看见。
  ⚠️ `jumpTo` 里 `markVisited` **不能漏**（少了它目标页会以空 `Box` 被滑进来，用户看到一片空白），
  `switchJob` 也照旧要 cancel 并占位。

**刻意没做：**

- 顶部**不报失败数**。失败已经在逐行那句红字上（全页最响的东西），顶部报的是「还剩多少没下完」；
  失败项按口径算在「等待」桶里。要单独提示失败得另开一条（`WarningBanner` 放进列表当第一个 item，
  不能当 `Column` 的兄弟 —— 那会把列表视口硬移一截）。
- 不动底部那半边的既有位移：进多选时 `SelectionActionBar` 仍然占位（列表从底部再缩一截）。
  本次只消除了顶部这 56dp。

## 别踩回去

- ⛔ **别把两条叠起来**（112dp）—— 列表和空态会两头一起动。
- ⛔ **别改 `DownloadsSummaryBar` 的高度而不改 `SelectionToolbar`**（或反过来）。
- ⛔ **别把 `EmptyBox` 挪进新容器** —— `StateLayout` 的窗口居中补偿靠测量基准。
- ⛔ **别把右槽换成只有图标的键**。
- ⛔ **别给 `CountPillButton` 写成 `Surface(onClick = …)`**，也别关 `LocalMinimumInteractiveComponentSize`。
- ⛔ **别去掉 `ShelfViewModel.consumeTabRequest()`** —— 手滑换列后转屏会被拽回去。
- ⛔ **别把 `jumpTo` 换成 `select`**，也别漏了它里面的 `markVisited`。
- ⛔ **别把 `SHELF_CACHED_TAB` 写死成 2**，也别改 `SHELF_TABS` 的字符串（它是内层 pager 的 key）。

## 验收清单

| # | 通过的样子 | 失败的样子 |
|---|---|---|
| A1 | 队列非空 → 顶部一条：左 `[↓N] [⌛M]`、右 `已缓存 →` | 没有条；或数字与列表条数对不上 |
| A2 | 读数的字形 / 尺寸 / 色调与卡片状态行**逐值一致** | ⬇ 用了别的箭头，或图标比行里的大一圈 |
| A3 | 点浮起舱进多选 → **整条和列表一像素不跳**，内容换成「已选 0 项」+ ☑/✕ | 条或列表上下跳（写成了叠加，或两条高度不等） |
| A4 | 退出多选 → 换回读数，同样不跳 | 来回切几次累积偏移 |
| A5 | 删到只剩 1 条 → 数字一直跟着变；删空 → 条**仍在**、左槽变「队列为空」 | 条在删空的同一帧消失 |
| A6 | 空态图形/文案在**窗口垂直中心**，与改造前逐像素同高 | 空态比原来低约 28dp |
| A7 | 开液态玻璃 → 三颗胶囊各是一颗完整胶囊，不是同心药丸；水波纹不露圆角外 | 两个同心圆；或方角水波纹 |
| A8 | 读屏念得出「下载中 / 等待」，不是光秃秃的数字 | 只念数字（漏了 `iconDescription`） |
| B1 | 点「已缓存 →」→ 底栏高亮滑到书架，**书架滑进来时就已经在「已缓存」列** | 先显示「收藏」再横滑过去（用了 `select` 而不是 `jumpTo`） |
| B2 | 设置 → 存储 →「去下载页管理」→ 同一次点击 → 二级页弹掉 + 落在已缓存 | 没反应（漏了 `popBackStack`） |
| B3 | 到了已缓存后手滑回「收藏」，转屏 → **仍停在收藏** | 被拽回已缓存（请求没消费） |
| B4 | 杀进程冷启动 → 停在设置里选的那一页，不会自己跳 | 启动后自己跳一次 |
| B5 | 从没进过书架，第一次跳过去 → 已缓存列**有内容** | 一片空白（`jumpTo` 漏了 `markVisited`） |
| C1 | 空态那颗「去首页逛逛」照旧可用 | 被新入口顶掉或失效 |
