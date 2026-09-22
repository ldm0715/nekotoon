# 阅读设置的默认值与启动页

## 做了什么

设置页新增二级页 **「阅读设置」**（`SettingsSection.READER`，路由 `settings/reader`），两组：

| 组 | 行 | 形态 |
|---|---|---|
| 阅读 | 阅读质量（原图 / 快速） | 分段，2 段 |
| 阅读 | 阅读方式（滑动 / 单页 / 双页） | 分段，3 段 |
| 阅读 | 翻页方向（从左往右 / 从右往左） | 分段，2 段；阅读方式选「滑动」时整卡置灰 |
| 启动 | 默认打开的页面（首页 / 书架 / 下载） | 行 + `SettingsOptionSheet` 抽屉 |

顺带三件事：

1. **「默认」与「本次」拆开了**。这三项（方式 / 质量 / 方向）以前改一次就落盘，
   阅读器弹层里随手切一下会把用户的默认也改掉；现在**只有设置页写 DataStore**，
   阅读器弹层里改的**只活这一次阅读**。
2. **翻页方向是全新功能** —— 在此之前全项目零 RTL（`grep` 无 `reverseLayout` / `layoutDirection`）。
3. **冷启动默认 tab** —— 在此之前恒定落「首页」（`rememberPagerState` 不带 `initialPage`）。

## 为什么

起因是用户提的需求：阅读的三件「怎么读」只有**一个入口**（阅读器底栏 Tune 图标打开的弹层），
而它们恰恰是**进阅读器之前**就该定好的；另外只想看缓存 / 下载的用户每次冷启动都得手动切一下。

**「分开」是用户明确选的**（我给的备选是「共用一份值」，推荐了共用，用户选了分开）。
所以下面这条是**刻意的行为回退，不是遗漏**：
在阅读器里换成双页读完一本，下次进来还是滑动，要永久改必须回设置页。

## 关键决定与坑

### 翻页方向

★ **用 `HorizontalPager(reverseLayout = ...)`，不用 `LocalLayoutDirection`**。
后者会把这一层的**文字**一起镜像（页码、提示语反着写），而这里要翻的只有页序。

★ **`ZoomableSpread` 加 `rtl` 形参，不在调用点对调实参**。
初版写的是 `left = if (rtl) second else first` —— **编译不过**，`left` 是 `ReaderPage`
非空、`right` 才是 `ReaderPage?`（缺页时在右槽放 `Spacer`）。而 RTL 要的恰恰是
**缺页时在左槽放 `Spacer`**（首屏独占那一页落右边，同官方）。所以方向必须下移到那一层：
`left` / `right` 现在是**页序**（`firstPageOfSpread` / `secondPageOfSpread`），
屏幕左右由 `rtl` 决定。

⛔ **`PageSpread.kt` 一个字不动**。它算的是「哪两页配一对」，与屏幕左右无关，
那条不变量由 `PageSpreadTest` 钉着。让方向渗进那些纯函数，会把「第 N 页属于哪一屏」
一起带歪，而那个换算是**单页 ↔ 双页切模式时位置保持**的依据。

★ **点击分区要对调**。`ZoomableBox` 收到的 `onClickLeft` / `onClickRight` 是按**屏幕**
分的（`position.x < third`），不跟着页序翻，RTL 下就成了反着点。
对调之后：点左边 = 下一页、手指从左往右拖 = 下一页 —— 两者与「下一页在左边」自洽。

### 冷启动默认页

★ **必须同步读**。`rememberPagerState` 的 `initialPage` **只在首次组合生效**，
DataStore 是异步的 —— 异步读会先落首页再跳一下。
照 `AppContainer` 里 `cacheLimitMb` / `downloadBoot` 那两个 `runBlocking` 先例加了第三个。
代价比那两处还小：DataStore 的状态这时已在内存里（那两处已经读过一次），这一读是内存命中。

★ **按 `key` 反查下标**（`TABS.indexOfFirst { it.key == startTabAtLaunch.key }`），
不写死数字 —— 下标会随 tab 增删漂移。`StartTab` 的 `key` 就是 `TABS` 元素的 `key`，
两边**靠约定对齐**，没有编译期约束。同理 `StartTab` 枚举**刻意不含「设置」**，
而 `TABS` 里有 `"settings"` —— 对不上时 `parseStartTab` 落 `HOME`，不崩。
（`ReaderModeParseTest` 里钉了 `"settings"` → `HOME` 这条。）

★ **`setStartTab(HOME)` 走「删 key」**，不写 `"home"` —— 同 `setImageAdjust` 那条原则：
「没存过」和「存了个默认值」不该是两种状态，否则以后改默认启动页时，
没动过这项的老设备会永远停在旧默认。

⚠️ 进程被系统杀掉后重建时，`rememberPagerState` 自带的 saveable 恢复会**盖过**
`initialPage`，落在用户离开时那一页。**那正是想要的**，别去干预。

### 「默认」与「本次」的边界

`ReaderViewModel.setMode` / `setHighSpeed` 删掉了 `settings.setXxx` 那一行，
新增的 `setDirection` 同样只改 `_state`。现在写 `reader_mode` / `high_speed` /
`reader_direction` 的**只有 `SettingsViewModel`**。

⚠️ **但双指缩放与画面调节仍然落盘**（`setZoomEnabled` / `commitImageAdjust` 没动）：
它们是「调一次管很久」的观感设置，不是「这次怎么读」。所以弹层里那五行是
**三行会话态 + 两行落盘**的混合体，这是有意的不对称，别「统一」掉。
（`setZoomEnabled` 的 KDoc 明写要落盘：「不然每次进阅读器又自己开回来」。）

### 设置页的三行排布

★ **一行，不竖排**：标签在左（`weight(1f)`），分段贴内容宽靠右。
初版做成「标签在上、分段占满整行」的两行式，用户否掉。

★ **`CapsuleSegmentedButton` 加了 `fillWidth`**（默认 `true`）。它内部每段是
`Modifier.weight(1f)`，**跟一行标签并排时不关掉会把标签挤成零宽**。
主题页那种「独占一整张卡」的用法保持 `true` 不动。

★ **三张卡走 `SettingsContentCard` 的默认 8dp，不是 `ThemeCard` 的 16dp**：
一行内容 + 16 落在 64dp，与同页的行卡等高；16dp 那档是给主题页「一整块色卡 / 网格」留余量的，
一行内容套上去会高出 8dp。所以 `ThemeCard` 的改名（一度改成 `ControlCard`「两页共用」）
**整个撤掉了**，主题页零改动。

⚠️ **禁用只降一次 alpha**。`SettingsContentCard(enabled = false)` 已经把整卡降到 0.45，
**不在文字上再叠行内那档 0.38**（0.45 × 0.38 ≈ 0.17，淡到看不清）。
`enabled` 只用来**拦输入** —— 那一档只改观感，分段控件必须自己再接一次 `enabled`。

## 别踩回去

- ⛔ **别把 `settings.setReaderMode` / `setHighSpeed` 加回 `ReaderViewModel`** —— 那会
  让「阅读器里随手切一下」静默改掉用户的默认，正是这次拆开的理由。
- ⛔ **别用 `LocalLayoutDirection` 做翻页方向** —— 文字会跟着镜像。
- ⛔ **别动 `PageSpread.kt`**，也别把 `rtl` 往那三个纯函数里塞。
- ⛔ **别给 `CapsuleSegmentedButton` 去掉 `fillWidth`**，也别在并排的场合传 `true`。
- ⛔ **别把启动默认页改成异步读**（会看到一次可见的 tab 跳变）。

## 验收清单

| # | 通过的样子 | 失败的样子 |
|---|---|---|
| A1 | 设置 → 阅读设置：三行分段可点，退出重进保持 | 选完退出重进又回到旧值（写入没落盘 / 读的不是同一个 key） |
| A2 | 阅读方式选「滑动」时「翻页方向」整卡变灰、点不动；切回单页恢复可点 | 灰了但还能点（`enabled` 没传进分段控件）；或颜色正常但点不动（卡片 alpha 没生效） |
| B1 | 默认设「双页 + 从右往左」，进任意作品：**首屏封面在右边** | 封面在左边（`rtl` 没传到 `ZoomableSpread`）；或封面在右但**左半边有一块空白**（Spacer 位置反了） |
| B2 | 同上一屏里 `2 | 3` 页的排布是**页号大的在左** | 两页左右颠倒（`rtl` 没生效，但首屏看不出，只有成对的那几屏才暴露） |
| B3 | 手指**从左往右**拖 = 下一页；点**屏幕左边三分之一** = 下一页 | 手势与点击方向相反（只改了 `onClickLeft` 没改 `reverseLayout`，或反过来） |
| B4 | 纵向滚动（滑动）模式下方向整行是灰的，且**滚动行为不受方向影响** | 上下滚动也被镜像（把 `rtl` 传给了 `VerticalReader`） |
| C1 | 阅读器弹层里把方式改成滑动读完，退出再进同一本 —— **回到默认** | 再进还是滑动（`ReaderViewModel` 又在写 DataStore 了） |
| C2 | 阅读器弹层里改「双指缩放 / 画面调节」，退出再进 —— **保持** | 被一起改成会话态了（那是另一个刻意的设计，别顺手统一） |
| D1 | 默认页选「下载」，**杀进程**再从桌面图标启动 —— 首屏是下载 tab | 先闪一下首页再滑到下载（异步读）；或干脆还是在首页（同步读没接线） |
| D2 | 同一运行期内切到别的 tab 再切回来，不被「默认页」拽回去 | 每次切 tab 都被弹回默认页（把默认当成了强制目标） |
| E1 | 不做任何改动时：冷启动仍落首页，阅读器仍是滑动 + 从左往右 | 升级后老设备的阅读方式被重置（`reader_direction` 的回落值取错） |

> B1–B3 是本次最需要真机确认的一组 —— `reverseLayout` 与点击分区的**方向自洽性**
> 只能靠手指验，代码上两者是分开改的，改错一处不会编译报错。
