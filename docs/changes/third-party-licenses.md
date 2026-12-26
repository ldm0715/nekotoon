# 开源许可：从「只有字体」补成完整的一页

> 本文记录旧版许可页。当前内置字体为 MiSans VF，版权声明和[小米字体许可协议](../../app/src/main/res/raw/misans_license.txt)见「设置 → 关于 → 开源与字体许可」。

> 2026-09-23。起因是用户问「开源许可页除了字体，还有别的要加吗，够不够」——
> 查下来是**不够，而且严格说不合规**：APK 里一份第三方许可都没有。

## 一、为什么这一页是唯一的出口

`app/build.gradle.kts` 的 `packaging.resources.excludes` 里有这几条：

```kotlin
"/META-INF/LICENSE*", "/META-INF/NOTICE*",
```

这是 AGP 在合并 resources 时的标准做法（重复的 license 文件会让构建失败），
**但它同时把依赖自带的许可文件全丢掉了**。于是：

- Apache-2.0 §4(a) 要求「随分发提供 License 副本」、§4(d) 要求保留 NOTICE
- MIT 要求「在副本中保留版权声明与许可全文」
- OFL 1.1 要求「随分发保留版权声明与协议全文」

三家的落点只剩应用内这一页。**改依赖时忘了同步这一页 = 合规缺口**，
所以页面顶部的 KDoc 里写了那条核对命令。

## 二、依赖分档（逐个核过官方源，不是照 POM 抄）

| 许可 | 组件 |
|---|---|
| Apache-2.0 | androidx.*（Compose / Room / Work / Navigation / DataStore / Lifecycle / Biometric…）、OkHttp / Okio、Retrofit、kotlinx-coroutines + serialization、Kotlin 标准库、Coil 3、`org.jetbrains:markdown`、`org.jetbrains:annotations`、Compose Multiplatform 运行时、Accompanist、`io.github.kyant0:shapes`、Guava ListenableFuture、JSpecify、Poko annotations |
| MIT | `com.materialkolor:material-kolor`（© 2025 Jordon de Hoog）、`com.github.ajalt.colormath:colormath`（© 2021 AJ Alt） |
| OFL 1.1 | Noto Serif SC（内置字体的上游） |
| Apache-2.0（**修改版**） | `libs/backdrop/` —— Kyant Backdrop 的本地 fork，§4(b) 要求声明「已修改」 |

### ⚠️ 两个「照 POM 抄就会抄错」的地方

1. **`com.materialkolor:material-color-utilities` 的 POM 声明的是 MIT，实际是 Apache-2.0。**
   上游是 Google 的 `material-foundation/material-color-utilities`，materialkolor 的
   README 原文：「The module `material-color-utilities` is licensed under the
   Apache License, Version 2.0」。**以仓库 README / LICENSE 为准，别信 POM 的
   `<licenses>` 声明**（那个字段常年不更新）。
2. **`androidx.appcompat` 其实在包里。** `libs.versions.toml` 里那句
   「`FragmentActivity` 是 `ComponentActivity` 的子类，**不**引入 appcompat」是错的 ——
   `androidx.biometric:biometric:1.1.0` 的 POM 直接依赖 `androidx.appcompat:appcompat:1.2.0`
   （解析到 1.7.1），连 `appcompat-resources` 一起在 release runtime classpath 上。
   核对办法永远是跑一次依赖树，不是读注释：
   `./gradlew app:dependencies --configuration releaseRuntimeClasspath`。

### ⚠️ 页面原本还把源字体写反了

第一版写的是「内置字体 NekoToon **Sans** 由 Noto **Sans** SC 子集化而来」。
实际是 `NekoToon Serif` ← **Noto Serif SC**（`artwork/build_font.py` 的产出行、
`res/font/nekotoon_serif.ttf`、`Type.kt` 三处一致），而且漏了「这是修改版」这个
OFL 要求声明的点。**写许可页时，字体名、上游名、是不是修改版，三样都要对着
`build_font.py` 核，不能凭印象写。**

## 三、页面形态：五轮才定下来

| 版本 | 形态 | 结果 |
|---|---|---|
| 1 | 平铺 `Text`，无卡片骨架 | 用户：「乱」「一坨字全部放在一起完全没有层次感」 |
| 2 | 换成 `SettingsGroup` 骨架，全文全量铺开 | 17KB 英文全是灰字 |
| 3 | 全文收起，单独一张「协议全文 ⌄」卡 | 用户：「像占位符」—— 一张 64dp 的卡只装四个字，还重复三遍 |
| 4 | 全文长在标题卡内 | 用户：「标题和正文都没有分割线」 |
| 5 | 全文单独成卡 | 用户：「协议名可以做胶囊放在标题旁边，标题和说明之间要分割线」 |
| 6 | 标题 + 胶囊 + **卡内分割线** + 说明 | 用户：「既然我们固定了不用，还是把分割线去掉吧」 |
| **终版** | 标题 + 协议名胶囊 + 说明 +（展开）全文，同卡内 | — |

终版形状：

```
┌────────────────────────────────────────┐
│ 内置字体                  [OFL 1.1 ⌄]  │  ← 胶囊是这一组唯一的点击目标
│ NekoToon Serif 由 Noto Serif SC 派生…  │  ← 说明
│ （展开时）Copyright 2012 Google Inc. … │  ← 协议全文，bodySmall
└────────────────────────────────────────┘
```

几条定下来的理由：

- **协议名从标题挪进胶囊**：标题写「内置字体 · SIL Open Font License 1.1」时
  已经占满 296dp 的卡内可用宽度（360dp 屏），再塞一个控件必然把协议名截掉。
  Apache 与 MIT 两组的标题因此都叫「第三方组件」，靠胶囊（`Apache-2.0` / `MIT`）区分。
- **胶囊走 `ui/common/CountPill.kt` 的 `CountPillButton`**（32dp、`labelLarge`、
  `cardContainer` 底 + `outlineVariant` 描边、自带 48dp 触达槽位）。
  ⛔ **不要改用 `SettingsValueBadge`** —— 那枚是 `secondaryContainer`，
  在全 App 语义里表示「选中 / 生效」，用在动作上会读成「这个分组当前被选中」。
- **整行不可点，点击区只留胶囊**：行也可点的话，点标题也会展开，读起来像个开关。
- **⛔ 卡内不画分割线。** 第 6 版试过在标题行与说明之间加一条 `outlineVariant` 的
  hairline，用户当场否掉 —— 项目**固定不用分割线**（分组靠 2dp 缝、行靠内边距分层），
  整页只有这一处例外就成了第三种语言。标题与说明的分层交给 `SettingsRowShell`
  的 8dp 下边距 + `RowSubtitle` 自己的 4dp。
- **卡片 `position` 不随展开状态变**（只看组里有没有附带的内容卡）。
  早先那版写成 `if (expanded) FIRST else SINGLE`，展开时底角会从 28dp 硬跳到 4dp ——
  高度是弹簧、圆角是瞬跳，很扎眼。

## 四、内容组织

- **组件清单常驻可见，协议全文默认收起。** 清单回答的是「包里有什么」（给人看），
  17KB 英文正文是给法律看的 —— 直接铺开会把清单淹掉。
- 清单按**上游项目**分组（AndroidX / Google / JetBrains / Square / Coil 3 / Kyant /
  JSpecify + Poko），每行下面是具体模块名，AndroidX 那 40 个模块全列出来。
  ⚠️ **不写版本号** —— 版本号腐烂得比组件名快得多。
- **不放 GPL-3.0 全文**（约 35KB）。本应用自己的协议走「关于」里的仓库链接；
  35KB 单块文本的排版成本不划算。

## 五、为什么不引自动化插件

- `com.google.android.gms:play-services-oss-licenses` + `oss-licenses-plugin`：
  与「零账号、无遥测、不打 GMS」的定位直接冲突。
- `com.jaredsburrows:gradle-license-plugin` / `cashapp/licensee`：把一个**一年改三次**的
  静态清单换成构建期机制，不划算。
- 手工维护的成本 = 改依赖时跑一次依赖树核对。清单本身**不需要每个 artifact 一份全文**，
  三份全文（OFL 1.1 / Apache-2.0 / MIT）就覆盖全部 190 个 artifact。

## 别踩回去

- **⛔ 不要把三份全文改成 Kotlin 字符串常量。** 那是转录，改一个字没人发现。
  正文只能从 `res/raw/` 读。
- **⛔ 不要走 `MarkdownBody`。** 会把段内单换行压成空格（`Markdown.kt`），
  `---` 分隔行也会被画成分割线 —— 协议原文的排版就此失真。
- **⚠️ 删掉 `LicenseScreen` 里对 `R.raw.*` 的引用会让资源收缩静默删掉它**
  （`isShrinkResources = true`）。三份全文现在都被引用着，别把某一份的引用删了
  又忘了删文件。
- **⛔ 不要信 POM 的 `<licenses>`。** 见第二节那两条。
- **⛔ 不要拿 `surfaceVariant` / 中性族槽位画胶囊。** 见第三节那条。

## 验收清单

1. 设置 → 关于 → 开源许可，四组：本应用 / 内置字体 / 第三方组件·Apache-2.0 /
   第三方组件·MIT。**通过**：每组卡片圆角正常、组间距 28dp。
2. 卡片内自上而下是「标题 + 胶囊」/ 说明。**通过**：说明紧跟在标题行下面，
   两者之间**没有**分割线。**失败**：出现一条横线 → 有人把第 6 版加回来了。
3. 点胶囊。**通过**：全文在说明下面展开、胶囊里的箭头翻成向上；再点收起。
   **失败**：点**标题**也能展开 → 行的 `onClick` 没设成 `null`。
4. 展开内置字体那一组。**通过**：首行是 `Copyright 2012 Google Inc. All Rights Reserved.`，
   一路滚到底没有排版错乱。
5. 展开 Apache 那一组。**通过**：页面上出现的是 `Apache License / Version 2.0, January 2004`，
   右端有 `http://www.apache.org/licenses/`，**没有被压成一行或画成标题**（画成标题或
   出现分割线 = 有人换成了 `MarkdownBody`）。
6. Apache 组的组件清单卡常驻可见，七行，每行一个上游项目名 + 模块名，**没有版本号**。
7. 展开/收起时标题卡底部的圆角**不变**。**失败**：底角从 28dp 跳成 4dp → `position`
   又跟着 `expanded` 走了。
8. 开「液态玻璃」再进来一遍。**通过**：胶囊是玻璃面，文字与箭头仍清晰。

**失败的样子（对号入座）：**

- 点胶囊没反应 → `CountPillButton` 的 `onClick` 没接上，或整行那层 `clickable` 把它吃了。
- 胶囊看起来比别的药丸更"实" → 有人换成了 `SettingsValueBadge`（`secondaryContainer`）。
- 标题被截成「内置字体 · SIL Open F…」→ 协议名又被塞回标题里了。
- 清单里出现 `compose.material3 1.5.0-alpha28` 这种 → 有人加了版本号。
