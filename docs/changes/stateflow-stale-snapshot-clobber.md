# StateFlow 陈旧快照覆盖（阅读器永远转圈）

**日期**：2026-09-17 ｜ **阶段**：Phase 6 收尾时定位

## 症状

下载完一整本（67 页全在磁盘上），从书架「缓存下载」点进去，**阅读器永远停在转圈**，
但同一时间：

- `logcat` 里 `ReaderViewModel` 已经把状态置成 `ready=true, pages=67`
- 磁盘、Room、`meta.json` 全部正确
- 走网络（没下载过的书）**不会**出这个问题

## 根因

`ReaderViewModel.init` 里：

```kotlin
viewModelScope.launch {
    _state.value = _state.value.copy(
        mode = settings.readerMode.first(),      // ← 挂起点
        highSpeed = settings.highSpeed.first(),  // ← 挂起点
    )
}
```

**Kotlin 的求值顺序是「先算接收者，再算参数」。** 所以这行的实际执行是：

1. 读出 `_state.value` —— 此刻是刚构造的 `ReaderUiState()`（`pages=0, ready=false`），**作为一个不可变对象被捕获**
2. 才去调 `settings.readerMode.first()` → **挂起 ~70ms 读 DataStore**
3. 恢复后对**第 1 步捕获的那个旧对象**调 `copy(...)`
4. 写回 —— **把中间已经写好的 `pages=67, ready=true` 整个覆盖掉了**

日志时间线（同一进程、同一 VM 实例）：

```
.073  VM 构造
.117  load 完成：67 页, ready=true
.118  收到 emit：ready=true pages=67
.121  compose ready=true pages=67     ← UI 已经正常渲染了
.190  收到 emit：ready=false pages=0  ← 旧快照写回，打回原形
.193  compose ready=false pages=0     ← 又回到转圈
```

`.117 → .190` 那 73ms 正好是一次 DataStore 读取的耗时。

## 为什么「下载过的才出问题」

这个竞态一直都在，但**触发它需要状态写入晚于那次陈旧读取的回归**：

| 路径 | `load()` 完成耗时 | 结果 |
|---|---|---|
| 网络（未下载） | ~500ms | DataStore 那 70ms 早跑完了，覆盖发生在**状态写入之前** → 侥幸正确 |
| 本地（已下载） | ~40ms | 比 DataStore 还快 → 覆盖发生在**状态写入之后** → 打回原形 |

**不是缓存坏了，是本地路径太快，把竞态暴露了出来。**

## 修复

`MutableStateFlow` 有现成的 `update {}`：它是 CAS 循环，**每次都基于最新值**计算。
读取和写入之间不可能再被插入。

```kotlin
_state.update { it.copy(
    mode = settings.readerMode.first(),
    highSpeed = settings.highSpeed.first(),
) }
```

⚠️ 注意 `update { it -> ... }` 里的 `it` **是状态对象**，会把外层 lambda 的 `it` 遮住。
`DetailViewModel` / `ReaderViewModel` 里各有一处 `.onFailure { it.friendlyMessage() }`
因此编译失败，改成显式命名（`onFailure { e -> ... update { s -> s.copy(error = e.friendlyMessage()) } }`）。

## 影响范围

一次性把全部 33 处 `X.value = X.value.copy(...)` 都改成了 `X.update { it.copy(...) }`
（`LineManager` 15、`DetailViewModel` 7、`ReaderViewModel` 7、`HomeViewModel` 2、`BrowseViewModel` 2）。

**其中只有少数几处真的有挂起点夹在中间**（就是上面那种把 `suspend` 调用写在 `copy(...)`
参数里的），其余是「读和写紧挨着」所以本来就安全。但两者从代码上不好一眼区分，
统一用 `update` 成本为零且彻底消除这一类错误 —— 以后新增字段也不会再踩。

## 教训

**`_state.value = _state.value.copy(...)` 这个写法本身就是味道。**
只要 `copy(...)` 的参数里有任何挂起调用，它就是一个「读-改-写」竞态。

自检方法：看一眼 `copy(` 的括号里有没有 `suspend` 函数调用。有 → 必须改成 `update`。

相关：[[phase-6-downloads-offline]]
