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
本文末尾的「验收清单」。


---

## 验收清单

> ⚠️ 导航、预填、触达区**全都没有自动化验证手段**（本工程没有 UI 测试基建）。
> `TagBlockTest` 只守着 `fitInLines` 那个纯函数，和这次改动无关。

## A. 核心：点标签能搜出来 ← 重点

- [ ] **A1** 打开作品**甲**，点任意一个标签
  - ✅ 跳到搜索页，**输入框里已经是那个词**，并且**结果列表已经出来了**
  - ❌ 跳过去了但输入框是空的 → `initialQuery` 没传到 `SearchScreen`
  - ❌ 词填进去了但结果没出来 → 用了 `onKeywordChange` 而不是 `viewModel.search`
  - ❌ 压根没跳 → `onTagClick` 没接上 `NavController`
- [ ] **A2** 换几个不同的标签重复 A1
  - ✅ 每次都能搜出结果（有些冷门标签可能**零结果**，那是接口的事，不算失败）
  - ❌ 某次点了没反应 → 那一段的触达区有问题
- [ ] **A3** 点搜索页返回键
  - ✅ 回到**刚才那本作品的详情页**，滚动位置大致还在
  - ❌ 直接回首页/书架 → push 变成了 popUpTo

## B. 带特殊字符的标签 ← 最容易挂

- [ ] **B1** 作品**丙**，点一个含 `/` 或 `[` `]` 或空格的标签
  - ✅ 搜索页里那个词**完整**显示，没有被截断
  - ❌ 只剩前半截（`[中国翻訳]` 变成 `[中国翻訳`）→ `Uri.encode` 没生效
  - ❌ 点了没反应 / 崩 → 参数没编码，路由匹配失败
- [ ] **B2** 作品甲里点「空気系☆漢化」这类带 `☆` 的标签
  - ✅ 同上，完整

## C. 不带关键词进搜索页仍然正常 ← 回归

- [ ] **C1** 首页顶部搜索框 → 进搜索页
  - ✅ 输入框是空的，下面显示搜索历史（如果有）
  - ❌ 输入框里莫名其妙有个词 → **先查调用点**：`AppNav` 里是不是有人写了
    `navigate(Routes.SEARCH)`（pattern 不能直接 navigate）
  - ❌ 直接崩 / 进不去 → `SEARCH` 常量改坏了
  - ⚠️ **这一条已经真实挂过一次**（2026-09-18），而且失败原因**不是上面写的那个**：
    `Routes.search(null)` 本身是对的，坏的是**首页那个调用点压根没用它**、
    把 `Routes.SEARCH`（pattern）直接交给了 `navigate()` —— 输入框里预填 `{kw}`、
    还自动搜了一次。回归就发生在这份清单没被执行的时候。
    完整根因见 [`search-route-pattern.md`](search-route-pattern.md)
- [ ] **C2** 在 C1 里手输一个词搜
  - ✅ 正常出结果

## D. 搜索历史

- [ ] **D1** 先记住当前搜索历史 → 从详情页点一个新标签 → 返回搜索页看历史
  - ✅ 那个标签词出现在历史里、且排在最前
  - ℹ️ 这是**预期行为**（点标签就是一次真实搜索）。不想要的话是另一个决定，不是 bug
- [ ] **D2** 点一个**已经在历史里**的标签
  - ✅ 那个词被顶到最前（和点历史胶囊一致）

## E. 尺寸与行距 ← 这次同时改了外观

- [ ] **E1** 作品甲，看胶囊
  - ✅ 比上一版明显变大（32dp），字也更清楚（`labelLarge` 14sp）
- [ ] **E2** 两行胶囊之间的视觉间距
  - ✅ 约 20dp —— 比上一版的 4dp 松，但比最早 `AssistChip` 那版的 24dp 紧
  - ❌ 还是 4dp → 胶囊没背上触达区，触达区会只有 32dp（点得准但不符合预期）
- [ ] **E3** 点胶囊时有没有水波纹
  - ✅ 有，而且是**圆角**的（不是方角）
  - ❌ 方角波纹盖在圆角上 → `clip` 没放在 `clickable` 之前
- [ ] **E4** 两行截断与展开仍然正常
  - ✅ 最多两行、右上角「展开」；展开后铺开，「收起」回两行
  - ✅ 作品乙（3 个标签）**没有**「展开」按钮

## F. 触达区到底多大（可选，想确认再做）

`minimumInteractiveComponentSize()` 写在 `.height(32.dp)` 之后，
理论上应给出 48dp 触达区，但**没有实测过**。

```bash
adb shell uiautomator dump /sdcard/t.xml && adb shell cat /sdcard/t.xml | tr '>' '\n' | grep -i "京香"
```

看输出节点的 `bounds` 高度：

- ✅ 高度 ≈ 48dp × 屏幕密度（3.0 密度时约 144px）→ 触达区确实是 48dp
- ℹ️ 高度 ≈ 32dp × 密度（约 96px）→ 被 `height` 夹住了，触达区只有 32dp。
  **能用，但不是设计意图**，记一笔即可（要修就把两个修饰符的顺序调过来）

## G. 不该受影响的东西 ← 反向验证

- [ ] **G1** 详情页其它块
  - ✅ 简介、内容预览九宫格、下载块、元信息行全都还在原位
- [ ] **G2** 显示级别 = 马赛克 / 不出图
  - ✅ 标签照常显示、照常可点
- [ ] **G3** 从搜索页点进某本作品的详情页，再点它自己的标签
  - ✅ 正常（详情 → 搜索 → 详情 → 搜索 的链路能走通）
  - ℹ️ 每跳一次多压一层返回栈，这是常规行为
- [ ] **G4** 阅读器、书架、排行榜
  - ✅ 没受影响

---

## 出问题时往哪看

| 现象 | 大概位置 |
|---|---|
| A1 没跳转 | `AppNav` 里 detail 的 `onTagClick`，或 `DetailScreen` 没往下传 |
| A1 跳了但没搜 | `SearchScreen` 的 `LaunchedEffect` 没写，或判断写反 |
| A1 输入框没词 | `Routes.search()` 拼的串，或 `AppNav` 没读 `ARG_KW` |
| B1 词被截断 | `Uri.encode` 漏了 |
| C1 首页进搜索页带词 | **先查调用点**：`AppNav` 里有没有 `navigate(Routes.SEARCH)`（pattern 不能直接 navigate）。`Routes.search(null)` 返回的确实是裸 `"search"`，那一条没问题 |
| E2 行距不对 | `TagChip` 里 `height` 与 `minimumInteractiveComponentSize` 的顺序/有无 |
| E3 方角波纹 | `clip` 放到了 `clickable` 后面 |
| E4 展开按钮消失 | `hasOverflow` / `fitInLines` 被这次改动碰了 |

## 本机执行记录

（跑完在这里记一笔：日期、设备 / Android 版本、哪几组通过、跳过了哪些）
