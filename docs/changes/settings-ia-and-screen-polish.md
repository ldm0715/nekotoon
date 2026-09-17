# 设置页二级菜单与逐页视觉重排

> 承 [`design-tokens-and-work-safe-guard`](design-tokens-and-work-safe-guard.md)（阶段一：token 层）。
> 这一轮是阶段二~四：设置页改二级菜单、详情页重排、内容预览九宫格、首页与底部导航收尾。

## 起因

阶段一把 token 统一了，但页面结构没动。评审的另外几条还欠着：
设置页五项全裸露在一串长滚动里、详情页三张同权重卡片堆叠、底部导航图标风格不统一。

---

## 一、设置页改成二级菜单 ★

**改之前**：五个设置项全部裸露在一页 —— 两组 chip + 三串长列表 + DoH 输入框，
一屏看不全有哪些设置，而且「当前选的是哪一条」要逐行扫才知道。

**改之后**：主页面只留入口行，**当前值写在行右侧**；具体选择进二级页。

```
设置
  外观
    配色                跟随系统  ›
    显示级别             马赛克   ›
  网络
    接口线路          已固定 1 条  ›
    图片线路              qy0.ru  ›
    DoH 端点              4 个    ›
  关于
    版本                 0.1.0
```

### ★ 二级页必须复用同一个 ViewModel 实例

`SettingsViewModel.init` 里会调 `lineManager.refresh()`，那是**探测全部线路**的真实网络请求。
每个二级页各建一个 ViewModel 的话，来回进出几次就会反复触发整轮探测。

用 `navController.getBackStackEntry(Routes.SETTINGS)` 拿主页已经建好的那一个
（`viewModel(settingsEntry, factory = ...)`）。**没有用嵌套导航图** —— 那要动底栏
tab 的路由结构，代价更大。

### ★ 分组行要装在卡片容器里

一度把设置项做成「无容器的悬浮行 + 细分割线」，结果文字飘在页面灰底上，
像没写完的 HTML 列表。Material 3 的设置列表是**成组的行放在一个容器里**
（系统设置自己也是：灰底 + 白色圆角卡 + 组标签在卡外）。

这跟评审说的「不要每一块都套卡片」不冲突 —— 那条针对的是**每一条线路各一张卡**，
一屏七八个同权重圆角块。现在是**一组行共用一张卡**，容器数量从「行数」降到「分组数」。

`SettingSection` / `SettingsCard` 提供这个容器；`SectionHeader` 的组标签用
`titleSmall` + 弱色（它上面还有页面标题，不该抢权重），内容区块（首页推荐流）
传 `Emphasis.STRONG`。

### ★ 深色 tertiary 那类坑的续集：`Tab` 的三个标签全变主色

`PrimaryTabRow` 的默认内容色 token 是 `PrimaryNavigationTabTokens.ActiveLabelTextColor`
→ **`ColorSchemeKeyTokens.Primary`**，而 `Tab` 的 `unselectedContentColor` 默认
**等于** `selectedContentColor`。两者叠加的结果是**三个标签全是主色**，
分不出选中的是哪个。

反编译 `material3:1.4.0` 核实后，在 `Tab` 上显式传
`selectedContentColor = primary` / `unselectedContentColor = onSurfaceVariant`。
首页和书架两处都要。

---

## 二、详情页

| 之前 | 现在 |
|---|---|
| **没有返回按钮**（只能靠系统手势） | 顶栏返回；**错误态/加载态也在** —— 原来加载失败时是全屏 `ErrorBox`，用户退不出去 |
| 收藏图标塞在右侧资料栏中间 | 顶栏右上角 |
| 三张同权重圆角卡片堆叠 | 卡片全去掉，首屏资料直接铺在页底上 |
| 标题 `titleMedium`(16sp) | `titleLarge`(22sp) + SemiBold，全页唯一的第一优先级 |
| 两个同尺寸、都填满宽度的按钮 | 主按钮只有一个；下载降为次级，右侧内联体积 |
| 元信息是「分类 · 页数 · 日期」一行 + 「作者：」一行 | **四项统一带标签**：类型 / 页数 / 作者 / 上传 |

元信息之前是**两种规矩混着用**（前三个点号拼接无标签，唯独作者有标签），
扫读时找不准。现在统一成「弱色标签 + 正常值」，封面右侧四行。缺项直接不出现 ——
`author` 和 `time` 都可能是空串，硬凑四行会显示一堆占位符。

> `time` 字段接口文档**没写明是上传还是更新时间**（样本值就是文档生成当天），
> 界面按站内通用语义标成「上传」。若确认是别的含义，改 `detailMeta()` 一个字符串。

---

## 三、内容预览九宫格 ★

详情页新增：`3×3`，前 8 格是作品开头的页图缩略图，**最后一格是「查看全部」**。
点单张缩略图 → 阅读器**直接落到那一页**；点「查看全部」→ 按进度继续读。

### 起始页只生效一次

路由从 `reader/{aid}` 扩成 `reader/{aid}?page={page}`（可选参数，默认 `-1` 哨兵）。
`ReaderViewModel` 用 `pendingStartPage` 消费一次就置空 ——
否则在阅读器里点「重新加载整本」会被弹回起始页，而不是停在当前位置。

### 流量：缩略图固定用低画质版

一百多 dp 的格子用原图是浪费：实测 `lq` 版约 136KB、原图约 572KB，
八张能省三兆多。打开详情页会自动拉 8 张预览（约 1.1MB）；
已下载的作品走本地文件，**零请求**。

### 工作场合模式

- **不出图**档：8 格显示「第 N 页」，**一个请求都不发**（文案和阅读器的 `ZoomablePage` 一致）
- **马赛克**档：走 `workSafeImageModel`，解码到 24px 再放大。⚠️ 原图字节仍会下载

### `ReaderPageImage`：页图降级链的抽取

页图的域名降级链（换域名逐个重试）原来只在阅读器的 `PageImage` 里，
预览缩略图需要同一套逻辑，所以抽成 `ui/common/ReaderPageImage.kt`，
`PageImage` 变成薄包装。

这样**全项目仍然只有两处 `AsyncImage`**（封面 `AlbumCover`、页图 `ReaderPageImage`），
`WorkSafeGuardTest` 的白名单里加了名字，注释写明「每次变长都该是一次经过思考的例外」。

### ⚠️ 预览九宫格不能用 `LazyVerticalGrid`

它嵌在详情页的 `verticalScroll(Column)` 里，`LazyVerticalGrid` 会拿到无限高约束直接崩
（`RecommendPane` 里记录过同一个坑）。格子固定最多 9 个，手搭 `Column` + `Row`。

---

## 四、首页与底部导航

| 项 | 变化 |
|---|---|
| 搜索框 | 固定 `48dp` 高（原来靠内边距撑，高度随系统字体浮动），圆角 10dp |
| 分类选择器 | 抽出共享的 `BarButton`（和搜索框是同一种东西，之前两份近似实现）；图标从 `Icons.Filled.List`（纯列表图形，和「选分类」无关，且与底栏「书架」撞图）换成 `Icons.Filled.Category` |
| 推荐流分组标题 | 走 `SectionHeader(emphasis = STRONG)` |
| 底部导航图标 | 未选中描边 / 选中填充成对；「书架」从 `Icons.Filled.List` 换成 `CollectionsBookmark` |
| 底部导航染色 | `tonalElevation = 0` —— 默认 3dp 会把 `surfaceTint`（= primary，蓝）叠成一层淡蓝染 |
| 底部导航选中态 | indicator 从默认的 `secondaryContainer` 换成**低饱和的 `surfaceContainerHighest`**，视觉重点留给图标和文字 |
| 封面占位 | 三态：加载中**明灭的图片图标** / 失败**破图图标** / 成功盖住。消除「一片灰方块」 |

> 评审建议把底栏压到 72dp —— **没做**。M3 的 `NavigationBar` 高度内部固定 80dp，
> 外部 `Modifier.height(72.dp)` 会裁切标签，且 80dp 是和 `windowInsets`（手势区）配套算出来的。
> 实际「太重」的来源是 indicator 太抢眼 + 图标风格不统一，这两条已经解决。

---

## 五、顺带修掉的 bug

**`SettingsStore.dohEndpoints` 在 DataStore 无该键时返回空列表**，不回落
`DohDns.DEFAULT_ENDPOINTS`。于是设置页显示「0 个」、输入框是空的 ——
**但运行时 `DohDns` 实际用的是四个默认端点**。界面和实际行为对不上。
旧界面同样有这问题，只是空的输入框不显眼，显示成「0 个」才暴露出来。

现在空列表不是合法状态（`setDohEndpoints` 会过滤空串并拒绝空列表），「空 = 默认」是安全的。

---

## 六、⚠️ 字体：一次判断错误的更正

阶段一的文档里写过「项目零 `fontFamily`，走 M3 默认 → 不存在衬线」，
**这个结论是错的，已更正**。

真实情况：**这台 OnePlus 的系统字体被设成了衬线中文字体**，
连系统设置 App 自己都是衬线。App 里请求 `sans-serif` 被 OEM 的字体配置覆盖掉了。

一度钉过 `FontFamily.SansSerif` 想强行拉回无衬线，**那是错的，已经去掉**：

1. **钉不住。** OEM 字体配置优先级更高，写这一行给的是虚假的安全感
2. **不该钉。** 系统字体是用户在系统设置里主动选的，App 没有理由覆盖

真要在任何设备上强制无衬线，唯一的办法是**把字体文件打包进 APK**
（Noto Sans SC 完整版约 10MB，按常用字做子集约 3MB）。
现在的决定是不付这个体积。**保留字距归零**（那是独立的一条，M3 的正字距对中文是负担）。

---

## 七、验证

- `./gradlew assembleDebug` 通过
- `./gradlew testDebugUnitTest` 通过（**48** 个单测）
- 真机确认：设置二级菜单进出、线路固定/测速、DoH 保存、详情页返回/收藏/下载、
  预览缩略图跳页、底栏三 tab 切换与状态保持

⚠️ 联调时接口返回过 `code=429`（限速）—— 反复装包 + 重启打了太多请求，
等一会儿重试即可，不是代码问题。

---

## 八、别踩回去

阶段一文档末尾那七条仍然有效，另加：

8. 设置二级页**必须**用 `getBackStackEntry(SETTINGS)` 复用 ViewModel，不要每页新建
9. **设置页里的「行」一律要装在 `SettingsCard` 里** —— 主页面、接口/图片线路、DoH、
   配色、显示级别，全都算。裸行铺在页面灰底上就是一堆悬空文字，不是 Material 列表。
   （配色和显示级别两页第一版就漏了容器，被指出来了）
10. `Tab` 必须显式传 `selectedContentColor` / `unselectedContentColor`，否则三个标签同色
11. 预览九宫格不能嵌 `LazyVerticalGrid`（无限高约束崩）
12. 新增页图展示位要复用 `ReaderPageImage`，不要新写 `AsyncImage`
13. 「加载中 / 空 / 错误」三态要包 `PullableState` 才能下拉刷新 ——
    `PullToRefreshBox` 靠 nested scroll 收手势，静态 `Box` 拉不动
