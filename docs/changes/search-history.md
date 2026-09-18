# 搜索历史

搜索页加历史记忆：搜过的词以**胶囊**留在页面上，点一下重搜、长按删单条、
右上角「清空」整表清空。

## 为什么做

搜索页在此之前**完全不留痕**。联想词只在输入过程中出现（300ms 防抖 + 一次接口），
输入框一清空就只剩一句「输入关键词开始搜索」—— 上次搜了什么、搜到第几个词，
全靠用户自己记。而搜索是这个 App 里唯一能按关键词找作品的入口。

## 做了什么

| 位置 | 改动 |
|---|---|
| `data/prefs/SearchHistory.kt`（新） | `mergeSearchHistory` / `removeFromSearchHistory` / `encodeSearchHistory` / `decodeSearchHistory` —— 纯函数，为的是能在 JVM 上单测 |
| `data/prefs/SettingsStore.kt` | `SEARCH_HISTORY` 键 + `searchHistory` Flow + `addSearchHistory` / `removeSearchHistory` / `clearSearchHistory` |
| `ui/search/SearchViewModel.kt` | `history` StateFlow；`search()` 里记一笔；`removeHistory` / `clearHistory` |
| `ui/search/SearchHistoryBlock.kt`（新） | `SearchHistoryBlock` + 私有 `HistoryChip` |
| `ui/search/SearchScreen.kt` | 根节点包一层 `Box`、if/else 多一个分支、自建 Snackbar 宿主、清空确认框 |
| `app/src/test/.../data/prefs/SearchHistoryTest.kt`（新） | 13 条用例 |

`AppContainer.kt` / `AppNav.kt` / `build.gradle.kts` / `libs.versions.toml` **零改动**，
无新依赖。

## 几个刻意的决定

### 存 JSON 数组，不是逗号拼接

`imgDomains` / `dohEndpoints` 是 `joinToString(",")` + `split(',')`，但搜索历史**不能照抄**：
搜索词里带逗号是常态（「護士, 制服」），拼起来再 split 会把一条撕成两条。

`SearchHistoryTest` 里有一条 `含逗号的关键词不会被拆开`，它的唯一存在目的就是防这个「优化」。
同一组测试还钉住了「损坏的 JSON 退回空列表」—— 不让一条坏记录把搜索页打挂。

### 纯 `List<String>`，不是带时间戳的 record

顺序已经由列表顺序表达（index 0 最新），界面上不显示时间。
`LineRecord` 之所以是 record 是因为 `rttMs` 是真实数据，历史没有对应的东西,
加时间戳只会多一个序列化器、一段解码兼容面和一堆字节。

### 合并写在 `edit {}` 的 lambda 内部，且不提供 `setSearchHistory(list)`

`DataStore.edit` 内部是单 actor + 最新快照，读改写必须在事务里。
调用方先读 `history.value`（`stateIn` 出来的，比落盘状态晚一个收集周期）再整体写回，
会在「长按删 A」和「搜 B」挨得够近时把 B 的写入整个盖掉 —— 表现为**刚搜过的词没进历史**，
且只在快机器上偶发。

和 [`stateflow-stale-snapshot-clobber`](stateflow-stale-snapshot-clobber.md) 是同一类味道
（读-改-写 + 陈旧快照），区别是那次在 UI 层、这次在存储层，而且这次 VM **只写不读**。

所以三个 mutator 全部写成 `edit { prefs -> ... decode(prefs[KEY]) ... }`，
**没有** `suspend fun setSearchHistory(list: List<String>)` 这种签名 —— 那个签名本身就是这个坑。

### 只有 `search()` 记录历史，`onKeywordChange` 绝不记

否则历史会被 `護` / `護士` / `護士服` 这类前缀塞满 —— 去重按全等匹配，拦不住前缀。

点历史胶囊走的是 `search(term)`，所以会**再记一次**把它顶到最前。
这正是 `mergeSearchHistory` 必须「去重 + 前插」而不是「已存在就跳过」的原因。
`applySuggestion` 走的也是 `search()`，所以点联想词自动进历史，一行代码没加。

### 历史插在 if/else 链的**第二位**（在 `submitted` 之前）

```
联想词 → 历史 → 空态 → 结果
```

搜完「護士」再清空输入框时，`submitted` 仍然是「護士」，结果列表照旧显示。
历史若排在 `submitted.isBlank()` 后面就**永远看不见** —— 而「输入框为空时盖住结果区」
正是这个功能本身。判定条件是 `keyword.isBlank() && history.isNotEmpty()`：
只看 `keyword`，一打字就立刻让位，哪怕联想词还没回来（那个请求有 300ms 防抖）。

历史为空时（首次安装 / 刚清空）行为与改动前**完全一致**，`EmptyBox` 仍然可达。

### 最新一条**不做**高亮

`secondaryContainer` 在本 App 有明确语义：`Colors.kt` 标注「FilterChip 选中态与
NavigationBar indicator 取的就是这个」，`ListToolbar.kt` 又把它钉成「筛选条件生效中」。
拿它标「最近搜过」会被读成「这条胶囊当前被选中」，是个假状态。
新旧顺序已经由位置（最前）表达，不需要额外视觉。

### 单条删除不确认、清空要确认 —— 这个不对称是有意的

单条误删的代价只是重打一次词，而清空不可逆。所以长按即删 + 一条 Snackbar 提示，
清空则必须过 `AlertDialog`（照 `DownloadTab` 的删除确认形态）。
`ShelfViewModel` 上那句「不可逆。调用方必须先弹 AlertDialog 二次确认」是同一个原则。

### 不做乐观更新

删除后不在 VM 里 `_history.update{…}`。两个真相源会在写失败时让胶囊
「删掉又弹回来」，比一个 DataStore 往返的延迟（毫秒级，肉眼无感）难看得多。

### 不为 Snackbar 加 CompositionLocal

全工程此前没有任何 `SnackbarHostState` / `Snackbar` / `Toast`，`AppNav.kt` 的 `Scaffold`
也没有 `snackbarHost` 参数。把宿主提到那一层，要么加一个 CompositionLocal，
要么从 `HomeScreen` 一路透传参数。本项目唯一的 CompositionLocal（`LocalWorkMode`）
是**内容安全红线**，不为一句提示破这个口子 —— 所以在 `SearchScreen` 内部自建。

不用 `Toast` 的理由：那会是全 App 唯一一个 Toast，不吃 M3 主题，
Android 12+ 观感与其它提示不一致。

顺带一提，M3 `Snackbar` 的默认形状取 `MaterialTheme.shapes.extraSmall`，
而本主题把它映射到 `AppShapes.Button`（10dp）—— **不做任何定制就自动符合设计系统**。

### 不新建 repo

`SearchViewModel` 直接调 `container.settings`，和它在同一个文件里读 `searchViewMode`
的做法一致。`data/repo/` 那几个类的构造函数都是 `(service | dao, client, json, …)`，
存在意义是封装网络 / 磁盘 I/O 和错误策略；一个只有三个一行透传方法的 DataStore 包装层
不承担任何这些职责。

## 踩到的坑

### 1. 胶囊区不加 `verticalScroll` 会被裁掉**而且滚不到**

外层 `Column` 是 wrap-content（`SearchScreen` 里原本就记着这条），祖先链上没有任何
可滚动节点。20 条长词在横屏 / 窄屏下能堆到 560dp 以上，超出视口的部分会被直接裁掉 ——
因为没有可滚的地方，**永远够不着**。

给胶囊区的父 `Column` 挂上 `verticalScroll(rememberScrollState())` 之后，
滚动节点拿到「视口高 − 标题行」的有界约束，自己封顶自己滚。
这不是嵌套滚动冲突：同分支里没有 `LazyColumn`（联想词和结果在**另外两个分支**，
永不与历史同时组合）。

否掉的方案：单行横向滚动 `Row`。优点是不会长高，但 20 条里大部分词在屏幕外，
只有一个没有任何提示的隐含手势，与「以胶囊形式展示历史」的意图相悖。

### 2. `Surface(onClick = …)` 拿不到长按

M3 `Surface` 的 `onClick` 重载**没有** `onLongClick` 槽位。要长按只能：
无 `onClick` 的 `Surface` + 自己挂 `Modifier.combinedClickable`。
`combinedClickable` 默认取 `LocalIndication`，所以水波纹照旧；
`hapticFeedbackEnabled` 默认 `true`，长按自动震一下，不用手工调 `HapticFeedback`。

不需要 `@OptIn(ExperimentalFoundationApi::class)` —— 本工程解析到的是
foundation 1.11.4（BOM `2026.06.01`），`combinedClickable` 的全部重载都没有 opt-in 标记。
需要 opt-in 的是 `FlowRow`（`@ExperimentalLayoutApi`，`DetailScreen` 已有先例）。

### 3. `Modifier.clip` 必须在 `combinedClickable` **之前**

`Surface` 的 `shape` 只负责画自己的底色，水波纹是 `combinedClickable` 的 indication 节点
画在**它自己的**节点边界内的。不先裁的话，一个方角波纹会盖在圆角上。

### 4. Snackbar 的 `BottomCenter` 需要祖先 `fillMaxSize`

`Box` 若不 `fillMaxSize()`，它就是 wrap-content（高度 = `Column` 的高度），
底部对齐的 Snackbar 会飘在**内容**底部而不是屏幕底部 —— 历史只有一两条时最明显。

### 5. 弹窗和 Snackbar 的 state 不能放在分支里

历史分支一旦被清空就不再组合，`remember` 的 `showClearDialog` 会跟着一起没
（弹窗自己关掉、Snackbar 断在半路）。两个 state 都声明在**顶层、`Column` 之外**。

### 6. 胶囊的触达区：视觉 32dp / 触达 48dp

`HistoryChip` 与 `ListToolbar.FilterButton` 视觉高度一致（32dp），但后者靠
M3 **可点击 `Surface`** 内部的 `minimumInteractiveComponentSize` 撑开热区 ——
换成 `combinedClickable` 就没有那层了，必须自己显式加 `Modifier.minimumInteractiveComponentSize()`。

因此 `FlowRow` 的纵向 `spacedBy(8.dp)` 量出来的是**视觉**行距 24dp
（胶囊上下各 8dp 透明触达区 + 8dp 间隙），与 M3 `FilterChip` 摆在 FlowRow 里的观感一致。

## 已知并接受的残留风险

`search()` 里那次历史写入是 fire-and-forget 的 `viewModelScope.launch`。
搜完立刻返回（`popBackStack`）会让 `viewModelScope` 被取消，这次写可能丢。
最坏结果就是那一次搜索没被记住，无一致性损害 —— 不值得为它改用 `container.appScope`。

## 测试

`./gradlew :app:testDebugUnitTest` 通过（含既有的 `WorkSafeGuardTest`）。

`SearchHistoryTest` 的 13 条用例，每条都对应一个会**静默退化**的行为
（不写测试也不会报错，只是用户会发现「刚搜过的词不见了」或「历史越来越长」，
很难倒查到原因）：顺序即新旧、重复搜索去重前插、超过上限丢最旧的、
空串 / 纯空白不入库、入库前 trim、含逗号不被拆开、删不存在的词是 no-op、
输出不被重排、损坏的 JSON 退回空列表。

`SearchViewModel` 和 Compose UI **没有测试** —— 前者构造要 `AppContainer`
（`Context` + Retrofit + Room + Coil），后者没有 `ui-test-junit4` 依赖。
界面行为靠真机清单。

真机验收清单见 [`checklists/search-history.md`](../checklists/search-history.md)。
