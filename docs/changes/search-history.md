# 搜索历史

搜索页加历史记忆：搜过的词以**胶囊**留在页面上，点一下重搜、长按删单条、
右上角「清空」整表清空。

> ⬆ **上限已可配**（20 / 30 / 50，默认档仍是本文写的 20 条），并且**超过 30 条会折叠**成
> 「+N」胶囊 —— 见 [`search-history-limit.md`](./search-history-limit.md)。
> 本文是那一轮的实况记录（上限 20、`SearchHistoryTest` 13 条），不随这次改动更新。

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

### 7. 回车那一刻，输入法会把同一个词**再提交一次**（2026-09-23 补）

现象：打完字**立刻按回车**，结果列表出来之后过一会儿，联想词又盖上来。

根因是**两步提交**：输入法按「搜索 / 回车」时先提交 composing 文本
（那一下会走 `onKeywordChange`，起一个 300ms 防抖 job），紧接着才是
`onSearch` → `search()`。而 `search()` 只清了 `_suggestions`、**没有取消那个 job** ——
300ms 后它照常落地，把刚搜出来的列表盖掉。

改法两条，缺一条就漏一个缺口：

- `search()` 里 `suggestJob?.cancel()` —— 管**在途 job**（提交那一瞬间
  `_submitted` 还是旧值，下面那条判据拦不住它）
- `onKeywordChange()` 对「输入框内容 == `_submitted`」直接跳过 —— 管**原值重复提交**
  （这时根本没有在途 job），顺带省掉一次白费的请求

⚠️ **别再让 `suggestJob` 只有 `onKeywordChange` 那一处 cancel。** 「提交」有四个入口
（回车 / 放大镜 / 点联想词 / 点历史胶囊），它们全都汇进 `search()`，取消写在那里才盖得住。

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

真机验收清单见 本文末尾的「验收清单」。


---

## 验收清单

## A. 记录历史

- [ ] **A1** 首页点搜索栏进搜索页 → 输入 `護士` → 点搜索（或按 IME 的搜索键）
  - ✅ 出结果列表
- [ ] **A2** 把输入框里的字**删干净**
  - ✅ 出现「搜索历史」区块，`護士` 是第一个胶囊
  - ❌ 仍然是结果列表 / 仍然是「输入关键词开始搜索」→ 历史分支的位置或判定条件写错了
- [ ] **A3** 返回再进来一次 → 历史还在

## B. 显示时机 ← 最容易错的一组

- [ ] **B1** 在输入框里打**一个字**（如 `護`）
  - ✅ 历史区块**立刻消失**，让位给联想词（或加载中的结果）
  - ❌ 要等联想词回来才消失 → 判定条件写成只看 `suggestions` 了，
    应当只看 `keyword.isBlank()`
- [ ] **B2** 再删干净 → 历史区块**立刻回来**
- [ ] **B3** 输入框**非空**时历史区块绝不能出现
- [ ] **B4** 历史为空（刚清空 / 首次安装）且输入框为空
  - ✅ 显示「输入关键词开始搜索」
  - ❌ 空白一片 → 空态分支被历史分支吃掉了
- [ ] **B5** 用中文输入法打完字，**立刻**按回车 / 搜索键（趁防抖没走完）
  - ✅ 结果列表出来之后**再停 2~3 秒**，也不会有联想词盖上来
  - ❌ 联想词过一会儿冒出来 → `search()` 里少了 `suggestJob?.cancel()`
  - ℹ️ 放大镜、点联想词、点历史胶囊三条入口各试一次（都汇进 `search()`）
- [ ] **B6** 打字后**不**按回车
  - ✅ 联想词照常出现 —— 别为了修 B5 把联想功能整个改没了

## C. 长按删除

- [ ] **C1** 长按某个胶囊
  - ✅ **没有**确认框，胶囊直接消失
  - ✅ 底部弹一条 Snackbar 显示「已删除」
  - ✅ 长按时手上有一下震动反馈
  - ❌ 弹出确认框 → 长按走错分支了
- [ ] **C2** 长按的瞬间要能看出来按的是哪个
  - ✅ 被按的胶囊有水波纹 / 按压态
  - ❌ 方角水波纹盖在圆角上 → `Modifier.clip` 写在了 `combinedClickable` **后面**
- [ ] **C3** 连续长按删掉好几条
  - ✅ 每条都能删掉，Snackbar 会重新计时（不是排队弹好几条）
- [ ] **C4** 删到只剩一条、再删光
  - ✅ 删光后自动切回「输入关键词开始搜索」
- [ ] **C5** 删除**不能**影响结果列表
  - 先搜出结果 → 清空输入框看到历史 → 长按删一条
  - ✅ 输入框里的字没变、没被触发重新搜索

## D. 清空

- [ ] **D1** 点右上角「清空」
  - ✅ 弹出 `AlertDialog`「清空搜索历史？」，正文带**正确的条数**
- [ ] **D2** 点「取消」
  - ✅ 弹窗关闭，历史**一条不少**
- [ ] **D3** 再点「清空」→ 确认
  - ✅ 历史全没，回到「输入关键词开始搜索」
- [ ] **D4** 杀掉 App 重进 → 历史**仍然是空的**
  - ❌ 又冒出来了 → `clearSearchHistory` 没真正落盘

## E. 上限与排序

- [ ] **E1** 依次搜 21 个**不同**的词 → 清空输入框
  - ✅ 只有 20 条，**最早搜的那个被挤掉**
  - ✅ 顺序是「最近搜的在最前」
  - ❌ 出现字典序 / 字母序 → 有人加了 `sorted()`
- [ ] **E2** 搜一个**已经在历史里**的词 → 清空输入框
  - ✅ 那个词只有一条，并且被**提到了最前**
  - ❌ 出现两条同名胶囊 → 去重没生效
- [ ] **E3** 点一个历史胶囊
  - ✅ 用它重搜出结果；清空输入框后它被提到最前
- [ ] **E4** 点一个**联想词**
  - ✅ 它也进了历史

## F. 超长关键词

- [ ] **F1** 搜一个 20+ 字的词（如连打 `測試測試測試測試測試測試測試測試`）→ 清空输入框
  - ✅ 胶囊**省略号收尾**，宽度不超过约 200dp
  - ✅ 它后面还能排下别的胶囊（没独占整行）
  - ❌ 撑破屏幕 / 把同行其它胶囊全挤到下一行 → `widthIn(max = …)` 没生效

## G. 滚动 ← 唯一会「看不见但摸不着」的地方

- [ ] **G1** 先塞满 20 条历史，把手机**横屏**（或在小屏上）→ 清空输入框
  - ✅ 胶囊区能**上下滑动**，最后几条够得着
  - ❌ 最后几行被切掉且滑不动 → 少了 `verticalScroll`
- [ ] **G2** 竖屏 20 条时
  - ✅ 标题行「搜索历史 / 清空」**固定不动**，只有胶囊区在滚

## H. 外观 ← 设计系统对齐

- [ ] **H1** 胶囊底色是**浅灰**（`surfaceContainerLow`），与分类页未选中时的
  「全部分類 ⌄」筛选按钮**同色**；圆角**方正**（6dp），不是胶囊圆头
- [ ] **H2** 「搜索历史」是**弱色小字**（`titleSmall` / `onSurfaceVariant`），
  不能比页面上别的标题更抢眼
- [ ] **H3** 胶囊区左右边距与页面上其它内容**对齐**（16dp）
  - ❌ 左右各多出/少掉一截 → 多叠了一层水平内边距
- [ ] **H4** 切深色模式 → 胶囊底色、Snackbar、确认框都不出戏
  - ❌ Snackbar 是紫色 / 与主题无关的颜色 → `Theme.kt` 的深色 `tertiary` 系列漏了
- [ ] **H5** 长按删除后弹的 Snackbar 出现在**屏幕底部**（不是内容底部）
  - 历史只有一两条时最容易看出这一点

## I. 触达区

- [ ] **I1** 胶囊**视觉**高度明显小于**手指能点中的范围**
  - 手指点在胶囊上方/下方紧挨着的位置，仍应能命中它
  - ❌ 要精确点在胶囊身上才行 → 少了 `minimumInteractiveComponentSize()`
- [ ] **I2** 相邻两行的胶囊**不会互相抢触达区**
  - 点在两行之间的空隙上，应命中**就近**的那一行，不能明明点下面却触发了上面

---

## 出问题时往哪看

| 现象 | 大概位置 |
|---|---|
| A2 / B4：分支不出现或顺序不对 | `ui/search/SearchScreen.kt` 的 if/else 链顺序 |
| B1：要等联想词才让位 | 判定条件应只见 `keyword.isBlank()`，不要看 `suggestions` |
| B5：回车后联想词又冒出来 | `SearchViewModel.search()` 少了 `suggestJob?.cancel()`；<br>若是**原值重复提交**（输入框内容没变），看 `onKeywordChange` 里那条 `value == _submitted.value` |
| C1：长按弹了确认框 / 没反应 | `ui/search/SearchHistoryBlock.kt` 的 `HistoryChip` 手势 |
| C2：方角水波纹 | `Modifier.clip` 与 `combinedClickable` 的先后顺序 |
| D4：清空后又回来 | `SettingsStore.clearSearchHistory` |
| E1 / E2 / E4：顺序或去重不对 | `data/prefs/SearchHistory.kt` 的 `mergeSearchHistory`（先跑 `SearchHistoryTest`） |
| F1：胶囊撑破布局 | `HistoryChip` 的 `widthIn(max = CHIP_MAX_WIDTH)` |
| G1：滚不动 | `SearchHistoryBlock` 里那层 `verticalScroll` |
| H3：左右边距不对 | `SectionHeader` 自带 `Spacing.lg`，外层别再叠一层 |
| I1 / I2：点不中 | `HistoryChip` 的 `minimumInteractiveComponentSize` |
