# Phase 5 —— 线路固定、图片域名、阅读器降级链

**日期**：2026-09-17 ｜ 前一阶段见 [phase-4-shelf-and-progress](phase-4-shelf-and-progress.md)

## 做了什么

设置页的线路区可交互（固定 / 解除 / 逐条测速），新增「图片线路」区块与 DoH 端点输入，
阅读器页图改用带域名降级链的 `PageImage`。

## 修掉的既有 bug

### ① 线路探测的 RTT 被自己的限速器污染

`LineManager.probeAll()` 并发探测全部线路，但走的是 `apiClient` ——
它挂了 `ThrottleInterceptor(200ms, maxConcurrent = 4)`。**7 条线路抢 4 个 permit，
后 3 条把排队时间算进了 RTT**，探测出来的「最快线路」有相当概率是随机的。

新增 `HttpClients.probe(dns)`，三点与 `apiClient` 不同，缺一不可：

1. **不挂 `ThrottleInterceptor`** —— 这是修复本身
2. **关连接复用**（`ConnectionPool(0, 1, MILLISECONDS)`）—— 否则第二次探测同一 host
   省掉 TLS 握手，RTT 明显偏低，横向不可比
3. 超时收到 5s —— 探测要的是快速失败

顺带修了第二个偏差：原来用「整条 `app_config` 请求的墙钟耗时」当 RTT。
`app_config` 的 payload 是嵌套 JSON 字符串，服务端要现拼，**响应体大小和处理时间会盖过网络 RTT**。
现在**读完响应头就取时间戳**，再读 body。

### ② `selected_line` 是个没人读的死键

原来 `refresh()` 末尾无条件 `settings.setSelectedLine(current)` ——
等于每探测一次就做一次「自动固定」，用户的手动选择永远会被下一轮覆盖。
而 `selectedLine` 这个 Flow **全项目无人订阅**。

现在它是真正的用户意图：**只有 `select()` / `reset()` 写它**，
`bootstrapIfNeeded()` 优先读它，`refresh()` 只在发现固定线路**不可达**时才清除。

语义定成三态：

| 状态 | `pinnedBase` | `refresh()` 行为 |
|---|---|---|
| 自动 | `null` | 重新择优 |
| 固定 | 用户选的 | **只更新各条 RTT，不动 currentBase** |
| 固定但探测不可达 | → 清空 | 回落最快的 + `lastError` 提示 |

⚠️ 运行时的一次 `IOException` **不解除固定**，只做 60s 降权 ——
一次瞬时失败不该悄悄丢掉用户的选择。

### ③ `ImageHostMapper.candidates()` 定义了但全项目零调用

阅读器的 `AsyncImage` 加载失败后什么都不做，用户看到一块**永久黑屏且没有重试入口**。

新增 `ui/reader/PageImage.kt`：把 `page.alternates()` 串成链，失败 → 换下一个图片域名 →
全失败才报错，并给出「重新加载整本」（重拉 `act=pages` 拿新签名）。

⚠️ **候选必须从 `rawUrl` / `rawLowQualityUrl` 派生**，不能对已经换过域名的 `url` 再 map 一次 ——
那时 `subdomainOf` 返回 null，`map()` 原样返回，**六个域名会塌成同一个 URL，降级链完全是死的**。
这条在 `ReaderPageTest` 里有防回归用例。

## 一个杠杆点：`orderedImgDomains`

```kotlin
val orderedImgDomains: List<String>
    get() = imgDomains.sortedWith(compareBy({ it != pinnedImgDomain }, { imgRtt[it] ?: Long.MAX_VALUE }))
```

全 App 的封面都走 `ApiUrls.coverUrl(cover, imgDomains)`，而它只看 `first()`。
所以只要 `AppNav` 把 `lineState.orderedImgDomains` 传下去，**用户的图片域名选择就自动生效，
首页 / 搜索 / 详情 / 书架一行都不用改**。

## 图片域名怎么测速

难点：`domains.img` 是**裸域名**，必须拼 `{sub}.{裸域名}`，而 subdomain 只能从真实图片 URL 得知。

所以先要一个**样本 URL**：用持久化的「最近一次见到的原始封面 URL」（`BrowseRepo.firstCoverSample()`），
没有就现拉一次 `act=home`。封面 URL 不带 `verify`，可以放心持久化。

每个域名发一个 GET，**读到响应头就 `close()`**，不读 body —— 测的就是 TTFB，
而且丢下一个未读完的响应会让 OkHttp 直接丢弃连接，正好是想要的行为。
**不用 HEAD**：openresty / CF 对 HEAD 的支持不确定，405 会让「测不到」和「不支持」混在一起没法解释。

## 踩到的坑

- `SettingsScreen` **整页必须保持单个 `LazyColumn`**（`Column` 里嵌 `LazyColumn`
  会拿到无限高约束直接崩）。新增区块必须是 `item {}` / `items()`，且 key 全局唯一
  （图片域名用 `"img-$it"` 加前缀）
- `Surface` 自带 `onClick` 重载，做可点击行时不用再套 `clickable`
- `AppContainer` 里给 `ImageDomainProbe` 传的 lambda 引用了后面的 `browseRepo`，
  而 `browseRepo` 又要 `lineManager` —— **类型推断会成环**，
  必须给 `lineManager` 显式标注类型才能打断
