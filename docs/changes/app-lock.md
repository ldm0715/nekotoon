# 启动密码（应用锁）

## 背景

设置 →「隐私」新增**启动密码**：打开应用时要求验证才能进入。

- **主凭据**：六位数字密码 / 九宫格手势，二选一
- **指纹**：可选，和主凭据是**平级的两个选项**，锁屏上可以随时切换，**任一通过就进**
- 离开超过 **1 分钟**回来要重新验证
- 连续输错 **5 次直接退出**

「隐私」页原来是"只有一项"的，但 `hide-recents-content.md` 那次留了话 ——
新开一页是为了「以后有别的隐私项也有地方放」。

⚠️ 最终**没有**把它塞进隐私页内部，而是作为「隐私」**组**里的**另一个一级入口**
（`SettingsSection.APP_LOCK`）。设置主页那一组是按**主题**分的，不是"一个二级页只能有一个成员"。
于是「隐私」组现在两行：**启动密码** / 隐藏内容于最近任务。

## 现状里三个必须先处理的约束

1. **`AppNavHost` 没有任何前置门。** 现有的 `WorkModeDialog` 只是盖在
   **已经完整组合、可见、而且正在发请求**的内容上的一个 `AlertDialog`
   （`workModeAsked` 初值还是 `true`，冷启动第一帧永远先出内容）。
2. **项目刻意不依赖 appcompat / fragment**：`MainActivity : ComponentActivity`，
   Gradle 缓存里连 `androidx.fragment` 都没有。而 `BiometricPrompt` 只接受 `FragmentActivity`。
3. **全项目没有任何加密工具，也没有任何生命周期钩子**（无 `onPause` / `ProcessStopped` /
   `ProcessLifecycleOwner`）。"回到前台要重新验证"是全新基建。

## 改了什么

| 文件 | 改动 |
|---|---|
| `gradle/libs.versions.toml` · `app/build.gradle.kts` | 加 `androidx.biometric:biometric:1.1.0` |
| `MainActivity.kt` | 基类 `ComponentActivity` → `FragmentActivity`；内容外包一层 `AppLockGate` |
| `AndroidManifest.xml` | 加 `USE_BIOMETRIC` 权限 |
| `data/prefs/AppLock.kt`（新） | 类型 + **全部规则**（PIN 校验、手势补点、PBKDF2、定长比较） |
| `data/prefs/LockStore.kt`（新） | 独立 DataStore + 三态读取 |
| `di/AppContainer.kt` | `val lockStore` |
| `ui/lock/AppLockGate.kt`（新） | 前置门 + 1 分钟宽限 |
| `ui/lock/LockScreen.kt`（新） | 锁屏：指纹 / 主凭据两个可切换选项 |
| `ui/lock/PinPad.kt` · `PatternLock.kt` · `BiometricUnlock.kt` · `LockViewModel.kt`（新） | 三块输入与状态 |
| `ui/lock/LockSetupScreen.kt`（新） | 设置流程：验旧的 → 选方式 → 输两遍 |
| `ui/settings/SettingsSection.kt` | 新增 `APP_LOCK("app-lock", "启动密码")` |
| `ui/settings/SettingsScreen.kt` | 「隐私」组加一行「启动密码」（另一个一级入口） |
| `ui/settings/SettingsViewModel.kt` · `SettingsDetailScreen.kt` | `lockState` / `lockBiometric` + `AppLockSection` |
| `res/xml/backup_rules.xml` · `data_extraction_rules.xml` | 排除 `datastore/app_lock.preferences_pb` |

## 为什么

### 门是**替换**内容，不是盖在上面 ★

这是本次最关键的一条。`AppLockGate` 用的是 `if/else`：

```kotlin
is AppLockState.On ->
    if (viewModel.unlocked) content() else LockScreen(...)
```

未解锁时 `content()` **根本不会被调用** —— `AppNavHost` 没有被组合，于是没有
ViewModel、没有请求、没有详情页和阅读器。照抄 `WorkModeDialog` 那种
"叠一个对话框"的写法，首页在锁屏后面照样在跑。

### 读取必须是**三态**，不能是 `LockCredential?`

`null` 会同时意味着「DataStore 还没读回来」和「确实没设锁」。前者当成没锁的话，
冷启动会先亮一帧首页内容再盖锁屏。所以 `AppLockState` 有 `Unknown` / `Off` / `On` 三个分支，
`Unknown` 什么都不渲染。

⚠️ 这里的"安全侧默认值"和项目其它隐私项**刚好相反**：`hideRecents` / `workMode` 是
「读不到就先藏起来」，这里不能那么干 —— 读不到就锁住 = 把用户永久关在自己 App 外面。

### 凭据单独一个 DataStore

`allowBackup="true"`，而备份排除规则（`<exclude>`）**只能按文件排**。塞进现有的
`settings` 就只有两个选择：哈希被云备份带走，或者整个 `settings` 都不再参与备份
（主题、线路、搜索历史全丢）。单独一个文件才能只排它一个。

### 指纹是**平级选项**，不是"先弹指纹、失败再退回密码"

同时设了指纹和主凭据时，锁屏顶上是一个分段控件，用户自己选走哪条路，
**任一通过就进**。不做两步验证 —— 这是个「锁」，不是「二次确认」。

主凭据**不能省**：没有它的话，手指湿了、传感器坏了、或者用户换了只手，
就把自己锁在外面了。所以设置流程里指纹开关只在**已经设了主凭据**时才出现。

> 2026-09-20 补充：**「已经设了主凭据」= `current != null`，而不是「总开关开着」**。
> 后者在「刚打开总开关、还没挑方式」时也成立，于是能做出「开着指纹却没有密码」
> 这种说不通的状态。现在指纹那一行的 `enabled` 直接取 `current != null`，
> 没设主凭据时置灰，副标题改成「先设置数字密码或手势密码」。

### 为什么 `MainActivity` 换成了 `FragmentActivity`

`androidx.biometric` 的 `BiometricPrompt` 构造函数只接受 `FragmentActivity`
（1.1.0 的另外两个重载是 `Fragment` 和 `FragmentActivity + Executor`）。
`FragmentActivity` 是 `ComponentActivity` 的子类，`setContent` / `enableEdgeToEdge` /
`setRecentsScreenshotEnabled` 全都照常；**appcompat 依旧没有引入** ——
`androidx.fragment` 和 `androidx.appcompat` 是两个 artifact，`themes.xml` 那句
「纯 Compose，不依赖 appcompat」仍然成立。

### 必须在 Activity **RESUMED** 之后才弹指纹

`BiometricPrompt` 内部是个 `Fragment`。冷启动那一帧还在 `onStart`，
这时候调 `authenticate` 会抛 `IllegalStateException`。
用 `lifecycle.withStateAtLeast(RESUMED) { ... }` 等一手。

### ★ 哈希必须**离开主线程**（"输完密码卡一下"的根因）

PBKDF2 是**同步阻塞**的。`LockViewModel.submit` 一直是
`withContext(Dispatchers.Default) { verify(...) }`，但 `LockSetupScreen` 那版
**漏了**，直接在 `accept()` 里同步调 `verify()` —— 于是设置页里输完六位密码、
以及每次抬手画完手势，UI 都冻一下。

> 实测（JVM 单测的 `time` 属性，见 `AppLockTest`）：**10 万次迭代单次约 60–110ms**；
> 手机 ARM 核再慢 2–4 倍，就是 **200–400ms 的冻结**。这是肉眼一眼能看出来的卡顿。

**新写的任何调用 `verify` 的地方都要问一句：这段跑在哪个线程上。**

### ★ 迭代次数：2 万，而且**存进凭据**

两个决定，理由不同：

**为什么只有 2 万。** PBKDF2 的迭代次数是给**真正的密码**用的 —— 那里空间 2^40 以上，
每一次迭代都实打实乘在攻击成本上。这里不是：**六位数字只有 10⁶ 的空间**，
拿到 DataStore 文件的人在任何实用的迭代次数下都能爆破（几小时 vs 几十分钟）。
这个数字**几乎不影响安全性**，却实打实影响每一次解锁的等待。所以按"够用就行"取，
把每次解锁压到百毫秒以内；密码强度那边的补偿在 `pinError`（拒绝全同和连号）。

**为什么必须存进凭据（`LockCredential.iterations`）。** 不存的话，改一次常量就会让
**所有老密码当场失效**，等于把已经设过锁的用户全部关在门外。缺省值是
`LEGACY_ITERATIONS = 100_000`（最早那版固定用的值），`AppLockTest` 里有两条测试
专门钉住它 —— 那不是"默认迭代次数"，是**历史事实**，永远不要改。

顺带做了防御性钳制：迭代次数是从磁盘读回来的外部输入，被改成 `1000000000` 会卡成 ANR，
所以越界一律落回当前默认值。

### 设置页的版式：选项行必须装在 `SettingsCard` 里 ★

`LockSetupScreen` 里「选方式」那两行和「指纹」那一行**各自装在一张 `SettingsCard` 里**，
没有裸铺在页面灰底上。这条不是审美问题 —— `SettingsCard` 的 KDoc 写着：

> Material 3 的设置列表是**成组的行放在一个容器里**，不是裸铺在页面底色上
> （系统设置自己也是这么做的：灰底 + 白色圆角卡）。

`ThemeSection` 里还有一句专门的 ⚠️ 注释盯着这件事。**改动这一页时别把卡去掉。**

2026-09-20 起是**两组**：总开关一组、三种解锁方式一组。同一组里放
「这一页要不要锁」和「用什么解锁」两件事，四行会被读成平级的四个选项。
指纹与两个主凭据同组（它回答的是同一个问题：怎么解锁）。

### 自带数字键盘，不用 `OutlinedTextField`
锁屏上系统输入法一起来就会把圆点指示挤出去（这一页没有可滚动内容），
而且各家 ROM 的密码键盘长相差别很大。锁屏这种要求一眼认出的界面不该交给它。

### 弱口令只在**设置新密码**时拦

`pinError` 拦六位全同（`000000`）和六位连号（`123456` / `654321` / `234567`…）。
但**验证旧密码时一律不拦**：规则是可能以后才加的，老密码万一正好踩中，
用户就再也改不掉了。`LockSetupScreen` 里那个 `stage != Stage.VERIFY` 判断就是为它。

### 手势的"中间点自动补上"

从左上直接划到右下时，中间的 `4` 也应该被连上 —— 否则「0→8」和「0→4→8」
会变成两条不同的手势，而用户根本分不出来。规则在 `extendPattern`，有单测。

### ★ 运行时的锁改动**下次冷启动生效**（2026-09-20）★

门禁读的是**冷启动快照** `AppContainer.lockStateAtLaunch`，不是实时的 `lockStore.state`。
设置页里改锁只改 store，本次会话一律不生效，和「启动时检查代理」同一套（§`settings-second-pass.md` 4）。

**为什么非要这样。** 中间试过"实时读 + 会话中变了就放行"（`markUnlocked` /
`onCredentialSetInSession` / `relockOnNextStart` 那一套），它解决了"设完密码被自己锁在外面"，
但引出了更糟的一个：门禁的 `when` 分支会随 `state` 翻转，而 **`Off` 和 `On` 是两个不同的
分支组** —— 拨一下开关，Compose 就把整个 `content()` 拆掉重建，用户看到的是
**一开/一关启动密码，整个应用刷新一遍**（导航回首页、列表重新加载）。

快照把这件事从根上消掉：本次会话内 `state` 根本不变，分支就不会翻。
顺带那三个会话态方法全删了。

⚠️ **代价（已知并接受）**：关掉锁之后、重启之前，锁其实还在（快照仍是 `On`）。
用户离开超过 1 分钟回来仍会看到锁屏，用刚删掉的那个密码照样能进。
界面上的开关副标题写明了"下次启动才生效"。

⚠️ **不要把那个 `when` 里的 `content()` 复制成两份。** 快照只挡住了"运行时改锁"这一条路；
只要 `Off` 和 `On` 各自调用一次 `content()`，任何未来的状态变化都会重新触发同一个重建。

### 输错次数**不持久化**

第 5 次错了就退出，下次进来重新从 5 开始。持久化会把自己永久锁在 App 外面，
而这个锁要防的是「手机被旁边人拿去翻」，不是防取证 —— 代价和收益不成比例。

### "运行期间凭据状态变了" = 用户现场设的 ⋯ 已作废

这条（`AppLockGate` 里的 `initialStateResolved` + `markUnlocked`）**已经删掉了**，
理由见上面那节。现在运行期间的状态变化根本不进门禁。

## 别踩回去

1. **不要把门改成"叠一个对话框"。** 未解锁时必须 `content()` 不被调用，理由见上。
2. **不要把 `AppLockState.Unknown` 当成 `Off`。**
3. **不要把凭据挪回 `settings` DataStore** —— 备份排除只能按文件排。
4. **门禁读的是冷启动快照，不要改回实时订阅 `lockStore.state`** —— 拨开关会让整个应用重建。
   配套：那个 `when` 里 `content()` 只能出现一次。
5. **设置页里改锁要写明「下次启动才生效」**，否则用户会以为它没生效。
6. **验证旧密码时不要套 `pinError`。**
7. **弹指纹前确认 Activity 已经 RESUMED。**
8. **不碰 `FLAG_SECURE`。** 这是 `hide-recents-content.md` 定下的项目级决定 ——
   它会连用户主动截屏一起禁掉。验收清单里 C1 那条是红线。
9. **改 `LockCredential` 的字段前先想清楚**：JSON 解不出来时 `LockStore` 退化成
   `Off`（= 不锁）。那是为了避免把用户变砖，但也就意味着**字段改名会静默解除所有人的锁**。
10. **设置页的行不要裸铺在页面底色上**，一律包 `SettingsCard` —— 理由见上一节。
11. **`verify` 不许在主线程上直接调。** 这是踩过的坑：设置页那版同步调用，
   输完密码卡一下。任何新增的调用点都要丢到 `Dispatchers.Default`。
12. **改 `PBKDF2_ITERATIONS` 是安全的**（凭据自己带了次数），但
    **`LEGACY_ITERATIONS` 永远不要改** —— 那是历史事实，改了最早那版设的密码就全废。

## 已知局限（不假装没有）

1. **六位数字的空间只有 10⁶。** 加盐 PBKDF2 挡得住"随手拿到手机翻两下"的人，
   **挡不住**拿到本机 DataStore 文件后的离线爆破 —— 迭代次数取 2 万而不是几十万，
   正是因为在这个空间下迭代次数几乎不改变结论（见上）。这个锁的定位是**防旁人**，
   不是防取证。
2. **刻意不用 Android Keystore**：它会在备份 / 恢复、或用户清掉锁屏密码之后失效，
   结果是把人永久锁在自己的 App 外面。多挡的那一点爆破不值得这个代价。
3. **概览（最近任务）卡片**：1 分钟宽限意味着 `ON_START` 才上锁，快照可能拍到上锁前的画面。
   现有的「隐藏内容于最近任务」（默认开）正好覆盖这一点；但它是独立开关，
   用户手动关掉后就不再兜底 —— **尊重用户的显式选择，不偷偷覆盖**。
4. **指纹失败不扣次数。** 那个由系统自己管（连续失败会临时锁定），
   和「密码错了几次」不是同一个计数器。
5. **运行时的锁改动要重启才生效**：关掉锁之后、重启之前，快照仍是 `On`，
   离开超过 1 分钟回来仍会看到锁屏。这是「改快照」换掉「拨开关就重建整个应用」的代价。

## 验收清单

> ⚠️ `ui/lock/` 那几屏**没有自动化验证手段**（项目没有 Robolectric，也没有
> Compose UI 测试基建）。`AppLockTest` 只守着纯函数那一层（哈希、规则、补点）。

**通过的样子：**

1. 设置主页 →「隐私」组里**两行**：**启动密码** / 隐藏内容于最近任务。
   点「启动密码」→ 设六位数字 → 杀掉进程重开 → **必须验证才能进**。
1b. ⚠️ **【红线】在设置页拨那个总开关（开或关）→ 界面不许刷新**
   （导航不弹回首页、首页列表不重新加载）。刷新了就是门禁又在实时读 `lockStore.state`，
   或者 `content()` 在那个 `when` 里被写成了两份。
1c. 设完密码**不重启**，切后台再回来 → 不要求验证（本次会话本来就不生效）；
   杀掉进程重开 → 要求验证。开关的副标题上写着「下次启动才生效」。
2. **未解锁时 logcat（tag `Http`）没有任何请求** —— 首页真的没被组合。
3. 按 Home 切走，**30 秒内**回来 → 不要求验证；**超过 1 分钟**回来 → 要求验证。
4. 九宫格：从左上直接划到右下，中间那个点**自动连上**；不足 4 点给提示而不是当密码比对。
5. 同时开了指纹 → 锁屏顶上有「指纹 / 密码」两个选项，**切换即可换路**，任一通过都进。
6. 只设了主凭据（没开指纹）→ 分段控件**整个不出现**。
7. 连续输错 5 次 → **应用退出**；重新打开仍要求验证。
8. 已设密码时再进「启动密码」→ 要先验证旧的才能改；验证也不过 5 次就退出那一页。
9. 「关闭启动密码」有二次确认；关掉后直接进应用，指纹开关也一起清掉。
10. 在 App 内按**截屏键**（电源+音量下）→ **截图成功**，内容完整。
11. 设置流程的选项行**装在圆角卡片里**（灰底 + 卡片），不是一行行悬空的文字。

**失败的样子：**

- 锁屏后面还在跑请求 → 门被改成了叠加式，或者 `Unknown` 被当成了 `Off`。
- 冷启动先闪一帧首页 → 同上。
- 刚设完密码就被自己的锁挡住 → `markUnlocked` 那条逻辑没生效。
- 指纹弹窗一进锁屏就崩 → 没等 `RESUMED`。
- 解锁后切走再回来每次都问 → 1 分钟宽限没生效，或者 `unlocked` 的作用域不对（必须是 Activity）。
- **设完密码要重启 App 才生效** → `On` 那条出口误走了 `markUnlocked`，没置 `relockOnNextStart`。
- **刚设完密码就被自己的锁挡住** → 反过来了，`On` 那条出口没走 `onCredentialSetInSession`。
- 换机恢复后打不开 → 凭据被备份带过去了，检查两条 `backup` XML 里的排除项。
- 输完密码卡一下 → `verify` 被放在主线程上同步跑了（设置页那版就踩过）。
- 设过密码之后老密码突然打不开了 → 有人改了 `LEGACY_ITERATIONS`，
  或者忘了把 `iterations` 写进新凭据。
- 截不了屏 → **误用了 `FLAG_SECURE`，必须改回**。
