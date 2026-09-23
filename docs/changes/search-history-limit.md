# 搜索历史：保留条数可配（20 / 30 / 50）+ 超过 30 折叠

## 做了什么

两件事，一个入口：

1. 设置首页「阅读设置」组下面新增一行**「搜索历史」**，值是当前档位，点开是**三个固定选项的抽屉**
   （20 / 30 / 50 条）。此前上限是硬编码的常量 `SEARCH_HISTORY_CAP = 20`。
2. 搜索页的历史胶囊**超过 30 条就把最后一个位子让给「+N」**，点它展开全部。
   50 档下全平铺要占掉大半屏。

默认档 20 条 —— 与改造前逐字一致，没动过这一项的设备行为不变。

## 为什么这么做

| 决定 | 理由 |
|---|---|
| 只有三档、**不给自由输入** | 改小这一档会**立刻删掉**超出的记录，不该让用户随手敲一个数就执行 |
| 改小**就地裁掉** | 只记档位不裁的话，选完「20 条」搜索页上还挂着 50 条 —— 这一项看起来没生效 |
| 折叠阈值**固定 30**，跟档位无关 | 用户指定；20 / 30 两档本来就够不着 |
| 入口在**设置首页**，不走二级页 | 判据同 DoH / 显示级别：**选项少、彼此互斥 → 抽屉**（`SettingsScreen` 的 KDoc） |
| 放在「阅读设置」那一组的下面 | 用户指定。⚠️ 它**不是**阅读器的默认值，没有「下次启动生效」那一说 |

---

## 一、存储：档位是枚举，默认档删 key

`data/prefs/SearchHistory.kt` 里新增 `SearchHistoryLimit`（`N20` / `N30` / `N50`，
`DEFAULT = N20`，`label` 就是「20 条」这种给人看的串）。原 `SEARCH_HISTORY_CAP` 常量**删掉** ——
默认值只留 `SearchHistoryLimit.DEFAULT.count` 一处，不并存两个来源。

- 存**枚举名**（`N50`）而不是条数，与本 store 其它单选（`reader_mode` / `start_tab` /
  `auto_speed`）同一惯例；`parseSearchHistoryLimit` 读不回来落默认档。
- **默认档删 key**，不是写 `"N20"` —— 同 `setStartTab` / `setImageAdjust`：
  「没存过」和「存了个默认值」不该是两种状态，否则以后改默认档时老设备永远停在旧默认。
- `addSearchHistory` 在**同一个 `edit {}` 块里**读档位。理由与「合并必须在 `edit` 内」
  完全同源：另起一次读拿到的是上一个收集周期的快照，与这次写入不同步。

## 二、改小档位就地裁掉超出的

`trimSearchHistory(old, cap) = old.take(cap)` —— 抽成顶层纯函数只为在 JVM 上钉住方向。

⚠️ **写成 `takeLast` 就是把刚搜过的词全删了**：index 0 最新，要丢掉的是**尾部**那些。
`SearchHistoryTest` 有一条专门钉它。

⚠️ **只在真的裁到东西时才写 `SEARCH_HISTORY`**。无条件写回会把「没存过」变成「存了个空列表」，
同 `clearSearchHistory` 那条原则（清空 = 删 key，不是写 `"[]"`）。

## 三、折叠：最后一个位子让给「+N」

`ui/search/SearchHistoryBlock.kt`：

```kotlin
private const val HISTORY_VISIBLE = 30
val collapsed = !expanded && history.size > HISTORY_VISIBLE
val visible = if (collapsed) history.take(HISTORY_VISIBLE - 1) else history
```

- 取 **`HISTORY_VISIBLE - 1`**：折叠态的**最后一个位子让给 +N**，所以摆出来的永远正好 30 枚，
  不随历史多少跳。⚠️ 写 `take(30)` 的话 31 条时会摆出 31 枚，「上限 30」名不副实。
- 「+N」的 N = `history.size - visible.size`（31 条时是 `+2`）。
- 形态照**详情页的 `TagBlock.TagChip`**：几何与其他胶囊逐字相同（`AppShapes.Chip` / 32dp /
  48dp 触达区），只把文字调淡一档（`onSurfaceVariant`）—— 它是「还有更多」的提示，不是一条历史。
  所以 `HistoryChip` 加了 `muted` 与**可空的 `onLongClick`**（`null` = 这个胶囊没有「长按删除」）。
- 展开是**一次性**的：点掉 +N 之后没有「收起」入口（列表自己可滚，为一枚看得见的折叠按钮不值）。

⚠️ **折叠阈值（30）与档位里的「30 条」是两个数，别合并**：前者是**显示**策略、与档位无关；
后者是**存储**策略。合并之后 20 档下就永不折叠、50 档下折叠点会随档位漂移。

## 四、涉及文件

| 文件 | 改动 |
|---|---|
| `data/prefs/SearchHistory.kt` | 新增 `SearchHistoryLimit` + `parseSearchHistoryLimit` + `trimSearchHistory`；删 `SEARCH_HISTORY_CAP` |
| `data/prefs/SettingsStore.kt` | 新键 `search_history_limit` + Flow；`addSearchHistory` 用配置档位；新增 `setSearchHistoryLimit`（含裁剪） |
| `ui/settings/SettingsViewModel.kt` | `searchHistoryLimit` StateFlow + setter |
| `ui/settings/SettingsScreen.kt` | 「reader」组从一张 `SINGLE` 卡改成 `FIRST` + `LAST`；新增抽屉 + 脚注常量 |
| `ui/search/SearchHistoryBlock.kt` | `HISTORY_VISIBLE` + 折叠/展开；`HistoryChip` 加 `muted` / 可空 `onLongClick` |
| `app/src/test/.../data/prefs/SearchHistoryTest.kt` | 13 → 16 条（默认档、档位字符串回落、裁剪方向、调大不裁） |

`AppContainer.kt` / `AppNav.kt` / `SettingsSection.kt` **零改动**（不开二级页），无新依赖，DB 无迁移。

## 没做的事

- **「不限」档**：保留上限的意义就是不让它无限长，要长到 50 就到顶。
- **自定义输入条数**：见上表第一条理由。
- **「收起」**：展开后没有回退入口，这是接受的。
- 单条删除 / 清空两条既有路径**一个字没动**。

## 别踩回去

- ⛔ **别把 `take(HISTORY_VISIBLE - 1)` 改回 `take(HISTORY_VISIBLE)`** —— 折叠态会摆出 31 枚。
- ⛔ **别把 `trimSearchHistory` 写成 `takeLast`** —— 删掉的是刚搜过的那些，用户当场就找不到了。
- ⛔ **别把折叠阈值和档位合并成一个常量** —— 「30」在两处出现纯属巧合。
- ⛔ **别给「+N」胶囊挂长按删除**（传 `onLongClick = null`）—— 它不是历史项，长按删的是空气。
- ⛔ **别让 `setSearchHistoryLimit` 无条件写回 `SEARCH_HISTORY`** —— 会把「没存过」写成「存了个空列表」。
- ⛔ **别把默认档写成 `"N20"`** —— 老设备以后改默认档时会跟着停住。
- ⛔ **别把这一项改成二级页** —— 三个互斥选项走抽屉是本项目既有的判据。
- ⚠️ 抽屉脚注那句「调小档位会立刻删掉超出的记录，删的是最早搜过的那些」**不能省**：这是唯一交代数据后果的地方。

## 验收清单（只有真机能验）

`SettingsStore` 要 `Context`（本工程没有 Robolectric），裁剪、回落、抽屉接线都测不到，
所以下表是这一轮唯一的验证手段。

| # | 通过的样子 | 失败的样子 |
|---|---|---|
| E1 | 设置首页「阅读设置」下面多出一行「搜索历史」，值 `20 条` | 那行不出现 / 值不动 / 多出一整页二级页 |
| E2 | 抽屉三项都能选中，行上的值跟着变 | 点了没反应；或选完行上还是旧值 |
| E3 | 50 条历史（档位 50）→ 摆 **29 枚 + `+21`** | 平铺 50 枚（没折叠）/ 摆出 31 枚（取错了数目） |
| E4 | 恰好 30 条 → **没有** `+N` | 30 条也出现 `+N`（判据写成了 `>=`） |
| E5 | 点 `+N` → 全部展开，顺序不变 | 展开后顺序乱 / 展开成空白 |
| E6 | 长按 `+N` **不弹**删除确认；长按普通胶囊仍能删 | `+N` 也能长按删（`onLongClick` 忘了传 null） |
| E7 | 50 → 20：搜索页立刻只剩 20 条，**留下的是最近搜的** | 仍是 50 条（没就地裁）/ 剩 20 条但留的是最早的（`takeLast`） |
| E8 | 20 → 50：**不会**把删掉的词补回来 | 期待它变多（那是记错了语义） |
| E9 | 点「清空」后再搜一个词 → 只剩那一条，**档位不变** | 清空把档位一起清了 |
| E10 | 「搜索历史」这一行下面没有多出「下次启动生效」之类的提示 | 多写了一句不成立的说明 |
| E11 | `./gradlew assembleDebug` + `testDebugUnitTest` 全绿（`SearchHistoryTest` 16 条） | —— |

### 50 条历史怎么造（不发任何请求）

搜索一次就落一条，手测到 50 条要打 50 次接口 —— 直接写 DataStore 更快：

1. `adb shell am force-stop com.nekotoon.app`（⚠️ **必须**，否则内存里的旧快照会把改动盖回去）
2. 改 `files/datastore/settings.preferences_pb`（`run-as com.nekotoon.app` 可读写；
   用 `cp` 覆写，别用 `sh -c 'cat > …'` —— 引号会被本地 shell 吃掉，重定向落到设备 shell 手里）
3. 它是 `PreferenceMap` 的 protobuf：`search_history` 的值是一个 **JSON 数组字符串**
   （index 0 最新），`search_history_limit` 写 `N50`
4. 重开 App 即生效

⚠️ 这是**改用户数据**，先把原文件留一份底；验证完记得把档位键删回去（＝落回默认 20 条）。
