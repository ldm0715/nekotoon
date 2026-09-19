# 掉帧治理的收尾：R8 release 构建打开 + 搜索页去掉键盘重排

这一篇接续 [`reader-prefetch-and-jank-monitor.md`](reader-prefetch-and-jank-monitor.md)。
那篇用 `JankMonitor` 把掉帧定位成「数据落地瞬间的首帧组合（83~333ms）」，
但用户实测仍说「卡」且「没变化」。这篇找到并拆掉了最后一块放大器，
并记录一个重要的认知修正。

## 根因放大器：一直在测 debug 包

之前所有数据都来自 **debug 构建**——没有 R8、JIT 全程冷启动，Compose 首帧组合
的成本会被放大 **2~3 倍**。`build.gradle.kts` 的 release 块早已配好
（debug 签名以便覆盖安装保数据，签名不影响 `debuggable`），但
`isMinifyEnabled = false`，等于性能优化一直没生效。

## 改动

1. **release 打开 R8**：`isMinifyEnabled = true` + `isShrinkResources = true`。
   依赖（kotlinx-serialization 1.5+ / Retrofit / OkHttp / Coil / Room / WorkManager）
   全部自带 consumer 规则，`proguard-rules.pro` 保持为空即可，**别往里堆冗余规则**。
2. **搜索页去掉根布局的 `windowInsetsPadding(ime...)`**：键盘收起动画期间，
   这个内边距让**每一帧**都重排整页（含整个结果网格），恰好与「结果落地的首帧组合」
   叠在同一瞬间。去掉后键盘只是盖在列表上方：打字时键盘以下的历史 / 联想暂时够不着，
   收起键盘即可（同输入法聊天类 App 的惯例）。

## 实测前后对比（JankMonitor，同样的操作路径）

| | debug | release（R8） |
|---|---|---|
| 搜索翻 5 页 + 详情×N + 预览 + 进阅读器 | **17 次掉帧（83~333ms）** | **0 次（≥67ms 阈值）** |
| 启动 | 91~121ms 一次 | 无记录 |

## ⚠️ 认知修正：掉帧消失 ≠ 不觉得卡

release 实测掉帧归零后，用户仍说「没什么变化」。再对账发现用户感知的「卡」
主体是**网络等待**（全部发生在后台线程，一个帧都不掉）：

- 首页 `act=home`：1.1~2.5s
- 搜索：0.5~0.9s / 页
- 详情页 8 张预览图（lq）：单张 0.3~3.5s，全齐 2~4.2s
- 进阅读器页列表：0.6~2.2s

**分辨方法：画面冻住不动 = 掉帧（查 `JankMonitor`）；转圈 / 占位在等 = 网络等待**
（换线路 / 测速，代码治不了根源）。给这 app 报「卡」之前先过这一关，
别再把等待当掉帧修——上一轮的错误线程搬家就是这么来的。

## 别踩回去

1. **日常使用装 release**（`gradlew installRelease`）。`installDebug` 会把
   无优化版本覆盖回去，测量数据也随之失真；两者签名相同，互相覆盖不丢数据；
2. **性能测量必须以 release 包为准**——debug 包上的掉帧数字是放大 2~3 倍后的，
   拿它做前后对比会误导；
3. **R8 构建需要代理**：release + minify 会触发 `produceReleaseComposeMapping`
   任务，要下载 `org.jetbrains.kotlin:compose-group-mapping`（Kotlin 2.3.21 新工件），
   本机代理（127.0.0.1:7892）没开时构建直接失败。报
   `Connection refused: getsockopt` 就是这个，先开代理再构建；
4. `proguard-rules.pro` 保持空：依赖自带规则够用，堆冗余规则只会掩盖真正缺的那条；
5. 搜索页**不要**把 ime 内边距加回根布局——键盘动画期间的逐帧整页重排
   撞在结果落地上的代价已经实测过。

## 验收清单

**通过的样子：**

1. release 包上重复搜索 / 开详情 / 翻页：`adb logcat -s JankMonitor` 无记录或
   仅零星 67~120ms；不再出现 debug 时代整片 100~300ms；
2. 搜索结果落地 + 键盘收起的窗口内滑动跟手（逐帧重排已移除）；
3. 启动 / 各页面功能正常（R8 开启后的冒烟：进程存活、无 `FATAL EXCEPTION`、
   首页请求正常发出）。

**失败的样子：**

- 冷启动即崩 / 某接口解析为空 → R8 keep 规则缺了（先把 `isMinifyEnabled`
  关回去恢复，再按崩溃栈补规则，不要裸关了事）；
- 构建报 `compose-group-mapping` 无法解析 → 代理没开；
- 又有人拿 debug 包的 `JankMonitor` 数字汇报性能 → 指他看这条。
