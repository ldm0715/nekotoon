# 轻量提示条（toast）：设置项与批量操作的反馈

## 做了什么

1. **提示条收敛成全 App 唯一一处**。`AppSnackbarHost` 原来只在搜索页、详情页各挂一份
   （各自 `remember { SnackbarHostState() }` + 页面底部 `align`），现在挂到 `AppNavHost`
   根 `Box` 的**最后一个子节点**。两个页面各自的宿主，以及那两个只为「托住底部对齐的
   提示条」而存在的 `Box(fillMaxSize)` 一并删掉 —— 二级页的位置不变（见下）。
2. **发送入口 `LocalNotifier`**（`ui/common/AppNotifier.kt`）：`(String) -> Unit` 的
   CompositionLocal，形态与默认值都照 `LocalGoHome`。
3. **ViewModel 侧的一次性提示**：`Notice(id, message)` + `SettingsViewModel.notice`
   （`StateFlow<Notice?>`）+ `consumeNotice()`，由 `AppNav.kt` 的 `NoticeLayer` 单点转发。
4. **接线：**

   | 动作 | 文案 |
   |---|---|
   | 存储 → 清除图片缓存 | 已清理图片缓存 |
   | 启动密码 → 设新密码 | 已设置启动密码 |
   | WebDAV → 配置弹窗「确定」成功 | 连接正常 |
   | WebDAV → 新建文件夹 | 已新建「xxx」 |
   | WebDAV → 就用这个文件夹 | 已设为备份文件夹 |
   | 下载位置 → 迁移跑完 | 已迁移到新位置 / 已迁回应用私有目录 |
   | 下载位置 → 放弃迁移 | 已放弃迁移 |
   | 下载页多选删除 | 已删除 N 本的下载 |
   | 书架「收藏」列多选 | 已取消 N 本的收藏 |
   | 书架「浏览记录」列多选 | 已从浏览记录删除 N 本 |
   | 书架「已缓存」列多选 | 已删除 N 本的本地文件 |
   | 书架分组内「移出分组」 | 已从「分组名」移出 N 本 |
   | 书架长按 → 分组弹层保存 | 已更新分组 / 已新建并加入分组 |

5. **顺带修掉一处死代码**：`SettingsViewModel.testWebdav()` 成功时写的 `"连接正常"`
   从来没有被渲染过 —— `WebdavBackupScreen` 在成功分支主动 `consumeWebdavNotice()`
   把它清掉了。现在成功走提示条，那句话才真的会显示。

## 为什么

设置二级页**不坐 `Scaffold` 的内容区**（`AppNav.kt` 那个 `Scaffold` 只服务 tab 层且
`bottomBar = {}`，二级页是直接铺在根 `Box` 上的 `NavHost`），页面里没有
`SnackbarHostState` 宿主 —— 所以 `ui/settings/` 目录下 `AppSnackbarHost` 零引用，
也所以宿主必须提升到 `AppNavHost` 才有得用。

而这一批动作做完之后界面**没有任何可见变化**：清理缓存、设密码、新建文件夹、批量删除，
用户只能靠「数值好像变了」「列表少了一行」自己推断。（`ui/settings` 里唯一的事件通道
`_webdavNotice` 只服务失败弹窗。）

## 关键决定与坑

★ **不新造提示组件，也不换系统 `Toast`**：直接复用现成的 `AppSnackbarHost`（玻璃提示条）。
`AppNav.kt` 里那处 `android.widget.Toast`（「再返回一次退出」）保持原样 —— 它注释里
「这一层没有 `SnackbarHost`」的理由现在不成立了，但那条提示是瞬时的、没有操作入口，
不值得为它换实现。

★ **宿主的作用域必须在 `AppNavHost` 那一层**，不能是页面的 `rememberCoroutineScope()`：
「就用这个文件夹」点完立刻 `onBack()`，页面级作用域会在提示条入场之前就被取消。
症状是「有的提示出得来，有的出不来」，很难查。

★ **不引入 `SharedFlow` / `Channel`**：一次性事件沿用项目既有范式 ——
`StateFlow<Request?>` + 单调递增 `id` + `LaunchedEffect(id)`（见
`ReaderViewModel.SeekRequest`）。`id` 是必需的：`StateFlow` 靠相等性去重，
只有文案而 id 不变的话第二次会被吞掉。

★ **`setAppLock` 保持 `viewModelScope.launch`，不改成 `suspend`**：改成 `suspend` 会让
「设置启动密码」这次落盘绑在页面的 `rememberCoroutineScope` 上，用户快速退出即被取消 ——
安全设置静默丢失不可接受。代价是页面拿不到完成时刻，所以它走 VM 那条通道。
`clearAppLock` 反过来：关掉之后开关会翻回关闭态，本身就是可见反馈，**不发**提示。

★ **`ModalBottomSheet` 是独立 window，会盖住提示条**：material3 的 Android 实现走
`ComponentDialog`（真实 Android `Dialog` + scrim），压在主 window 之上。所以
**分组管理 sheet 里的新建 / 重命名 / 解散分组刻意不发提示** —— 那两个动作的结果列表
当场就变了，而且提示条被 sheet 盖住根本看不见。理由写在 `ShelfScreen` 的注释里。
（出处：本地缓存 material3 `1.4.0` 的 sources jar；`1.5.0-alpha28` 只有 aar 没有 sources。）

★ **弹层关闭时序**：`AlertDialog` 同样是独立 window。各处在确认后都是**先关窗再落库**
（`pendingDelete = null` 在 VM 调用之前），提示条在弹窗退出动画之后才入场。
接线时别把 VM 调用挪到关窗之前。

★ **提示条要给底栏胶囊让位**：`.navigationBarsPadding()`（这一层不吃 `Scaffold` 的
`inner`，同 `TabBar`）→ `padding(Spacing.lg)` → `padding(bottom = LocalBottomBarOverlap.current)`
（tab 层 76dp、二级页 0）。二级页那一档算下来与改造前那两处局部挂载完全同位置。

★ **`NoticeLayer` 单独拆成一个 composable**：`notice` 与 `LaunchedEffect` 直接写在
`AppNavHost` 里的话，每发一条提示都要把整个 `AppNavHost` 重组一遍。

★ **迁移完成只能靠状态推断**：迁移在 Worker 里跑，本页看不到返回值。判据是
「`location.migration` 从非空落回 `null`」—— 失败时它**保持非空**（失败横幅与「重试」
就画在 `migrat != null` 那一支里）。所以放弃迁移必须**先清掉** `pendingDone`，
否则会被报成「已迁移到新位置」。文案刻意不带目标名：目标名要等 DataStore 回流，
与 `migrat` 落回 `null` 不保证同帧，读到的可能还是旧位置。

**刻意没做：**

- **开关 / 滑杆 / 单选那一类**（主题、工作场合、缓存上限、DoH、线路选择、玻璃强度、
  以及「关闭启动密码」）——值变即反馈，再加提示只会把提示条变成噪声。
- WebDAV 配置弹窗除「连接正常」之外不加：弹窗关闭本身已表达「配置被接受」。
- `ShelfViewModel` 那几个 `runCatching` 吞掉的失败**不加提示** —— 要补得先动异常处理
  与文案映射（`ShelfViewModel.kt` 四处），是另一件事。
- 不改 `SnackbarHostState.showSnackbar` 的默认时长（4 秒，同现有「已复制」）。

## 别踩回去

- ⛔ **别把提示条再挂回页面里** —— 全 App 只有 `AppNavHost` 上那一处。
- ⛔ **别在 `ModalBottomSheet` / `AlertDialog` 内部发提示**，会被窗口盖住。
- ⛔ **别去掉 `notifier` 那个 `remember`** —— 每次重组换一个新 lambda，会让所有读
  `LocalNotifier` 的页面无谓重组。
- ⛔ **别把弹窗确认里的 VM 调用挪到关窗之前**。
- ⛔ **别给开关 / 滑杆那一类再补提示**，尤其是「关闭启动密码」。
- ⛔ **别把 `Notice` 的 `id` 去掉** —— 同一条文案连发两次会被 `StateFlow` 吞掉。
- ⛔ **别把 `setAppLock` 改成 `suspend`** —— 见上。

## 验收清单

| # | 通过的样子 | 失败的样子 |
|---|---|---|
| A1 | 设置 → 存储 → 清除图片缓存 → 出「已清理图片缓存」 | 没有任何反馈；或提示压在底栏胶囊下面 |
| A2 | 设置 → 启动密码 → 设 PIN 并确认 → 「已设置启动密码」 | 没提示；或**关闭**密码时也弹一条（不该有） |
| A3 | WebDAV 配置弹窗填**对**地址点确定 → 弹窗关 + 「连接正常」 | 弹窗关了但什么都不显示（退回死代码那版） |
| A4 | WebDAV 填**错**地址 → 只有失败弹窗，**不出现**「连接正常」 | 失败时也报连接正常 |
| A5 | WebDAV 文件夹页新建文件夹 → 「已新建「xxx」」并下钻 | 下钻了但没提示 |
| A6 | WebDAV 文件夹页点「就用这个文件夹」→ 退回上一页 + 「已设为备份文件夹」 | 页面退回了，提示没有（宿主作用域挂错了层） |
| B1 | 下载位置换文件夹 → 进度块跑完后「已迁移到新位置」 | 进度块消失但无提示；或提示出现在迁移**开始**时 |
| B2 | 迁移中放弃 → 「已放弃迁移」，且**不出现**「已迁移到新位置」 | 报成迁移成功 |
| B3 | 迁移**失败** → 只有失败横幅与「重试」，不出现成功提示 | 失败也报成功 |
| C1 | 下载页多选 3 本删除 → 「已删除 3 本的下载」 | 数量不对；或没提示 |
| C2 | 书架三列各多选删除一次 → 四种文案各自正确、数量对 | 复用了同一句文案 / 数量写死 |
| C3 | 书架分组内「移出分组」→ 文案里点出那个分组名 | 组名是空的 |
| D1 | 书架长按作品 → 分组弹层保存 → 「已更新分组」 | 没提示；或被 sheet 盖住看不见 |
| D2 | 分组管理 sheet 里新建 / 重命名 / 解散 → **不弹**提示，列表当场变化 | 弹了一条（且被 sheet 盖住） |
| E1 | 详情页复制 → 「已复制「…」」位置与改造前一致 | 位置变了 / 不出现 |
| E2 | 搜索页长按历史胶囊 → 「已删除」 | 不出现 |
| F1 | 在书架 / 下载页（tab 层）触发一次 → 提示条浮在底栏胶囊**之上**，胶囊仍点得动 | 压在胶囊上 / 点胶囊没反应 |
| F2 | 连续触发两条 → 一条条播完，第二条不被吞 | 第二条不出现 |
