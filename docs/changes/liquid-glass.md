# 液态玻璃（移植自 AVBox）

主题页里一个**默认关**的开关：开着时底栏胶囊、二级页顶栏的图标键、浮动小胶囊、搜索入口、
筛选胶囊、标签、搜索历史、底部多选操作条、阅读器上下两条栏会画成液态玻璃
（背后内容模糊 + 折射，玻璃自带高光边与外/内阴影）。

规范（该怎么做、不许怎么做）在 `.claude/rules/ui-design.md` 的「液态玻璃」一节，
这里只记**为什么这么做**、以及踩过的坑。

## 底层

- 玻璃不是 `haze`、也不是 `Modifier.blur`，是 **`io.github.kyant0:backdrop`**：
  把玻璃**背后**的内容录进一个 `GraphicsLayer` → 在该节点的 layer 上挂 `RenderEffect`
  （模糊 + 饱和度 + AGSL 折射 shader）→ 再叠一层半透明体色、高光边、外/内阴影。
- **库 vendor 在 `libs/backdrop/`**，不走 Maven：上游 2.0.1 的 POM 依赖 `kotlin-stdlib 2.4.10`
  （Kotlin 2.4 编的），本项目 Kotlin 2.3.21 读不了它的 metadata；上游 2.0.0 虽是 2.3.21 编的，
  但缺这个 fork 的三处优化。fork 的四处偏离见 `libs/backdrop/build.gradle.kts` 头部。
- 依赖 `io.github.kyant0:shapes` 也**钉在 1.2.0**（1.2.1 同样是 2.4.10 编的）。

## 踩过的四个坑（都不是直觉能想到的）

1. **M3 的「可点击 `Surface`」会插一个 `minimumInteractiveComponentSize()`**，
   而那个节点量的是 `max(内容, 48dp)` **并把撑大后的尺寸报给上层**。玻璃挂在它的
   `modifier` 上（在它之外）就会量到 48dp，而它自己的底色（在它之内）量到真实的 32dp ——
   32dp 的图标键上画出**两个同心圆**。48dp 的面两边算出来一样，所以当时只有小件出问题。
   → 交互面一律用「不带 `onClick` 的 `Surface` + 自己挂手势」；`FilterChip` 绕不开，
   就关掉它内部的 MIS，而 48dp 的槽位由 **provider 之外**的 MIS 提供
   （写进 provider 里会一起失效，按钮会挤成一排）。

2. **空源层上跑 `vibrancy()` 会让源层凭空多出一圈绘制范围。**
   `vibrancy()` 先设一个 `renderEffect`，于是紧接着的 `blur()` 走
   `edgeTreatment != Clamp || renderEffect != null` 那一支，把 **`padding` 撑成模糊半径**；
   而 `padding` 决定源层被放大到「节点 + 2×padding」再整体画出来。玻璃壳（空源层）上
   那一圈就是可见的 —— 表现为面上多一圈**贴着内容的矩形线**。
   → 空源层**只跑 `blur()`**（另两条在这个档上没有意义）。

3. **但 `blur()` 不能一起省掉。** `DrawBackdropNode` 自己的 `update()` 只在**尺寸变化**时
   重跑 effects，所以「换配色后玻璃要重绘」靠的是 `updateEffects()` 每次生成的新
   `RenderEffect`。省掉它 → 玻璃要等下一次点击才变色。

4. **体色 / 染层的颜色必须在绘制期按快照状态读**（`rememberUpdatedState(...).value`）。
   库里四个节点只有 `DrawBackdropNode` 保留着 `shouldAutoInvalidate` 默认的 `true`，
   也就是只有它的**绘制期读状态**是 Compose 保证的失效路径。只把颜色捕获进闭包的话，
   换了配色没有任何东西保证那一层被重绘 —— 症状同样是「点一下才变色」。

另外：库的 `DrawBackdropElement.update()` 上游只调 `invalidateDrawCache()`（只重跑 effects，
不重绘），是本 fork 补的 `invalidateDraw()`（第 4 处偏离）。

## 刻意的取舍

- **边饰按短边等比缩放**，参照尺寸取 48dp（下载页浮起舱那几枚圆钮）。高光边 / 外阴影 /
  内阴影在 AVBox 里是绝对尺寸，套到 32dp 的图标键上会各自成环。
- **体色带一层 `surfaceTint`（= 强调色）**。玻璃是全 App 铺开面积最大的面，而中性族被
  `remapNeutrals` 钉在彩度 6 —— 不染这一层的话，换「配色风格」玻璃纹丝不动。
  用 `surfaceTint` 而不是 `secondaryContainer`：后者是底栏「选中 tab」指示器的颜色。
- **「选中 / 生效」不填色，改画一圈强调色的细边**。「填淡一点」在浅色主题下做不到
  （页面底 tone 95 / 彩度 6，半浓度强调色压到 45% 透明后与页面同色）。
- **底栏改成浮层**（不再占 `Scaffold` 的 `bottomBar` 槽）：玻璃只能模糊它**底下**的内容，
  而留在槽里时 pager 被顶在胶囊上方，底下什么都没有。代价是四个 tab 页要让出
  `Sizes.NavBarOverlap`(76dp)，走 `LocalBottomBarOverlap` 下发。
- **内容卡不做玻璃**（设置卡、作品卡、各类行）：一屏十几张各录一个离屏层是性能灾难。
  `ModalBottomSheet` / `AlertDialog` 也做不了 —— 它们各自是独立窗口，源层采不到页面内容。

## 还没做

- **调用点收敛**：现在有 11 处各自调 `appGlass`，每处还要自己写
  `glassSolidColor` / `glassSolidBorder` 这套「让位」。计划收成一个 `GlassSurface` 组件
  （只传形状 + 底色），阅读器那两条栏因为**故意不能用 `Surface`**（会被空 `pointerInput`
  吃掉手势）保留 `Modifier.appGlass` 这一档 —— 两个入口，而不是十一处。
- **真机性能数字**：开关开/关各滚三屏的 `JankMonitor` 对比还没取（一律用 release 包）。
- **搜索框与二级页顶栏的真模糊**：两者都要先把页头改成浮层、让内容从它底下滚过去。
  首页那条还额外要求分类/排行两页的 `ListToolbar` 也变成浮层 —— 超出参照实现的范围，
  暂时保持玻璃壳（有半透明底 + 边饰，没有模糊）。
