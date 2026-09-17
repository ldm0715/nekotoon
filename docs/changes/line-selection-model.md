# 线路模型：固定一条 + 手动测速

> **取代** [`refresh-strategy-pull-to-refresh`](refresh-strategy-pull-to-refresh.md) 第二节。
> 那一节的「按时间封顶自动探测」被整套删掉了 —— 现在**根本没有自动探测**。

## 决策

作者拍板的三条，接口线路和图片线路**同一套模型**：

1. **默认固定一条**（首次安装 = 种子第一条 `api.wnacgapp1.date`，图片域名 = `qy0.ru`）
2. **永远不会自动测速** —— 全 App 没有任何自动探测调用点
3. **手动点 ↻ 测速后自动切到最快的那条**

## 为什么要这么改

旧模型是「自动择优 + 失败自动切换」，它是个**请求放大器**：

| 触发点 | 请求数 |
|---|---|
| 进设置页（`SettingsViewModel.init`） | 8~10 |
| 某条线路 IOException，`withLine` 依次重试 | ×N |

更糟的是它有**自锁**：出口 IP 一旦被限速，探测全失败 → 判据认为「没测过」→
下次进设置页再探一轮 → 继续被限速。**等多久都出不来**（作者原话：
「如果逻辑有问题，那么这辈子都解不开」）。

而这一切换来的价值很低 —— 线路是服务端下发的、变化极慢，
「一般来说是不需要切换节点的」。

## 改了什么

### 1. 删除所有自动探测

- 删掉 `autoProbeIfStale()`（连同上一轮刚加的 `linesProbedAt` / `AUTO_PROBE_INTERVAL_MS`）
- `SettingsViewModel.init` 只剩 `bootstrapIfNeeded()`
- `SettingsStore.linesProbedAt` / `setLinesProbedAt` 一并删除（已成死代码）

`refresh()` 保留原样（探测全部 + 合并服务端列表 + 持久化），只是**只由 ↻ 按钮调用**。

### 2. 首次安装立刻定一条，零请求

`bootstrapIfNeeded()` previously 在没有持久化选择时把 `currentBase` 留成 `null`，
于是每次冷启动都得先探一轮才有线路可用。现在直接定默认值并落盘：

```kotlin
val defaultBase = persisted.firstOrNull { it.rttMs != null }?.baseUrl
    ?: persisted.firstOrNull()?.baseUrl
    ?: SEED_LINES.first()
val selected = pinnedLine?.baseUrl ?: defaultBase
```

图片域名同理，默认 `DEFAULT_IMG_DOMAINS.first()`（`qy0.ru`）。

### 3. ★ 手动测速后自动切最快

`refresh()` 里加两行 —— 测完把最快的那条固定下来并落盘：

```kotlin
val fastest = merged.firstOrNull { it.isReachable }?.baseUrl ?: best.line.baseUrl
_state.update { it.copy(currentBase = fastest, pinnedBase = fastest, ...) }
settings.setSelectedLine(fastest)
```

`probeImgDomains()` 同样：测完把 TTFB 最小的那个设为 `pinnedImgDomain`。

⚠️ 注意这**不是**把旧的「自动择优」加回来 —— 旧的每次探测都覆盖用户选择、
而且探测本身是自动触发的；现在测速是用户主动的一次动作，结果当然该生效。

### 4. `withLine` 失败不再换线路

旧实现依次重试所有线路，一次请求能放大成 N 次。现在就是：

```kotlin
suspend fun <T> withLine(block: suspend (base: String) -> T): T = block(currentBase())
```

换线路的唯一入口是设置页。连带删掉 `orderedBases()`、`pinnedUnhealthyAt`、
`PINNED_COOLDOWN_MS`。

### 5. UI 措辞跟着改

「自动择优」「回到自动选择」「恢复自动排序」这些词全都没意义了：

| 旧 | 新 |
|---|---|
| `已固定：xxx` / `自动择优：xxx` | `当前线路：xxx` |
| `回到自动选择` | `恢复默认线路`（只在不是默认线路时才显示） |
| `已固定 · 点按解除` / `自动择优中的当前线路` | `当前使用中` / `点按切换到这条` |
| `首选项：xxx（手动固定）` | `当前图片域名：xxx` |

`LinesUiState.isPinned` / `isImgPinned` 删除 —— 它编码的是旧的「固定 vs 自动」二元模型，
留着会误导。

### 6. ⚠️ 图片域名的列表要用 `orderedImgDomains`，不是 `imgDomains`

`imgDomains` 是原始列表，`orderedImgDomains` 才是「选定的排第一」的有效顺序 ——
`coverUrl(cover, imgDomains)` 实际取的是 `first()`。设置页列表如果用原始列表，
「当前使用中」会标错行。改的时候踩过一次。

## 现在的请求预算

| 动作 | 请求数 |
|---|---|
| 冷启动 | **0** |
| 进设置页 | **0** |
| 点 ↻（线路测速） | 8~10 |
| 点 ↻（图片域名测速） | 域名数 |
| 首页 / 详情 / 页图 | 各 1 |

**不存在任何自锁路径**：唯一会打探测请求的地方就是用户的手指。

## 验证

- `./gradlew assembleDebug` / `testDebugUnitTest` 通过（59 个单测）
- 真机：冷启动直接用默认线路、进设置页不发探测请求（logcat 无 `Http` 行）
- 真机：点 ↻ 测速后当前线路变成最快的那条

## 别踩回去

- **不要在任何 `init` / `LaunchedEffect` / 生命周期回调里调 `refresh()`**。
  它是 8~10 个请求，且失败时会自锁。
- 不要给 `withLine` 加回「失败换下一条」—— 那是请求放大器。
- 图片域名的展示顺序一律用 `orderedImgDomains`。
