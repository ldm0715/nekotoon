# 变更记录索引

> **约定：每次改动单开一个文档，文件名直接用改动本身命名，本文只做索引。**
>
> 不要把所有改动往一个文件里堆 —— 那样单个文档会无限膨胀，最后没人看得下去。
>
> ⚠️ **这些文档主要是给后续的 agent 看的**，不是给人看的流程记录。所以重点只有两块：
> **为什么这么做**（尤其是被否掉的方案和否掉的理由）和**别踩回去**（已经踩过的坑）。
> 不要写流水账 —— 谁在什么时候做了什么，git log 里有。

## 怎么用

**写新文档时：**

1. 在 `docs/changes/` 下新建一个文件，**文件名就是这次改动**，用英文短名
   （如 `shelf-and-history.md`、`reader-gesture-fix.md`）—— 不加日期或序号前缀
2. 文档内**只写这一次改动**：做了什么、为什么这么做、踩了哪些坑
3. 末尾带一节 **「验收清单」**：本项目没有 UI 测试基建，界面行为只有真机能验。
   把「通过的样子」和**「失败的样子」**都写上 —— 失败的样子更有用，
   出问题时直接照着定位
4. 在本文件下面的索引表里加一行（索引里可以写日期，便于排序）
5. 文件名用英文（工具友好），标题和正文用中文

**读的时候：**

- 只想了解当前状态 → 看 [`../implementation-plan.md`](../implementation-plan.md)
  （**它描述「现在是什么样」，需要跟着改动同步更新**）
- 想知道某次改了什么、为什么 → 看对应的变更文档
- **改动某块代码前**，先搜一下有没有相关文档提到过坑；每篇末尾的「别踩回去」优先看

**职责边界：**

| 文档 | 内容 |
|---|---|
| `implementation-plan.md` | **当前**架构、技术选型、版本矩阵、文件结构、阶段状态 |
| `reader-api.md` / `api.md` | 接口契约（逆向产出，相对稳定） |
| `changes/*.md` | 某一次**具体改动**：为什么、踩了什么坑、末尾附真机验收清单 |
| `learning/*.md` | Android 开发知识笔记（按主题编号，与具体改动无关） |

---

## 索引

| 日期 | 文档 | 一句话 |
|---|---|---|
| 2026-09-17 | [phase-0-3-implementation](phase-0-3-implementation.md) | 从空目录到能读漫画：工程骨架、网络层、浏览详情、阅读器 |
| 2026-09-17 | [ui-and-ia-refactor](ui-and-ia-refactor.md) | 移植 OpenMinis 设计系统，重排导航结构，修好滑动手势与懒加载 |
| 2026-09-17 | [phase-4-shelf-and-progress](phase-4-shelf-and-progress.md) | Room 书架：收藏 / 浏览记录 / 阅读进度，`ready` 门禁保证恢复位置正确 |
| 2026-09-17 | [phase-5-line-pinning-and-image-domains](phase-5-line-pinning-and-image-domains.md) | 线路可固定、图片域名独立管理、阅读器页图域名降级链；修掉被限速器污染的 RTT |
| 2026-09-17 | [phase-6-downloads-offline](phase-6-downloads-offline.md) | WorkManager 整本下载 + 应用私有目录 + 断网阅读；短时效签名下的三条规则 |
| 2026-09-17 | [stateflow-stale-snapshot-clobber](stateflow-stale-snapshot-clobber.md) | 「阅读器永远转圈」的根因：`_state.value = _state.value.copy(suspend...)` 的陈旧快照覆盖 |
| 2026-09-17 | [design-tokens-and-work-safe-guard](design-tokens-and-work-safe-guard.md) | 色板/字号/间距/圆角四类 token；结束蓝绿两套强调色并存；封面收敛到 `AlbumCover` 并加防绕过测试 |
| 2026-09-17 | [settings-ia-and-screen-polish](settings-ia-and-screen-polish.md) | 设置页改二级菜单；详情页重排 + 内容预览九宫格；首页/底栏收尾；更正「不存在衬线」的误判 |
| 2026-09-17 | [refresh-strategy-pull-to-refresh](refresh-strategy-pull-to-refresh.md) | 四个列表页加下拉刷新；删掉「每次进设置页探测全部线路」；查证 `code=429` 不是 IP 封禁 |
| 2026-09-17 | [line-selection-model](line-selection-model.md) | 线路模型改成「固定一条 + 手动测速」；删掉全部自动探测与失败换线，根除自锁 |
| 2026-09-18 | [rate-limit-alignment](rate-limit-alignment.md) | 按官方 APK 提取的参数对齐限流：稳定缓存 key（根除 6 小时全量失效）、页级退避、下载前查缓存、图片并发 4→3 |
| 2026-09-18 | [manual-image-domain-only](manual-image-domain-only.md) | 删掉「失败自动换图片域名」的降级链；域名只由设置页决定，RTT 不再参与选择 |
| 2026-09-18 | [category-picker-refresh](category-picker-refresh.md) | 分类页换条件被 `if (loading) return` 静默丢掉（四个列表页共用）；点一级分类不再改筛选条件 |
| 2026-09-18 | [grid-list-toggle](grid-list-toggle.md) | 四个列表页加列表视图；排行榜单与分类选择器收成左上角筛选按钮，右上角视图切换；滚动静默状态与换条件回顶 |
| 2026-09-18 | [category-filter-cate-id-and-all-option](category-filter-cate-id-and-all-option.md) | 分类筛选从来没生效：参数名是 `cate_id` 不是 `cate`（服务端静默忽略）；选择器右栏加「全部」统一「更多」跳转 |
| 2026-09-18 | [search-history](search-history.md) | 搜索页加历史胶囊：点重搜、长按删单条、清空二次确认；输入框为空时盖住结果区 |
| 2026-09-18 | [hide-recents-content](hide-recents-content.md) | 设置新增「隐私」页：默认在最近任务里隐藏内容（Android 13+ 的 `setRecentsScreenshotEnabled`），不碰 `FLAG_SECURE` |
| 2026-09-18 | [detail-desc-section](detail-desc-section.md) | 详情页简介从最底部提到标签上方并加小标题；空值整块隐藏；隐蔽模式下连同简介一起收起 |
| 2026-09-18 | [detail-tag-block](detail-tag-block.md) | 详情页标签从 `AssistChip` 换成 24dp 自绘胶囊（行距 24→4dp），限两行 + 「展开」；换行数自己算，不用已弃用的 `FlowRow.overflow` |
| 2026-09-18 | [detail-tag-click-to-search](detail-tag-click-to-search.md) | 点标签跳搜索页并自动搜这个词；胶囊换回 32dp + 48dp 触达区（行距 4→20dp）；`search?kw=` 用查询参数并 `Uri.encode` |
| 2026-09-18 | [detail-tag-overflow-indicator](detail-tag-overflow-indicator.md) | 标签末行加「+N」胶囊填掉右边的大块空白并给出隐藏数量；`fitInLines` 加「只扣最后一行」的保留量 |
| 2026-09-18 | [download-queue-redesign](download-queue-redesign.md) | 下载拆成「详情页开关 / 下载队列页 / 已缓存」三处；加入队列不再等于立刻下载；应用层并发准入与取消竞态 |
| 2026-09-18 | [reader-redesign](reader-redesign.md) | 阅读界面重做：修好一直是死控件的进度滑块（上报与请求分成两条路）；阅读方式加「双页」（首屏独占）；顶栏加标题/收藏/下载；新增画面调节（灰度/饱和度/亮度/对比度）；阅读器改全屏 |
| 2026-09-18 | [favorite-groups](favorite-groups.md) | 收藏分组：虚拟「默认」+ 常驻胶囊条快切 + 带搜索的弹层找/管 + 长按多选；DB v2→v3；修好「取消收藏后再收藏会复活分组归属」 |
| 2026-09-18 | [motion-and-back-navigation](motion-and-back-navigation.md) | 动效 token（新增 `ui/theme/Motion.kt`）；页面转场参数，结束「四向相同的 700ms 库默认值」；首页「再返回一次退出」；搜索页去掉返回箭头并修好键盘遮挡 |
| 2026-09-18 | [tab-pager-navigation](tab-pager-navigation.md) | 四个 tab 从 NavHost destination 改成 `HorizontalPager` 的四页；二级页改由 NavHost 叠在上层（`SHELL` 空壳 + `pageChrome()` + `blockTouches()`）；滚动位置保活踩了三轮；**切 tab 掉帧仍未解决** |
| 2026-09-18 | [reader-entry-and-long-press](reader-entry-and-long-press.md) | 阅读器进场：黑底瞬时铺满 + 内容缩放淡入（修掉上一版「起点 85% 不透明 = 没有动画」的错误修法）；浏览记录 / 已缓存支持长按进详情 |
| 2026-09-18 | [list-row-icons-and-thumb-size](list-row-icons-and-thumb-size.md) | 区块标题竖线 / 「更多」箭头 / 详情页小标题图标；列表行元信息改成「图标 + 只留数值」（为放大缩略图腾出横向空间）；浏览记录加进度条；「已缓存」的删除挪到行尾；缩略图 56→72dp；排行榜去掉排名数字 |
| 2026-09-18 | [cover-status-badges](cover-status-badges.md) | 列表封面右上角加「已收藏 / 已缓存」角标；新增 `LocalLibraryIds` + 两条只读单表查询（**不能**复用 `observeFavorites` / `observeDone`）；书架「收藏」tab 关掉 ♥ 角标 |
| 2026-09-18 | [download-row-actions](download-row-actions.md) | 下载行重排：进度条和按钮收进封面右边那一列；`TextButton` 换成填充 / 描边两套真按钮 + 状态图标；缩略图 72→88dp（**封面尺寸跟着这一列的内容走**，不是全局常量） |
| 2026-09-18 | [settings-row-icons](settings-row-icons.md) | 设置主页 7 行入口各加一个行首图标；`icon` 参数**必填**（漏配 = 编译错误）；取 `onSurfaceVariant` 不用主色；二级页的单选 / 开关行不加 |
| 2026-09-18 | [shelf-time-and-card-meta](shelf-time-and-card-meta.md) | 书架显示收藏时间 / 最后观看时间；新增 `ShelfRow.addedAt` 与 `lastSeenAt`（**必须和 ORDER BY 同表达式**）；`AlbumCard` 的 meta 改成一项一行（网格卡片塞不下并排）；新增 `formatDate` |
| 2026-09-18 | [download-status-and-size](download-status-and-size.md) | 下载页状态行加状态图标 + 体积（**已下过的报真实字节、没下过的报估算值**，靠「约」字区分）；点「开始」的换位改 `animateItem()`；估算值抽成 `estimatedBytes()` 与体积确认框共用 |
| 2026-09-18 | [cached-tab-rework](cached-tab-rework.md) | 书架「已缓存」照搬下载页的行 / 按钮；加视图切换与网格卡片（**网格塞不下两个按钮，删除走长按菜单**）；加阅读进度条（`observeDone` 改 LEFT JOIN `reading_progress`）；收藏 / 浏览记录里没读过的行补上页码 |
| 2026-09-18 | [shelf-search-and-multiselect](shelf-search-and-multiselect.md) | 书架「浏览记录 / 已缓存」加搜索（按标题）与多选批量删除；**选中集必须与可见集求交**；删除浏览记录连阅读进度一起删（`@Transaction`）；选中标记收进 `AlbumCover`，不再另开一列；`SelectionToolbar` / `SelectionActionBar` 抽成共享件 |
| 2026-09-18 | [favorites-pin-and-multiselect](favorites-pin-and-multiselect.md) | 收藏列加搜索 / 多选（**仅限当前分组**）；分组条只显示**钉住的**（`默认` + 当前选中项永远在）；底部「移出分组」+「取消收藏」两个动作；DB v3→v4 加 `pinned`（**实体上必须带 `@ColumnInfo(defaultValue)`，只改迁移会装机崩**） |
| 2026-09-18 | [search-route-pattern](search-route-pattern.md) | 首页进搜索页预填 `{kw}` 并自动搜一次：`navigate()` 被传了 **route pattern** 而不是实例路由，`navArgument` 的 `defaultValue` 只在参数缺席时兜底；`detail-tag-click-to-search` 的检查项 C1 预言过却没执行 |
| 2026-09-18 | [secondary-page-content-color](secondary-page-content-color.md) | 暗色下二级页大片文字图标发黑（搜索页联想词"消失"就是它）：`LocalContentColor` 默认值是纯黑、**只有 `Surface` 提供**，而二级页的 NavHost 是 `Scaffold` 的兄弟节点；顺带修好阅读器顶栏/底栏（`Surface(color = 主题色.copy(alpha=…))` 解析不出 `on*`） |
| 2026-09-18 | [inner-tab-swipe](inner-tab-swipe.md) | 横滑只切**页面内**的 tab，大 tab 不再可滑（**把两个 pager 的可滑动性对调**，切换动画全保留）；新增 `rememberTabPager` 管「点/滑/`visited` 门禁」与 `Modifier.isolateHorizontalScroll()` 圈住分组条的手势；**程序化切换途中的中间页不算"访问过"** |
| 2026-09-18 | [app-lock](app-lock.md) | 隐私页新增**启动密码**（六位数字 / 九宫格手势二选一 + 指纹可选，两条路平级可切换）；`AppLockGate` 是项目第一个**替换内容**的启动前置门（未解锁时 `AppNavHost` 根本不组合）；凭据单独一个 DataStore 以便备份排除；`MainActivity` 因此继承 `FragmentActivity`；**1 分钟宽限**、**输错 5 次退出** |
| 2026-09-18 | [reader-entry-black-frame](reader-entry-black-frame.md) | 进阅读器会**闪出上一个 tab + 转圈**：黑底住在 `ready` 门禁里，而 `ReaderEnter = None` 依赖"第一帧就不透明"（`40f2695` 起就名不副实）；顺带把 `load()` 里的磁盘 IO 与**近千次 `HttpUrl` 解析**移出主线程、进度查询改并行 |
| 2026-09-19 | [reader-image-pipeline-off-main](reader-image-pipeline-off-main.md) | ⛔ **已被推翻**：Coil「三个上下文默认全挂主线程」是误读（fetcher / decoder 本来就在 IO 上），唯一生效的那行恰好挪走了**内存缓存同步命中**的前提。「改完更糟」的回归来源 |
| 2026-09-19 | [reader-chrome-and-zoom](reader-chrome-and-zoom.md) | 阅读器底栏加**缩放开关**（落盘，关掉不挂手势）；菜单进出加位移动画；★ **两条栏不能用 `Surface`** —— M3 的非点击 `Surface` 会挂 `pointerInput`，命中测试停在它那层，栏覆盖范围内拖动到不了下面的列表；顺带修 `scale > 1f` 与 `isZoomed` 阈值不一致导致的"整本划不动" |
| 2026-09-19 | [reader-page-placeholder](reader-page-placeholder.md) | ⚠️ 设计已被升级为「两层叠加」，见下条。页图占位从「一片黑、2 秒后才有一句提示」改成三级：`第 N 页` → `正在加载，请稍候`（带转圈）→ 官方那套 `图片较大` / `已等待 N 秒` |
| 2026-09-19 | [work-mode-switch-stale-images](work-mode-switch-stale-images.md) | 换显示级别后**标题变了、封面却没变**：请求是对的（日志实测 `size=24×24`），是 Coil 在内存缓存里命中了上一张原图。加 `memoryCacheKeyExtras(mode)` 把两种模式的条目分开 + 图片节点包一层 `key(mode)` 强制重建 |
| 2026-09-19 | [reader-perf-regression-and-placeholder](reader-perf-regression-and-placeholder.md) | **撤掉上一轮的错误线程搬家**（并证伪 Coil 那三个默认值的断言）；页码改成**常驻占位**、转圈延后到 2 秒；删掉每页的 `BoxWithConstraints`（lazy item 里子组合落在 measure 阶段）；进场层改 `ModulateAlpha`；`localPageCount` 的 `stat` 减半；新增 `ReaderLoad` 阶段耗时日志。**附实测方法论**：`gfxinfo` 的 `High input latency` 不可信、Choreographer 阈值是 30 帧 |
| 2026-09-19 | [reader-prefetch-and-jank-monitor](reader-prefetch-and-jank-monitor.md) | 「加载期卡顿」实测定位（JankMonitor 逐帧日志）：搜索/首页首帧组合 122~288ms、翻页掉帧为零但页图串行供给不足；上下滚动预热后两页（定长有界、与显示请求等价） |
| 2026-09-19 | [list-header-weight](list-header-weight.md) | 「下滑到底也看不到最后的内容」：`Column` 给非 weight 子项完整入站高度约束，搜索/详情/分类/排行四处「固定头部 + fillMaxSize 滚动区」兄弟结构溢出屏幕外；统一补 `weight(1f)`（一级 tab 四页早有正确示范与注释） |
| 2026-09-19 | [reader-zoom-lock-desync](reader-zoom-lock-desync.md) | 阅读器「没有缩放却整本划不动」：`zoomed` 锁与各 item `ZoomState` 真值失同步（放大切模式 / 缩放开关关再开）；补 `LaunchedEffect(state.mode)` 解锁 + 关开关时 `zoom.reset()` |
| 2026-09-19 | [r8-release-and-search-ime](r8-release-and-search-ime.md) | 掉帧治理收尾：release 打开 R8（debug 会把首帧组合成本放大 2~3 倍，实测 17 次→0 次掉帧）；搜索页去键盘逐帧重排；⚠️ 剩余「卡」是网络等待不是掉帧，先分清再修 |
| 2026-09-19 | [reader-progress-prefetch-and-zoom-float](reader-progress-prefetch-and-zoom-float.md) | ★ 进度条「只能点不能拖」= `blockTouches()` 每帧在 Main 通道 consume 所有 change，破坏了 M3 `Slider`（`DragGestureNode`）在 `PointerEventPass.Final` 的消费确认 → 转入 `AwaitGesturePickup` 后永远捡不起来；改为自绘进度条、在 `Initial` 通道消费。⛔ 顺带证伪「`valueRange` 每次重组新建对象」那条（`ClosedFloatRange` 有 `equals`）。进度条到不了最后一页是 `firstVisibleItemIndex` 的语义（末页比视口矮）→ 三种模式加尾页，**高度必须 ≥ 视口高 − 末页高**；单页/双页跳页改**瞬移**（原来 `animateScrollToPage` 会把中间每一页都加载一遍），预热抽成三模式共用、前后各 2 页；上下滚动模式放大时当前页**浮起成全屏单页**（与列表项**共享同一个 `ZoomState`**，捏合才不断档） |
| 2026-09-19 | [detail-preview-collapse-and-icons](detail-preview-collapse-and-icons.md) | 详情页内容预览改**默认收起**、点标题行展开（★ 附带收益：缩略图是**组合即请求**，收起状态下 8 张 lq 图**一个请求都不发** —— 所以收起必须是「结构上不组合」，不是「组合了再藏」）；「内容预览」小标题补 `SectionTitle` 图标（原来是一行裸 `Text`，是详情页唯一没有图标的标题）；阅读主按钮补书形前导图标 |
| 2026-09-19 | [detail-recommend-row](detail-recommend-row.md) | 详情页九宫格下方加「热门推荐」固定三张；数据源是 `act=ranking` 的**随机抽样模式**（`pool`/`limit`/`rand`，⚠️ 取自官方包反编译、**未实锤**，被忽略的下限是退化成周榜）；`rand` 取 `[1, pool-limit]` 在种子/偏移/开关三种解释下都成立；卡片走 `weight(1f)` 天然对齐三列网格，不满三张要补 `Spacer` |
| 2026-09-19 | [detail-back-to-home](detail-back-to-home.md) | 详情页顶栏加 🏠 一步回首页 —— 推荐栏会让详情叠很多层。要点是**两件事都要做**：pager 切回首页（tab 层在 NavHost 之下，popBackStack 碰不到它）+ `popBackStack(SHELL, inclusive = false)` 全清二级页 |
| 2026-09-19 | [proxy-guard](proxy-guard.md) | 启动时检测系统 VPN / HTTP 代理，没开就拦一道全屏提醒（退出应用 / 仍然继续），设置页「隐私」组里 opt-in、**默认关**。★ 三个关键点：① 标记必须是**进程**作用域（`rememberSaveable` 会被 instance state 恢复、抄 `AppLockGate` 的重锁会变成「切后台又提醒」，两个都否掉）② 「配置没读回来 / 检测没回来 / 测出来没开」**三态必须分开**，前两者渲染空 ③ `bootstrapDownloads()` 从 `App.onCreate` 挪到放行之后（WorkManager 自身残留任务仍照跑，是选择不是漏做）。`ACCESS_NETWORK_STATE` 本来就有 |
| 2026-09-19 | [storage-management](storage-management.md) | 设置页新增「存储」组 → 「存储管理」二级页，三块各有标题：**存储占用**（顶部整体堆叠条 + 五行明细 + 百分比）/ **缓存上限** / **清除缓存**。★ 三条：① **下载不是缓存**，只显示不给清（删除留在下载页，那里有完整链路和写满代价的确认）② **不做饼图** —— 设计系统只有单一蓝色强调色（`AccentSecondary` 与 `AccentTertiary` 几乎同色），四分类没有四色可用；且「已下载」占 90%+ 会让饼图退化成一大块加三根头发丝。堆叠条靠**透明度**分五段，圆点颜色必须和段一致 ③ 上限**下次启动才生效**（`DiskCache.maxSize` 是 `val`）。⚠️ 两处踩过的坑：**只有明细没有整体条**会被当成「没画图」，**百分比一律取整**会让小分类全部显示成假的 `0%`（用 `<1%` 那档）。⚠️ 实测效果比看起来弱：只管得住图片缓存，**缓存 key 稳定之后它才第一次真的有意义** |
| 2026-09-19 | [line-page-merge-and-probe-feedback](line-page-merge-and-probe-feedback.md) | 设置页「接口线路 + 图片线路」合并成一页「切换线路」；测速整体重做：**串行**、行内转圈、结果**分三档着色**（绿/橙/红）、**离开页面就停**。★ 三条：「单条测速像全部重测」有三个独立原因（**`probeOne` 重排 + 行无 key** / **跑完才一次性 update** / **零反馈**），一条都不是按钮没接线；**串行是正确性问题不是稳妥起见**（并发把排队时间算进 RTT，引 `phase-5` 那次踩过的坑）；取消走**组合作用域**而非 `viewModelScope`，且 `CancellationException` 必须重抛、状态归零要放 `finally`。⚠️ 速度三档边界**是估的**（没有实测数据），写在两个具名常量里；状态色走新的 `CompositionLocal`（M3 `ColorScheme` 没有这类槽位）。⚠️ 收尾时按用户反馈去掉三处重复信息：一级菜单那行的 summary（撑变形）、行内「当前使用中」、顶部「当前线路：xxx」—— 竖条已经说明选中了 |
| 2026-09-19 | [line-page-followup-banner](../changes/line-page-merge-and-probe-feedback.md) | ⬆ 并入上一篇（收尾按反馈改的三处）：**限速提示改成告警条**（`WarningBanner`：`errorContainer` 色底 + 图标 + `bodyMedium`，替换掉原来那行「谁看得见」的小字）、**提醒别反复测速**（会真实发请求、容易封禁；↻ 下面的 hint + ⓘ + 限速文案里的行动指令）、**探测顺序改成显示顺序**（原来按种子顺序探，转圈会在行间乱跳；图片域名同理要从 `imgDomains` 改成 `orderedImgDomains`） |
| 2026-09-20 | [doh-endpoint-list](doh-endpoint-list.md) | DoH 端点从**逗号分隔的单行输入框**改成**列表**：每条「序号 + 地址」、长按删除（带二次确认）、底部「添加端点」弹窗。★ 起因是用户报的那句「搞一个逗号换行，结果发现不能往后滑动」—— `singleLine` 输入框里长串既不能横滑也不能换行，末尾几条**永远看不见也编辑不了**。三条硬规矩：① **最后一条删不掉**（`dohEndpoints` 的语义是「空 = 用内置默认」，删掉最后一条会**静默回落默认值**）② 没写协议**自动补 `https://`**（缺协议的 URL 在 OkHttp 里直接抛，症状是"这条从来没成功过"，极难查；抽成可测的 `normalizeDohEndpoint`）③ 加/删都**必须走 `setDohEndpoints`**（它负责回灌 `DohDns` + 清 DNS 缓存，绕开就要重启才生效） |
| 2026-09-20 | [probe-pacing-and-cooldown](probe-pacing-and-cooldown.md) | 「测速完必触发 429」：一轮测速连着打**约 7 个 `app_config`**，而且走的是**刻意不挂 `ThrottleInterceptor`** 的探测 client（为 RTT 准）—— 全 App 最密的动作恰好绕开了唯一的限速网。改：① 两条之间固定 **1.2s** ② 整轮后 **60s 冷却**（从这轮**开始**计时，取消再重来也绕不过；接口和图片**共用时钟**；单条测速不受影响；冷却中 ↻ 变倒计时）。★ **本轮最重要的教训**：接口和图片本来是同一套逻辑却写了两遍，结果「只给接口加了间隔、图片忘了」—— 用户一句「两者不一样共用好多一样的逻辑吗，用一套代码」点破。已合并成 `probeSequentially`，间隔/串行/取消只有一处。⚠️ 1.2s 和 60s **都是估的**，服务端阈值不在 APK 里（`rate-limit.md` §5），**这轮改动没有被证明** |
| 2026-09-20 | [block-touches-vs-scroll-gesture](block-touches-vs-scroll-gesture.md) | ★ 「滑几下就滑不动，等一会又好」= `blockTouches()` **每帧消费 MOVE**，打死的不只是 M3 `Slider` —— `ScrollableNode` **和 `DraggableNode` 是同一个 `DragGestureNode`**（`Scrollable.kt:294`），列表一样死在 `PointerEventPass.Final` 的消费确认上（`Draggable.kt:913-918` → `AwaitGesturePickup` 要求「某一帧全未消费」才复位，`:948`）。**为什么时好时坏**：① 第一帧就跨过 slop（甩）② `startDragImmediately() = isScrollInProgress`，让「惯性中接手」在 Initial 就进 `Dragging`、整段跳过判定（`Scrollable.kt:934`）—— 连着甩落在惯性里所以「能滑」，停一下再慢拖就「坏」。改：**只消费 DOWN**（挡点击穿只需要它，`detectTapGestures` 的 `requireUnconsumed` 默认 true，`TapGestureDetector.kt:311`）。⚠️ 消费标记**跨 pass 保留且跨节点共享**，所以「换到 Initial 通道消费」也救不了，任何时机消费 MOVE 都不行。⚠️ 新取舍：二级页顶栏竖拖可能拖穿到下面 tab 层。⛔ 同批排除：`atrace_finger.txt` 里 66 次 runnable 搁浅（最长 696.9ms）是**真的**，但那是掉帧，与「滑不动」无关，别互相解释 |
| 2026-09-20 | [nav-return-reruns-launchedeffect](nav-return-reruns-launchedeffect.md) | 「搜索结果点进详情再返回，列表回到顶部」= **`LaunchedEffect` 在返回时重跑**。根因是两条注释里同一个错误前提：「一次进页只跑一次，因为 ViewModel 也是新实例」—— 返回时本页是**重新组合**的（`LaunchedEffect` 每次开始组合都会启动），而 VM 挂在 `NavBackStackEntry` 上**没有**重建。两条路径：① `AlbumListPane` 的视图对齐 effect 假定「首次组合两个 state 都是 0」，实际 `rememberLazyGridState` 是 `rememberSaveable`（`LazyGridState.kt:81`），返回时已恢复成 12 而列表那边是 0 → **用 0 覆盖了 12**；② `SearchScreen` 的 `LaunchedEffect(initialQuery)` 返回时重搜一遍（**白打一次接口**，且 `pager.refresh()` 清空列表又归零）。★ **分类/排行同组件却没事**，因为它们常驻组合、永不保存恢复 —— 「别处没症状」不能推出「组件没问题」，这里恰恰相反。⛔ 否掉「源下标是 0 就跳过」：切过视图再返回时两边都有下标，仍会互相覆盖，只有「区分首次组合」是准的 |
| 2026-09-20 | [cover-status-badges](cover-status-badges.md) | ⬆ 并入上一篇：列表封面补上第三档角标「**加入队列**」—— 原来只有 ♥ / ⬇✓，加进队列的书**一个标记都没有**。语义直接沿用 `DownloadDao.observeQueue()` 里现成的那句划分（「下载页的队列 = **所有还没下完的**」）→ `cached` 用 `status = 'DONE'`、`queued` 用 `status != 'DONE'`，**互斥且互补**，正好共用右上角同一个位置（`DownloadDone` ⬇✓ vs `Download` ⬇）。⚠️ `queued` **不能**收窄成 `IN ('QUEUED', …)`：`RUNNING` / `PAUSED` / `FAILED` 会掉出集合，而两档共用位置 → 那些书变成「一个标记都没有」。⚠️ 两档必须 `else if`，拆成两个 `if` 会并排挂两个、把右上角撑开。⚠️ 已知观察点：列表视图角标只有 16dp，⬇ 与 ⬇✓ 可能小到分不出来 |
| 2026-09-20 | [download-location-saf](download-location-saf.md) | 用户自选下载目录（SAF 目录树）+ 改路径后**立即后台迁移**。★ **推翻了 `phase-6` 里「不做 SAF」那条决定** —— 当初换来的只是「文件管理器里可见」，现在换成**卸载重装/清数据之后内容还在**，才值得付那笔失败面。三条硬规矩：① **只在目标整本复核通过后才删源**（取消/断电/空间不足的最坏结果是多一份副本，永不丢数据）② **`meta.json` 和页文件同等地位**，必须进复核条件（丢了它尺寸复核发现不了，而 `isComplete` 会全部失效）③ **`isOurJunk` 的严格正则不许放宽**（用户自选文件夹里一个 `page_mine.img` 会被误删，**这是唯一会伤到用户数据的坏法**）。⚠️ 最贵的坑：**AOSP `renameDocument` 撞名不报错，它静默改名成 `page_00000 (1).img`**（`FileUtils.buildUniqueFile`），失败时才抛 `IllegalStateException`、不回 null —— 认不出的表现是「这一页永远下不完、磁盘一直涨」。`commit()` 四步（关流→删同名→改名→**查 `COLUMN_DISPLAY_NAME` 复核**）一个都不能省，且那步复核**不能靠解析 docId**（provider 私有格式）。⚠️ 目录同理：`createDocument` 对已存在目录会造出 `{aid} (1)` 孤儿。⚠️ `DocumentFile` **一次都不用** —— 读走一次 projection query（1 IPC/本 vs `listFiles()` 的 N+1），这是当初「SAF 慢」那条理由失效的原因。⚠️ 全 `suspend` 顺手引入新坑：调用点 `runCatching{}.getOrNull()` 会吞掉 `CancellationException`。⚠️ v1 **不做通知/前台服务**，迁移可中断续跑，进度走 `WorkInfo.progress`。★ 上线当天就被报「迁移太慢」→ **先量地板**（`/sdcard` 纯 FUSE 建 250KB 文件只要 16ms，我们跑 150ms）**再埋点**，拿到逐项：`rename` 65ms + 「查同名」28ms + 「查改名落到的名字」7ms = **100ms/页，占 55%，全是原子改名的代价**。迁移改成直写（前提是它自带尺寸复核兜底、且成功前 `store` 指向源）→ **150ms → 89ms/页，45s → 31s**；**下载那条路一个字不动**（那里没有第二个信息源，半截文件会被当成已下好的页）。⚠️ 顺带修掉一个真 bug：原来「单本失败继续搬」会让没搬成的那本被落在源里而应用只盯着目标 |
| 2026-09-20 | [webdav-backup](webdav-backup.md) | 设置新增「备份」组：把**收藏 / 分组 / 作品元数据**手动备份到用户自己的 WebDAV 服务器（可选功能，全手动）。★ **「成功」的判据是三道门全过**：PUT 2xx → **回读比 SHA-256**（不是字节数）→ 解码且计数一致；先校验通过**再**写设置。发布流程 `GET 留底 → PUT .tmp → 校验 → MOVE → **再 GET 复核正式名**`，最后那一步不许省：只信返回码，遇到「201 但没真搬」的服务器就会报成功而服务器上还是旧那份 —— 同 SAF 那次 `renameDocument` 静默改名。⚠️ **必须带作品元数据**：`favorites` 表只有 aid，而书架收藏列表是 `favorites JOIN albums` 内连接 —— 只导 aid 的坏法是「首页满屏 ♥、收藏 tab 空空如也」。⚠️ 分组**只能用名字当身份**（`favorite_groups.id` 是本机自增，`createdAt` 在同一次 `setGroups` 里也不唯一）。⚠️ 恢复**只增不删**、**没有「恢复最新」的快捷入口**，确认框放在「拉下来解码之后」好让数字来自真实内容。⚠️ 不允许自己设 `Accept-Encoding`（会关掉 OkHttp 的透明解压 → 校验必然假失败）；`followRedirects(false)`，配套动作是 **PROPFIND 目录前先过 `collectionUrl()` 补末尾斜杠**（**注意：这条是协议正确的加固，不是某次报障的结论，别当根因用**）；401/403 文案不许合并；`albumsOfFavorites` 必须用子查询（SQLite 的 999 参数上限）；`http://` 是**合法但要二次确认**。★ **三个真机报出来的 bug**：① **`setXIncludeAware` 在 Android 上无条件抛 `UnsupportedOperationException`**（AOSP 源码实锤，`javax/xml/parsers/DocumentBuilderFactory.java:459`）—— 我把它放在 `runCatching` 外面，工厂建不出来 → **所有 XML 解析全灭**，症状是「测试连接成功、一列目录就报读不出来」（`probe()` 不解析 body）；② **`launchSingleTop` 把返回栈压平** —— 整个设置二级页是同一个导航目的地，加上它会让「备份 → 选择文件夹」变成**替换**栈顶，一按返回直接弹回设置页；③ 兜底错误只写「读不出来」把解析器的诊断全吞了，导致只能猜（而且**我猜的两个都是错的**——真凶是读本机 SDK 源码才找到的）。★ 文件夹改成**点着选**（`WEBDAV_FOLDER` 浏览页 + MKCOL 新建）：入口地址填服务商给的，文件夹从入口往下点 —— 因为「地址」和「文件夹」之间**没有通用切分点**（坚果云的 `/dav` 是固定前缀），光拆两个输入框解决不了。老配置 folder 为空 → 行为不变，**不需要迁移**。DB schema **一个字没动**，没有 migration。新增本项目第一个非 junit 的测试依赖 `mockwebserver`（400 个单测）|
| 2026-09-20 | [cover-caption-category-and-pages](cover-caption-category-and-pages.md) | 网格卡片把**类别 / 页数搬到封面底部**（两枚半透明黑胶囊，类别靠左、`67P` 靠右，`pages=0` 不画）；删掉 `defaultCardMeta` → 文字区只剩标题、卡片矮一行；`RecommendRow` 里显式传的 `meta` 随之变成纯重复，删掉。★ **右边那枚胶囊不能带 `weight`**：两块都带时 `Row` 均分宽度，`同人誌／漢化` 明明放得下也被截成 `同人誌／…`（`MetaLine` 记过同一个坑）—— 左边 `weight(1f, fill = false)`、右边不设权重，剩下的才是类别的上限。⚠️ 是**搬走不是两处都留**；列表视图与「已缓存」tab 一个字没改（72dp 缩略图上叠字是纯损失）|
| 2026-09-20 | [about-github-link](about-github-link.md) | 设置页「关于」加**GitHub 仓库**一行（原来只有灰的「版本」），`LocalUriHandler` 跳外部浏览器。⚠️ **`runCatching` 不能删**：`AndroidUriHandler.openUri` 直接 `startActivity`、**不先 resolve**，一个浏览器都没有的设备上抛 `ActivityNotFoundException`，不接就是**点一下崩一次**；也**因此不需要**给 manifest 加 `<queries>`。⚠️ 摘要只写 `owner/repo`（`GITHUB_REPO` 从 `GITHUB_URL` 截出来）—— 那一格带 `weight(1f)` 且末尾省略，放整条 URL 会被截成 `https://github.com/ldm0715/wnacg…`，截掉的正好是唯一能认人的仓库名 |
| 2026-09-20 | [settings-avbox-alignment](settings-avbox-alignment.md) | 设置页第二轮对齐 AVBox。★ **卡片底色取错槽位**：AVBox 的 `cardContainer` = `surfaceBright`（深色 tone **24**），本项目第一轮用 `surfaceContainerLow`（深色 12）—— 正好是 AVBox 的**页面底**，所以深色整页塌成一块；`remapNeutrals` 现在显式接管 `surfaceBright`（深 24 / 浅 100）。★ **「按钮断层」** = 药丸按钮悬在 `SettingsContentCard` 里，每页塞法还不同；统一成三条规则：提交型主动作 → `PageActionButton` 通栏铺页面（与分组间 **12dp**，不是 28）；重置类 → 头卡右侧动作、**始终显示不可用置灰**；「添加一项」→ 列表末行 `SettingsActionRow`。★ 骨架统一（线路页 `LazyColumn`→`Column`；恢复/文件夹页的私有行组件删除；`KeyboardArrowRight`→`ChevronRight`）。★ 主题页照搬 AVBox 五件套（分段模式 / 自定义主题开关 / 8 张真实配色色卡 / HSV 取色器 / 9 种风格），数据模型改四元组 `(source, mode, seed, style)`，旧色板 id **读取时**迁移（`resolveThemeSeed`，有单测）。⚠️ **推翻了 `ui-refresh.md` 否掉的三项**（系统动态取色、自定义种子色/风格、分段连体卡）—— 用户拍板，别改回去；系统取色 scheme **仍要过 `remapNeutrals`**（M3 浅色 `surface` 与 `surfaceBright` 同为 98，不过就卡片消失）。★ 文案狠删，五条安全/数据后果压成一句保留（马赛克仍缓存原图、路由器代理测不到、http 明文、恢复不删本地、别选相册/同盘占两份）。⚠️ 抽屉面板底色仍是 `background` 不是 `surfaceContainer`（本项目把后者映射成卡片色，改了卡片会塌进面板） |
| 2026-09-20 | [ui-refresh](ui-refresh.md) | 界面现代化改造：对齐 AVBox（= **Google 官方 Material 3 Expressive**）的观感 + 设计令牌统一 + 多套预设配色。★ 工具链大跳：AGP 8.13.2→**9.3.2**、Gradle 8.14.3→**9.7.1**、compileSdk 36→**37**、Compose BOM→2026.09.00、material3 1.4.0→**1.5.0-alpha28**（显式覆盖 BOM，会把 foundation/ui/runtime 整条拉到 `1.13.0-alpha01`）。⚠️ **Kotlin 2.3.21 不用升**（原以为要 2.4.x，实测够），Room / WorkManager / Coil / OkHttp / navigation / KSP / DataStore 一个都没升 —— compileSdk 37 只是**解锁**它们的上限，不是要求升。★ 三个没料到的坑：① **AGP 8.x 与 Gradle ≥ 9.6.0 硬冲突**（AGP 依赖的 `InternalProblems` 是 Gradle 内部 API，9.6 移除），所以计划里「先只升 Gradle 好二分定位」那一步**根本做不到**，两者必须一起升；② **没有 `platforms;android-37` 这个包** —— Google 从 API 37 起按小版本发布，只有 `android-37.0/37.1/37.2`，而 AGP 把 `compileSdk = 37` 解析成 hash `android-37`，**必须同时写 `compileSdkMinor = 0`**；手解压的平台还缺 `package.xml`，AGP 认不出会**自己再下一份**到 `android-37.0-2` 并报 `inconsistent location`；③ 删掉多余目录后不 `./gradlew --stop`，KSP 会拿着已删路径报 `Failed to transform android.jar`。★ 令牌层：新建 `Sizes.kt`（**刻意不叫 `Size`** —— 与 `androidx.compose.ui.geometry.Size` 歧义），`AppShapes.Sheet` 24→20，8 处 `MaterialTheme.shapes.medium` 收敛到 `AppShapes.Card`（消除双轨），`Type.kt` 从「M3 默认 + 两处 copy」改成**显式字号阶梯** —— 因为 material3 是 alpha，`Typography()` 的默认值随时会变**而且不会有任何编译错误**，那等于把排版交给依赖版本决定；`titleLarge` 22→18，`headlineSmall` 明确为 24/32/Bold 的**唯一**页面大标题。★ 配色：7 套预设色板由种子色派生（materialKolor 5.0.1）；**中性族不直接用生成值** —— 生成的 `surface`(tone 98) 与 `surfaceContainerLow`(96) 只差 2 档，而本项目零阴影、整套层次全靠明度差（差 2 档等于没有层次，正是「卡片浮不起来」的成因），所以用 `TonalPalette` 按**固定明度档**（浅 95/100/97、深 6/12/17）+ 种子色相重算。★ 页面语言：设置/书架/下载三个 tab 的「白卡片头部 + 分割线」→ 大标题直接画在页面底色上；封面铺满整张卡 + 底部黑色渐变 + 白字标题压图上，**顺带修掉「卡片高矮不一」**（卡片高度只由 `aspectRatio` 决定，与标题行数无关）；组内分割线全删（`showDivider` 从 13 个文件移除，靠行高 12→16dp 分隔）；底栏选中态加一档字重。⚠️ 可换配色打破了「窗口底色是编译期常量」的前提：`DataStore` 异步、`onCreate` 里读不到 → `SettingsStore` 加 `SharedPreferences` **同步镜像**，**只给冷启动窗口底色用**，界面上的主题状态仍走 Flow（两套状态会坏事）。⚠️ `AlbumCover` 新增 `title` 参数后**脱敏责任仍在调用方**（`WorkSafeGuardTest` 的规则是「渲染 `xxx.title` 的文件必须调 `maskedTitle`」）。⛔ 否掉：Miuix / HyperOS 路线（那份 `miuix-migration-plan.md` 作废）、**浮动玻璃底栏**（故不引 `capsule`/`backdrop`，别加用不上的依赖）、底栏 indicator 改回 `secondaryContainer`（`settings-ia-and-screen-polish.md` 里「底栏太重」的理由仍然成立，改用字重表达选中）、AVBox 的分段连体设置卡（首/中/末卡不同圆角要把行位置从 13 个文件一路传进来，12dp 小圆角档位上收益有限）、自定义种子色 / 配色风格选择器。新增 `PaletteContrastTest`：WCAG 对比度 + 色板可分辨性，纯 JVM，**一次验完 7 套 × 明暗两套** —— 这是不启 App 也能证明「预设色板不会选出看不清的组合」的唯一手段 |
