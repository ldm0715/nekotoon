# 首页头部：显示级别快捷切换键 + 搜索入口底色

## 做了什么

1. 首页搜索框右边加一枚 48dp 图标键，点一下把**显示级别**切到下一档
   （正常 → 马赛克 → 不出图 → 正常），写回 DataStore。
2. 同一个头部里，搜索入口的底色从 M3 搜索框自己的 `surfaceContainerHigh`
   换成 `cardContainer` + 1dp `outlineVariant` 描边。

## 为什么这么做

### 给显示级别开一个快捷入口

三档（`WorkMode.OFF` / `MOSAIC` / `NO_IMAGES`）原本只有
「设置 → 显示级别 → 抽屉里选中」这一条路，三步。公共场合需要它快。

- 图标画的是**当前档**，不是点下去会变的那一档 —— 与 `ListToolbar` 那枚视图切换键**相反**。
  两档时「当前」和「目标」互为反演，画哪个都读得出来；三档时用户推不出循环顺序，
  画目标档等于让他猜。所以画当前档，把动作写进 `contentDescription`。
- 三枚图标刻意**不共用眼睛那一族**：正常 `Visibility`（睁眼）/ 马赛克 `BlurOn`（模糊点阵）/
  不出图 `VisibilityOff`（划掉的眼）。马赛克是三段里唯一「看得见但看不清」的一档，
  再画一只眼睛会被读成「另一种看不见」。
- 尺寸取 `Sizes.ToolbarHeight`(48dp) 而不是工具栏图标键那一档的 32dp：它是搜索条的同排邻居，
  同高才读成一对；48dp 也正好是玻璃边饰的参照尺寸，不用缩放。

### 搜索入口为什么换了底色（本次的实际起因）

原实现取 M3 搜索框自己的槽位 `surfaceContainerHigh`，理由写在注释里：
「观感和真的 `InputField` 收起态逐像素一致」。**这个理由在本项目不成立**，
而且原注释只对了前半句 —— 三样取值确实是 M3 自己的，但 M3 那个搜索框并不只靠取值：

- M3 的搜索框是**靠 `elevation = 6dp` 的 tonal elevation 才从页面底上抬起来的**
  （M3 会在 `surfaceContainer*` 上叠一层 `surfaceTint`）。本项目**零阴影**，这一档就塌了。
- 而 `surfaceContainerHigh` 经 `remapNeutrals` 被钉在 tone 97（深色 17）、彩度 6，
  页面底是 95（深色 6）—— **浅色下只差 2 档，等于和页面同色**。
- 同时整个中性族被钉死彩度，换「配色风格」它纹丝不动
  （同 `appGlass` 体色与 `SettingsValueBadge` 记过的那个坑）。

改成 `cardContainer`（= `surfaceBright`，**不在 `remapNeutrals` 的覆盖范围内**，
保留 MaterialKolor 带色相的原值）+ 1dp `outlineVariant` 描边 ——
与 `IconButtonSurface`、底栏胶囊、筛选胶囊逐字一致，包括玻璃开着时那两档的撤让
（走 `glassSolidColor` / `glassSolidBorder` 包一层）。

## 别踩回去

- ⚠️ **M3 组件的默认容器色不能直接抄。** `surfaceContainerHigh` / `surfaceContainerHighest`
  在 M3 里是给「带 elevation 的面」用的；本项目零阴影 → 它们**既不抬升也不跟配色**。
  浮起面 / 控件底一律 `cardContainer` + `outlineVariant`。
- ⚠️ **显示级别的三档名称只有一份**（`ui/common/WorkSafe.kt` 的 `WorkMode.label`）。
  设置页原来有一份私有的 `WorkMode.summary()`，本次一并收掉 —— 两处各写一遍，
  改一处必然漏另一处。
- ⚠️ 图标的 `contentDescription` **不是可省的装饰**：这枚键没有文字，它是唯一的可读名，
  而且必须说清「现在是哪档、点了到哪档」。
- ⚠️ 同排两件在**玻璃开关的两种状态下都要逐字一致**。两者都过 `glassSolidColor` /
  `glassSolidBorder`，改一边时别只改一边。
- 已知同类残留：`ReaderChrome.kt` 里阅读器那两条浮动栏的体色仍是 `surfaceContainerHigh`。
  它压在纯黑阅读背景上，中性可能是想要的，本次没动 —— 要统一得单独判断。

## 验收清单

**通过的样子**

- 首页搜索条右边有一枚圆形键，与搜索条**等高、同底、同描边**
- 连点三次回到原档（正常 → 马赛克 → 不出图 → 正常）
- 切档后封面立刻变；进设置页看「显示级别」，当前值与图标一致
- 在设置页换一个**配色风格** → 搜索条底色与那圈描边跟着变
- 打开液态玻璃 → 两件都变玻璃面，浅色下描边同时撤掉，仍是一对
- 浅色主题下搜索条与页面底分得开；深色下比页面底亮一整档

**失败的样子**

- 搜索条与右边那枚键底色或描边不一致 → 有一边没走 `glassSolid*` 包一层，
  或者底色又落回了 `surfaceContainerHigh`
- 换配色风格搜索条纹丝不动 / 浅色下看不出边界 → 同上，底色落在被 `remapNeutrals`
  钉死的中性槽位上了
- 点了图标但封面不变 → 写回没走 `container.settings.setWorkMode`
  （`AppNavHost` 那条实时订阅收不到）
- 图标显示与设置页的当前值对不上 → 三档名称在 `WorkMode.label` 之外又出现了一份
- 搜索条与右边那枚键不等高 → 有一边没取 `Sizes.ToolbarHeight`
