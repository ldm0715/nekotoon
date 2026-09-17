# Phase 4 —— 本地书架与阅读进度

**日期**：2026-09-17 ｜ 前一阶段见 [phase-0-3-implementation](phase-0-3-implementation.md)

## 做了什么

引入 Room，落地收藏 / 浏览记录 / 阅读进度，书架改成三个 tab。

## 关键决策

### 1. 四张表，不合并成宽表

| 表 | 写入者 |
|---|---|
| `albums`（元数据） | 详情页加载成功时 |
| `favorites` | 详情页收藏按钮 |
| `reading_progress` | **只有** `ReaderViewModel` 的防抖保存 |
| `browse_history` | **只有** `DetailViewModel` |

合并的话，每次翻页保存进度都要把标题、封面读出来再写回去（read-modify-write），
多一次查询，并发下还容易互相覆盖。分开后每张表只有一个写入者。

进度也没有并进浏览记录：两者排序依据不同（`updatedAt` vs `viewedAt`），
而且「继续阅读」要求 `pageIndex > 0`。分开后两条查询互不干扰。

### 2. ⚠️ 不要手写 SQL 的 `ON CONFLICT ... DO UPDATE`

`minSdk 26` 对应 **SQLite 3.18**，UPSERT 语法要 3.24（API 30）—— 手写会在 Android 8/9 上直接崩。
全程用 Room 的 `@Upsert`，它生成的是 `EntityUpsertAdapter`（先 INSERT 捕获约束冲突再 UPDATE）。

验证方式（已跑过，无输出）：

```bash
grep -n "ON CONFLICT" app/build/generated/ksp/debug/kotlin/com/wnacgreader/app/data/db/LibraryDao_Impl.kt
```

### 3. ⚠️ `albums.cover` 存原始 URL，绝不存换过域名的

`imgDomains` 会随服务端下发和用户手选变化，换过域名的 URL 一存进库就死了。
渲染时一律过 `coverUrl(cover, imgDomains)`。

同理**页图 URL 一个都不进库** —— `verify` 只有 0～6 小时有效期。

### 4. 恢复阅读位置：`ready` 门禁

`rememberLazyListState(initialFirstVisibleItemIndex=)` / `rememberPagerState(initialPage=)`
**只在首次组合时生效**。而 `ReaderContent` 原本是在 `state.pages` 非空时才开始组合的 ——
恢复值是异步读出来的，晚一帧就永远回不到该位置。

做法：给 `ReaderUiState` 加 `ready`，`load()` 里**先写 `_pageIndex.value`，再发 `ready=true` 的 state**。
两者在同一个 continuation 里同步写，Compose 只会看到最终快照。

⚠️ 两个配套的坑：

- **`VerticalReader` 的 `rememberLazyListState` 不做越界纠正**（`HorizontalPager` 有 `coerceIn`，
  两者行为不一致）。恢复的索引大于实际页数（作品被重新上传、页数变少）时会得到一片空白。
  两边都要自己 `coerceIn`。
- `ReaderContent` 的 `initialIndex` 必须继续用**当前**的 `pageIndex` 而不是恢复值 ——
  否则「读到第 50 页 → 切模式 → 跳回第 8 页」。

### 5. 进度保存：独立 sink + debounce + 销毁刷盘

`onPageChanged` 被 `snapshotFlow{...}.distinctUntilChanged()` 高频调用，不能直接写库。

用 `MutableSharedFlow` 而不是对 `_pageIndex` 直接 `debounce().drop(1)` ——
初值 0 与恢复值（比如 42）谁先到不确定，`drop(1)` 会随机吃掉真正的第一次翻页。

`flushProgress()` **必须走 `AppContainer.appScope`**：`onCleared()` 里 `viewModelScope`
已经被取消了，用它发起的写入会被直接丢掉。

再在 `ReaderScreen` 挂一个 `ON_STOP` 监听兜住「切后台被系统杀掉」。

## 踩到的坑

### KSP 换了版本号方案

KSP 不再用 `2.3.21-1.0.x` 这种「Kotlin 版本 + KSP 版本」的形式，改成独立版本号。
当前最新是 **2.3.12**（基于 `kotlin-stdlib 2.3.20`），与本项目的 Kotlin 2.3.21
**实测兼容**（`./gradlew :app:kspDebugKotlin` 通过）。

### Room 的 artifact 变化

- **不要加 `room-ktx`** —— 2.7 起已并入 `room-runtime`，2.8.5 的 ktx artifact 是空壳
- `room-runtime` 是 KMP artifact，Gradle 会自动选 `room-runtime-android`；
  查它的 AAR metadata 要看 `-android` 变体（`minCompileSdk=34` ✅）

### 单元测试需要 `isReturnDefaultValues`

`DownloadRepo` 之类有 `android.util.Log` 调用，JVM 测试默认会抛 "not mocked"。
在 `app/build.gradle.kts` 加：

```kotlin
testOptions { unitTests { isReturnDefaultValues = true } }
```
