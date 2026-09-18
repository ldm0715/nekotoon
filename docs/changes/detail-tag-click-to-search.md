# 标签可点：点一下就用这个词去搜

详情页的标签从纯展示变成可点，点一下跳到搜索页并自动搜这个词。

同时把胶囊换回 **32dp + 48dp 触达区** —— 上一版为了压行距做成的 24dp 太小，
点不准（这次的需求本身就是因为「太小了不好点击」提出来的）。

## 为什么做

上一版（[detail-tag-block](detail-tag-block.md)）把标签做成 24dp 纯展示胶囊，
理由写得明明白白：「标签**不可点**，给一个纯展示的元素套交互组件的几何，
是行距虚高的全部原因」，并且留了一句「以后真要做成可点的，正解是**换回**
32dp 胶囊 + 触达区」。这次就是那句话的兑现。

顺带一个副产品：标签现在有实际用途了。之前它们是死信息 —— 点不动、
`act=tag` 又不存在（见 `docs/api.md` 2.10.1）。现在它就是「用这个词搜一下」的入口。

## 做了什么

| 位置 | 改动 |
|---|---|
| `ui/detail/TagBlock.kt` | `TagBlock` 加 `onTagClick`；`TagChip` 从 24dp 不可点换成 32dp + `minimumInteractiveComponentSize` + `clickable` |
| `ui/detail/DetailScreen.kt` | 新增 `onTagClick` 参数，透传到 `DetailContent` → `TagBlock` |
| `ui/nav/AppNav.kt` | `Routes.SEARCH` 加可选参数 `?kw=`；新增 `Routes.search(kw)` 与 `ARG_KW`；detail 路由接上 `onTagClick`；search 路由读参数传给 `SearchScreen` |
| `ui/search/SearchScreen.kt` | 新增 `initialQuery: String = ""`，非空时 `LaunchedEffect` 自动搜一次 |

## 几个刻意的决定

### 走 `search?kw=` 查询参数，不是路径段

形状照抄已有的 `Routes.READER = "reader/{aid}?page={page}"` —— 本项目的路由全是
字符串常量 + `navArgument`，没有类型安全路由；为这一个功能引入 `@Serializable`
路由对象会和整个图不一致。

**必须 `Uri.encode`**：标签里有 `/`、空格、`&`、`#`（实测有「空気系☆漢化」这种），
不编码的话 `&` 会被当参数分隔符、关键词被截断。

### 不带关键词进搜索页也要能走

首页搜索框那条路径是 `navController.navigate(Routes.SEARCH)`。
`SEARCH` 常量现在是 `"search?kw={kw}"`，但给了 `defaultValue = ""`，
所以 `Routes.search(null)` 返回裸的 `"search"`，两种入口都能匹配上。

### 走 `viewModel.search()` 而不是 `onKeywordChange()`

只有 `search()` 会真的发请求（`pager.refresh()`），也只有它会写搜索历史
（`SearchViewModel` 里写着「⚠️ **这里是唯一记录历史的地方。**」）。

点标签是一次真实的搜索，记进历史是**对的** —— 和「点历史胶囊也是走 `search`、
会把那个词再记一次顶到最前」是同一个语义。

### `push` 而不是 `popUpTo`

从详情页点标签，搜索页压在详情页之上，系统返回键回到这本作品。
用户的心理模型是「我去搜个词，看完回来」，不是「我离开这个详情页了」。

### 行距 20dp，不是 4dp

胶囊可点了就得背 48dp 触达区，上下各 8dp 是透明的。所以视觉行距 =
8(触达) + `Spacing.xs`(4) + 8(触达) = **20dp**。

这比上一版的 4dp 松，是**这次功能带来的必然代价**，不是回退 ——
要给 24dp 视觉 + 48dp 触达的话，同样还是 20dp，白白把胶囊做小一圈。

而且这个 20dp 里，中间那 4dp **两侧都是可点区**（触达区直接相邻），
比改动前 `AssistChip` 那版「8dp 行距 + 上下各 8dp 死区」要好点。

### 换行数仍然自己算

`FlowRow` 的 `overflow` 参数仍是弃用状态，`maxLines` 仍是悄悄裁 ——
理由和上一版一样，见 [detail-tag-block](detail-tag-block.md)。`fitInLines` 没改。

## 已知的边界

### 反复「详情 → 搜索 → 详情 → 搜索」会堆返回栈

没有 `launchSingleTop`。这是 Android 的常规行为（浏览类 App 都这样），
每一层都能原路返回，不算问题。但值得知道：连点几轮标签之后要按好几次返回。

### 标签里若有 `%` 之类的字符

`Uri.encode` 会编码，NavController 会解码，往返是安全的。
本轮实测的样本里没有这类标签。

### 触达区到底是 32dp 还是 48dp，没有实测

`minimumInteractiveComponentSize()` 摆在 `.height(32.dp)` **之后**（和
`SearchHistoryBlock.HistoryChip` 同一顺序）。这个顺序是本 App 已上线的写法，
但「修饰符顺序会不会让 `height` 把 48dp 夹回 32dp」这件事没有实测过。

两种结果都能用（32dp 也比改动前的 24dp 好），差的是点击容不容易。
要确认可以用 `uiautomator dump` 看详情页标签节点的 bounds —— 见验收清单 F 组。

## 测试

`./gradlew :app:testDebugUnitTest` 通过，99 条，无失败。

`fitInLines` 的 11 条单测没动（这次没改它）。**导航与预填没有单测** ——
本工程没有 UI 测试基建，只能上真机走
[`checklists/detail-tag-click-to-search.md`](../checklists/detail-tag-click-to-search.md)。
