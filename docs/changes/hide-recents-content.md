# 在「最近任务」里隐藏内容

设置里新增「隐私」二级页，里面一项开关：**隐藏内容于最近任务**（默认开）。

打开后把 App 切到后台，任务切换器里那张卡片只显示一块素色，而不是刚才的界面。

## 为什么做

`WorkMode`（显示级别）管的是「App 在前台时渲染什么」，管不到**系统给后台任务拍的那张快照**。
所以在默认的「马赛克」档下，用户按 Home 键退出去、再划开最近任务，
看到的仍可能是**详情页标题、搜索关键词、书架里的作品名**这些界面骨架 —— 正好是
「同事从背后瞄一眼」这个场景里最先漏出去的东西。

这不是一个可以靠视觉手段解决的问题：那张快照由系统拍，App 画得再糊也没用，必须关掉。

## 做了什么

| 位置 | 改动 |
|---|---|
| `MainActivity.kt` | 订阅 `hideRecents`，用 `setRecentsScreenshotEnabled(!hideRecents)` 应用 |
| `data/prefs/SettingsStore.kt` | `hide_recents` 布尔键 + `hideRecents` Flow + `setHideRecents`，**读不到默认 `true`** |
| `ui/settings/SettingsSection.kt` | 新枚举项 `PRIVACY("privacy", "隐私")` |
| `ui/settings/SettingsScreen.kt` | 主页新增「隐私」分组 + 一行入口 |
| `ui/settings/SettingsDetailScreen.kt` | `PrivacySection` + 新的共用件 `SwitchRow` |
| `ui/settings/SettingsViewModel.kt` | `hideRecents` StateFlow + `setHideRecents` |

## 用的是哪个 API

**Android 13（API 33）** 起的 `Activity.setRecentsScreenshotEnabled(boolean)`，
默认 `true`。设 `false` 后系统**不再为概览界面截图**。

这是从本机 SDK 源码 `$ANDROID_SDK/sources/android-36.1/android/app/Activity.java` 读到的契约，
不是猜的。原文：

> If set to false, this indicates to the system that it should never take a screenshot of the
> activity to be used as a representation in recents screen. … Note that the system may use the
> **window background of the theme** instead to represent the window when it is not running.
>
> Also note that in comparison to `FLAG_SECURE`, this **only affects** the behavior when the
> activity's screenshot would be used as a representation when the activity is not in a started
> state, i.e. in Overview. The system may still take screenshots of the activity in other contexts;
> for example, when the user takes a screenshot of the entire screen…

调用链（同一份源码）：`Activity` → `ActivityClient.setRecentsScreenshotEnabled` →
binder `IActivityClientController` → system server。

## 几个刻意的决定

### 不用 `FLAG_SECURE`

`FLAG_SECURE` 是 Android 13 之前唯一的办法，但它会连带把**用户自己按截屏键**也禁掉 ——
这个 App 的用户有正当的截屏需求（分享、留档），为一张后台卡片付出「完全不能截图」的代价
不划算。`setRecentsScreenshotEnabled` 只影响概览界面那一处，其余截图场景全部照常。

> **2026-10-15 补充**：「不用」说的是**这一项**，仍然成立。后来另开了一个**默认关**的
> 「禁止截屏」开关（`1e5a06b`，`SettingsStore.blockScreenshots`），`FLAG_SECURE` 只在那里用。
> 下面 C / F 两组验收项按**默认态**读（开关关着）。

### API 33 以下**不做兜底**

就上面那条：唯一的兜底手段是 `FLAG_SECURE`，副作用远大于收益。
2026 年了 Android 13 以下的占比也很低。

低版本用户在设置页会看到这一项**置灰 + 写明「需要 Android 13」**，而不是把它藏起来 ——
藏掉的话用户不知道有这回事，也分不清是「没找到」还是「系统不支持」。

### 默认 `true`，且 `initialValue` 也必须是 `true`

和 `WorkMode` 默认 `MOSAIC` 是同一条原则：宁可多糊一层，也不要在用户没表态之前先把内容亮出去。

`collectAsStateWithLifecycle(initialValue = true)` 这个初值**不能省**，也不能图省事写 `false` ——
它是「DataStore 还没读回来」那一小段的状态。写 `false` 的话，冷启动瞬间把 App 切后台，
系统会抢在值到达之前按**不隐藏**拍一张快照。取 `true` 则两种可能都落在安全侧。

### 不合并进「显示级别」

两者看着都像「防社死」，但**作用的时刻不同**：

| | 管什么 |
|---|---|
| `WorkMode` | App **在前台**时渲染什么 |
| `hideRecents` | App **退到后台**后系统那张快照里有什么 |

而且 `WorkModeSection` 是个三选一单选组，往里塞一个独立开关会把那组语义搅浑。
所以新开一页。**两条路径都要走**：`WorkMode = NO_IMAGES` 仍可能让后台卡片拍到标题和界面骨架。

### 新建「隐私」二级页，而不是在主页放内联开关

`SettingsScreen` 的 KDoc 写着「**只放入口，不放具体设置**」，主页每一行都是
「标题 + 当前值 + 右尖括号」。塞一个当场生效的 `Switch` 进去，会多出一种和现有 6 行
都不一样的行类型。新开一页保住那条规则，以后有别的隐私项也有地方放。

### `SwitchRow` 是新写的共用件，不是 `ChoiceRow` 加参数

几何完全照抄 `ChoiceRow`（同样的内边距、`bodyMedium` 标题、`bodySmall` 描述），
只把右边的单选圈换成开关。两者语义不同（一组里选一个 vs 独立开关），
硬合成一个带 `mode` 参数的组件会让两边都难读。

整行可点（`Switch` 的 `onCheckedChange` 传 `null`），否则行和开关会各有一层涟漪 ——
和 `ChoiceRow` 把 `RadioButton.onClick` 传 `null` 是同一个理由。

### 改完不用回灌

`setDohEndpoints` 写完要显式灌回 `DohDns`，那是因为 `AppContainer.init` **只读一次** DataStore。
这个设置在 `MainActivity` 里是**订阅**的，写完下一帧自己生效，不需要类似的回灌。

## 已知的边界

### 实测确认（2026-09-18）

本机 **OPPO / 一加系 ROM，Android 16（API 36）**：退到后台后划开最近任务，
本应用的卡片确实是一块**素色**，看不到标题 / 封面 / 列表。

**但不要据此认为厂商 ROM 一定遵守。** 有 ROM 在概览界面用的是「应用画面的**实时镜像**」
而不是快照，那种实现下 `setRecentsScreenshotEnabled(false)` 未必挡得住 ——
换设备 / 换 ROM 时要按清单重验。

### App 仍在前台时划开最近任务

露出的可能是实时画面而不是那张快照 —— 官方契约只承诺
「activity 不在 started 状态、快照被用作代表时」。真正的风险场景
（退到后台之后**再**被别人划开）是覆盖到的。

### 没有自动化验证手段

`dumpsys activity activities` 在 API 36 上不输出这个标志，
`/data/system_ce/0/snapshots/` 无 root 读不了。只能靠肉眼。

### 在「显示级别 = 马赛克」档下卡片的观感

卡片是**纯色块**而不是「糊掉的画面」—— 因为系统根本没截图，不是截了再打码。
想要「能看出是哪个 App 但不露内容」的效果是做不到的，这是这个 API 的固有形态。

## 测试

`./gradlew :app:testDebugUnitTest` 通过。

**没有新增单测** —— 这一项没有任何纯函数可抽，它的全部逻辑就是一个开关到一次
框架调用的映射，而框架调用在 JVM 上不存在（`Activity` 是 Android 类，本工程没有 Robolectric）。
真正的验证只能上真机，见 本文末尾的「验收清单」。


---

## 验收清单

> ⚠️ 这一项**没有自动化验证手段**（`dumpsys` 不输出该标志、快照目录无 root 读不了），
> 全靠下面的肉眼判断。而它又**只有 Android 13+ 才生效**，低版本设备整个清单只有 F 组可跑。

## A. 默认就是开的

- [ ] **A1** 全新安装（或先在设置里关掉再覆盖安装一次）→ 进「设置 → 隐私」
  - ✅ 开关是**开**的
  - ❌ 是关的 → `SettingsStore.hideRecents` 的默认值没落到 `true`
- [ ] **A2** 设置主页「隐私」那一行的右侧摘要
  - ✅ 显示「已隐藏」
  - ❌ 显示「显示」→ 主页那行读的和二级页不是同一个来源

## B. 核心：退到后台后卡片是空的 ← 这一组是重点

**先制造一个「一眼就该社死」的界面**：打开某作品的详情页（标题、封面、标签全在），
或者搜一个词让结果列表铺满一屏。

- [ ] **B1** 停在上面那样的界面 → 按 **Home** 键 → 划开**最近任务**
  - ✅ 本应用的卡片是一块**素色**（浅色模式 `#F2F2F7` 灰、深色模式 `#101112` 近黑），
    看不到标题 / 封面 / 列表
  - ❌ 卡片里还是刚才那个界面 → 功能没生效，见下面的排查表
- [ ] **B2** 换几个不同的界面重复 B1：首页推荐流 / 阅读器 / 设置页
  - ✅ 每一处都是素色卡片
- [ ] **B3** 切到别的 App、再回来、再退出去，重复几次
  - ✅ 始终是素色（不是「只有第一次生效」）

## C. 不该受影响的东西 ← 反向验证，同样重要

- [ ] **C1** 在 App 内按**截屏键**（电源+音量下）
  - ✅ **截图成功**，内容完整
  - ❌ 提示无法截图 / 截出来是黑的 → 误用了 `FLAG_SECURE`，必须改回
- [ ] **C2** 用系统录屏 / 投屏整个屏幕
  - ✅ 能正常录到 App 画面
- [ ] **C3** 多任务界面里**长按本应用的卡片 → 截图**
  - 这一处**允许**也被挡住（它取的就是那张快照），不算失败。

## D. 开关真的能关掉

- [ ] **D1** 设置 → 隐私 → 关掉开关 → 回主页看那一行
  - ✅ 摘要变成「显示」
- [ ] **D2** 关掉后重复 B1
  - ✅ 这次卡片里**是**刚才的界面（说明之前挡住的确实是这个开关，不是巧合）
  - ❌ 关了还是空的 → 开关没接上，或者别处也在挡
- [ ] **D3** 再打开 → 重复 B1 → 又变回素色
- [ ] **D4** 杀掉 App 重进，看设置里的开关
  - ✅ 保持上次的状态

## E. 冷启动那一小段

- [ ] **E1** 从最近任务里把 App 划掉 → 重新点图标启动 → **刚出现界面就立刻按 Home**
  - ✅ 卡片仍是素色
  - ❌ 露出了界面 → `MainActivity` 里 `collectAsStateWithLifecycle` 的 `initialValue`
    没写成 `true`（DataStore 还没读回来就先按「不隐藏」拍了一张）

## F. 低版本（只有 Android 13 以下的设备才跑这一组）

没有这种设备就跳过，并在 checklist 里记一笔「本机 API ≥ 33，F 组未执行」。

- [ ] **F1** 设置主页「隐私」那一行
  - ✅ 是**灰的**、点不动，摘要显示「需要 Android 13」
  - ❌ 能点进去、开关还能拨 → 版本判断没接上
- [ ] **F2** 无论开关怎么显示，退到后台的卡片
  - ✅ 会**正常显示**界面 —— 这是**预期行为**（刻意不做 `FLAG_SECURE` 兜底），不是 bug
- [ ] **F3** 在 App 内按截屏键
  - ✅ 正常截图（正因为没做兜底）

---

## 出问题时往哪看

| 现象 | 大概位置 |
|---|---|
| B 组全红 | `MainActivity` 里那个 `LaunchedEffect(hideRecents)` 没跑，或 `Build.VERSION` 判断写反了 |
| B 组全红且设备是厂商 ROM | 见 `changes/hide-recents-content.md` 的「已知的边界」—— 该 ROM 可能用实时镜像而非快照，挡不住 |
| A1 默认是关的 | `SettingsStore.hideRecents` 的 `?: true` |
| C1 截不了屏 | 误用了 `FLAG_SECURE`，必须改回 `setRecentsScreenshotEnabled` |
| D 组关不掉 | `SettingsViewModel.setHideRecents` / 主页入口 `onClick` |
| E1 露了界面 | `MainActivity` 里 `initialValue` 没写 `true` |
| F1 在低版本能点 | `SettingsScreen` / `PrivacySection` 里的 `Build.VERSION.SDK_INT` 判断 |
