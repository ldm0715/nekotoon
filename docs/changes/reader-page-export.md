# 阅读器：长按页图保存单张原图到系统相册

## 做了什么

读到某一页想留下来，此前只有两条路：整本下载（落进应用私有目录，**相册里根本看不见**），
或者截屏（带状态栏、被缩放）。本次加：**长按页图 → 弹一行动作 → 把这一页的「原图」写进系统相册**。

三个取舍（用户选定）：

1. **Android 8/9（API 26–28）也要能用** —— 为此加了 `WRITE_EXTERNAL_STORAGE`（`maxSdkVersion="28"`），
   这是项目**第一个**需要运行时弹框的权限。
2. **长按弹菜单再保存**（不是直接保存，也不是确认对话框）。
3. **工作场合模式（马赛克 / 不出图）下禁掉并提示**。

⚠️ 与本项目既有的「把页图挡在相册之外」不冲突：`.nomedia`（`TreeStore.kt:257`）与
「别选相册目录」（`DownloadLocationScreen.kt:204`）挡的是**批量页图被动被系统扫进去**，
这里是用户**单张主动导出**。`phase-6-downloads-offline.md:21` 早留了口子：
「日后要『导出到…』再单独加」。

---

## 一、手势：长按加在既有的 `detectTapGestures` 上

`ZoomablePage.kt` 那个 `detectTapGestures` 已经占着点击层，直接给它加 `onLongPress` ——
**不引入 `combinedClickable`、不新挂可点击层**（`frontend.md` §五 条 4：内层 `clickable` 会先吃掉事件）。

### ⚠️ 它不给单击加任何延迟（已核源码）

`TapGestureDetector.kt:140-157`：`onLongPress != null` 时走 `waitForLongPress()`，它是**事件驱动**的 ——
手指一抬就返回 `LongPressResult.Released`（`:405-446`，`withTimeout(longPressTimeoutMillis)`
只是「手指一直不抬」的兜底上界）。

⚠️ 现场那条 KDoc 写着「注册 `onDoubleTap` 之后单击要等 ~300ms」——**那一条的成因只有 `onDoubleTap`**
（`awaitSecondDown`，`:246-257`）。别把它读成「再加一个回调又会变慢」。

另外两条既有行为照旧：长按成功后 `consumeUntilUp()` 且 `return`（`:146-151`）→ 不会顺手翻页；
长按会被「有人消费了 MOVE」取消（`:424-431`）→ 拖动调亮度、放大后拖图都不会误弹。

### ⚠️ 闭包过期：必须走 `rememberUpdatedState`

`detectTapGestures` 包在 `.pointerInput(zoomEnabled)` 里，key 只有 `zoomEnabled` —— 节点**不会**
因为换了页就重启。而 `VerticalReader` 的列表项按 `key = page.index` + `contentType` **复用**：
长按闭包若捕获 `page` / 下标，会**存下错误的那一页**（长按第 8 页存第 1 页）。

### 参数形状：往外传的是「页内横向比例」

`ZoomableBox(onLongPress: ((Float) -> Unit)?)`，`Float = position.x / size.width`。

为什么不是 `Offset`：**双页模式一屏两张图**，必须知道按的是哪半张；而这一层的本地坐标要换算到
整页宽度才可用。比例天然免坐标，也免得调用方再去量宽度（`BoxWithConstraints` 在这个位置是禁用的）。

四个调用点各自解析：纵向 / 单页 / 浮层都忽略比例直接用页下标；`DoubleReader` 按
`fraction < 0.5f` 取**屏幕左**那半张（`rtl` 时左右对调，与 `ZoomableSpread` 渲染时的取法同源）。

---

## 二、菜单形态：沿用阅读器已有的「长按弹层」

阅读器里已有的长按（长按顶栏收藏键）弹的就是 `FavoriteGroupPickerSheet`（`ModalBottomSheet`），
这里同一形态：`ui/reader/PageActionSheet.kt` —— 标题「第 N 页」+ 一行「保存原图到相册」。

- 标题行的页码是必须的：**双页模式一屏两张**，用户得知道弹的是哪半张。
- `scrimColor = Color.Transparent`，同 `ReaderSettingsSheet`。
- ⚠️ **先关面板再落库**：`ModalBottomSheet` 是独立 window，会盖住提示条
  （`action-notice-feedback.md` 那条）。

---

## 三、字节从哪来：三条源，按代价从低到高

| 顺序 | 源 | 代价 |
|---|---|---|
| ① | `page.localModel` → `DownloadStore.copyPageTo` | 零网络，一个方法同时盖住私有目录 `File` 与 SAF `Uri` |
| ② | Coil 磁盘缓存 → `imageLoader.diskCache.openSnapshot(ImageHostMapper.cacheKey(page.url))` | 用户长按的那张图正在屏幕上，几乎必然命中 |
| ③ | `downloadClient` 发一次 GET | 兜底 |

⚠️ **一律取 `page.url`（原图），不用 `urlFor(highSpeed)`** —— 高速模式下后者是 `lq` 低画质版，
而「保存这一页」的意图是把这张图留下来。

⚠️ **不复用 `DownloadRepo.tryDownload`**：它是 `private`，且写进 `{root}/{aid}/page_%05d.img`
会污染下载目录的 `scan`（那本会被算成多了一页）。

⚠️ 用 `downloadClient` 而**不是** `imageClient`：后者只有 4 个 permit，取一张图会把阅读器自己饿死。

---

## 四、写相册

| 版本 | 做法 | 权限 |
|---|---|---|
| **API 29+** | `MediaStore` insert：`RELATIVE_PATH=Pictures/NekoToon`、`IS_PENDING=1` → 写流 → `IS_PENDING=0` | **不需要** |
| **API 26–28** | 写公共 `Pictures/NekoToon/` + `MediaScannerConnection.scanFile` | `WRITE_EXTERNAL_STORAGE` |

⚠️ **两条分支失败都必须清半成品**（29+ 删那条 pending 记录、26–28 删文件），
否则相册里留一张打不开的碎图。

### 扩展名与文件名（两个纯函数，有单测）

- **按 magic bytes 判格式**，认不出兜底 JPEG。⚠️ **不能靠 URL 的扩展名** —— 站点的图片路径
  （`/data/t/3370/28/17666028909263.gif` 这类）常常没有扩展名或带 `.w1280` 尺寸后缀；
  扩展名猜错，相册里那张图**打不开**。
- `galleryFileName(title, aid, pageNumber, ext)` → `{标题}_{页码:03d}.{ext}`，标题先洗过
  （非法字符 → `_`、截断 40 字），洗空了回落 `NekoToon_{aid}`。

⚠️ **洗字符的顺序不能反**：`先折空白 → 再洗非法字符`。反过来的话书名里的换行会先变成 `_`
（`黑白的 \n\n 本子` → `黑白的 __ 本子`）。**这条是单测第一次跑就抓到的**（写反了）。

---

## 五、权限：项目第一个运行时申请

```xml
<uses-permission android:name="android.permission.WRITE_EXTERNAL_STORAGE"
    android:maxSdkVersion="28" />
```

⚠️ **`maxSdkVersion="28"` 不能省**：Android 10 起写相册走 `MediaStore` 不需要任何权限，
不设上限的话这条会跟着 Auto Backup 出现在新机的权限列表里，白让用户看见一条用不上的权限。
加了上限之后**系统会在 29+ 上主动把它藏起来** —— 这是设计如此，别当成「权限没声明成功」。

行为（用户选定「跟系统走」）：

- **授予之后只有那一次**：`checkSelfPermission` 之后一直是 `GRANTED`，永不再弹。
- **拒绝之后在 API 26–28 上会再弹**，直到用户勾「不再询问」。这是 Android 通行行为，
  误点还能补救；**刻意不加**「问过一次就不再问」的持久化标记（那会让误拒的用户只能去系统设置里找）。
- **API 29+ 压根不申请**，代码里那次 `launch` 也不会被调到。

## 六、★ 工作场合门禁：拦不住的地方只有这里能拦

屏幕上糊着马赛克、甚至根本没发图片请求时，`ReaderPage` 里存的**仍然是原图 URL** ——
马赛克只是喂给 Coil 之前降采样，没改变数据本身。所以导出是工作场合模式的一个**绕过点**。

⚠️ **`WorkSafeGuardTest` 拦不住它**：那个测试扫的是 `AsyncImage` / `maskedTitle` /
`freeTextSuppressed` / `diskCacheKey` 四条约定，而导出走 `page.url` / `localModel`，一条都碰不到 ——
**没有任何既有测试会因为这个绕过点变红**。

所以门禁写成「模式是导出函数的**必填参数**」：`GalleryRepo.save(page, title, aid, mode)`，
入口处 `canExportToGallery(mode) = mode == WorkMode.OFF`。形态与
`ShareItems.shareItems(title, aid, mode)` 一致 —— 「将要落盘出去的东西」在产出的那一点判。
单测把三个档位都钉住了。

---

## 七、提示与作用域

- 保存在 **`appScope`** 上：用户可能点完「保存」立刻返回上一页。
- 结果走 `ReaderViewModel` 上一个**局部** `SharedFlow<PageExport>` 回到 `ReaderScreen`，
  由它调 `LocalNotifier`。⚠️ **不新增第二个全局 notice 通道** ——
  `SettingsViewModel.notice` 的 KDoc 明写「全 App 只开一份」。

## 八、★ 提示条的位置：`LocalBottomBarOverlap` 在阅读器里是 104dp

**这是真机报出来的问题**：提示条（`NoticeLayer`）在 `AppNav` 的根 `Box` 里，
它让位用的是 `LocalBottomBarOverlap` —— 那个值原本按「tab 层 76dp / 其余 0」下发，
于是阅读器里的「已保存到相册」**正好落在进度条上**。

阅读器底部压的是**两条**浮起面（信息行 + 底栏），不是一条，所以新增
`Sizes.ReaderChromeOverlap = 104dp`（信息行 36 + 行距 8 + 底栏 60），
`AppNav.kt` 的下发改成三分支。⚠️ **改信息行或底栏的高度时要跟着改这个常量** ——
漏改的表现就是提示条压住进度条。

---

## 涉及文件

| 文件 | 改动 |
|---|---|
| `data/repo/GalleryRepo.kt` | **新增**：三条字节源 + 两分支写相册 + 三个纯函数（文件名 / 格式嗅探 / 门禁） |
| `ui/reader/PageActionSheet.kt` | **新增**：长按弹出的动作面板 |
| `di/AppContainer.kt` | 新增 `galleryRepo` |
| `ui/reader/ReaderViewModel.kt` | 注入 `galleryRepo`；`savePageToGallery(index)` 走 `appScope`；`export` 事件流 |
| `ui/reader/ZoomablePage.kt` | 三个组件加 `onLongPress`（`(Float) -> Unit`）；`rememberUpdatedState` |
| `ui/reader/ReaderScreen.kt` | 手势接线（3 个 reader + 浮层）、面板状态、权限申请、提示转发 |
| `ui/theme/Sizes.kt` | 新增 `ReaderChromeOverlap` |
| `ui/nav/AppNav.kt` | `LocalBottomBarOverlap` 改成三分支下发 |
| `app/src/main/AndroidManifest.xml` | 加 `WRITE_EXTERNAL_STORAGE`（`maxSdkVersion="28"`） |
| `app/src/test/.../GalleryRepoTest.kt` | **新增** |

## 新增单测

`GalleryRepoTest`：门禁三档、文件名（非法字符 / 折叠空白 / 截断 / 回落 / 尾巴上的点）、
magic bytes 四种格式与兜底、短数组不越界。

## 没做的事

- **批量导出 / 一键保存整本**：那是「导出到…」的另一件事。
- **分享到别的应用**：`ShareItems` 那套分享的是作品链接，与保存单图是两件事。
- **另存到用户自选目录（SAF）**：那是「另存为」，不是「保存到相册」。

## 别踩回去

- ⛔ **别把长按改成新挂一层 `combinedClickable`** —— 会先吃掉点击区的事件，翻页会坏。
- ⛔ **别去掉 `rememberUpdatedState`** —— 列表项复用时会存错页。
- ⛔ **别用 `urlFor(highSpeed)` 取字节** —— 高速模式下存下来的是 lq 版。
- ⛔ **别把工作场合门禁挪到调用点** —— 挪出去就变成「可以忘」的约定；留在唯一入口上它是必填参数。
- ⛔ **别给提示条去掉阅读器那一档 `LocalBottomBarOverlap`** —— 它会立刻压回进度条上。
- ⛔ **别把 `maxSdkVersion="28"` 删掉** —— 那会让 Android 10+ 的新机凭空多一条用不上的权限。

## 验收清单

| # | 通过的样子 | 失败的样子 |
|---|---|---|
| E1 | 三种模式长按 → 面板出现且页码**正确** | 页码不对（多半是闭包过期）/ 不弹 |
| E2 | **单击照旧翻页**，长按不会顺手翻页 | 点一下也弹面板 / 长按后翻了一页 |
| E3 | **双页**：长按左半存左页、右半存右页；切「从右往左」后左右对调 | 两半存同一页 / RTL 下反了 |
| E4 | **纵向模式左侧 1/4 内**长按弹的是面板（不是调亮度）；拖动时不会误弹 | 弹出的是亮度 / 一拖就弹 |
| E5 | 相册里图**完整、能打开**，文件名是「标题_007.jpg」，落在 `Pictures/NekoToon/` | 图打不开（扩展名猜错）/ 名字是乱码 |
| E6 | **高速模式**下长按存下来的是**原图**（不是 lq） | 存下来的是低画质版 |
| E7 | **已下载的书**长按保存 → `ReqCount` 零增长 | 又发了一次图片请求 |
| E8 | **工作场合模式**长按 → 提示不可保存，相册里没有新文件 | 悄悄存出了完整原图 |
| E9 | 提示条「已保存到相册」出现在**进度条上方**，不压住它 | 提示条盖住进度条（= `ReaderChromeOverlap` 丢了） |
| E10 | 长按面板弹出后去系统相册看，**面板已经关掉**（提示条看得见） | 提示条被面板盖住 |
| E11 | 长按 → 立刻返回退出阅读器 → 图仍然保存成功 | 保存被取消 |
| E12 | **API 26–28**：首次保存弹权限框；拒绝有提示；授予能存 | 不弹 / 拒绝后静默失败 |
| E13 | **API 29+**：全程不弹权限；应用详情里**看不到**存储权限 | 多出一条用不上的权限 |
| E14 | 放大状态下长按也能保存该页 | 放大后长按无反应 |
| E15 | 点屏幕中间收 / 放控制栏仍然**跟手**（长按不引入点击延迟） | 点一下要等 300ms 以上才有反应 |
| E16 | `./gradlew assembleDebug` + `testDebugUnitTest` 全绿 | —— |
