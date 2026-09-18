# 详情页把「简介」提到标签上方

详情页滚动的顺序从

```
封面 + 标题 / 元信息  →  开始阅读  →  下载块  →  标签  →  内容预览  →  简介
```

改成

```
封面 + 标题 / 元信息  →  开始阅读  →  下载块  →  简介  →  标签  →  内容预览
```

简介从最底部挪到标签上方，并加上「简介」小标题。

## 为什么做

**预览压在简介上不合理。** 内容预览是**增值信息** —— `DetailViewModel` 只取
`PREVIEW_COUNT = 8` 张，`PreviewGrid` 还自带「查看全部」入口，取不到时整块消失
（`DetailScreen` 里那段注释写得很清楚：「它是增值信息，不该在详情页上留个错误块」）。
而简介是作品本身的一段正文，要看就得先划过一整个九宫格 —— 层级反了。

**顺带修掉一块没遮的自由文本。** `desc` 里常常就是标题原文，而标题已经走
`maskedTitle()` 遮成「作品 #id」了。只遮标题不遮简介，等于
`WorkSafe.kt` 那段 KDoc 说的「只糊图不糊标题等于没做」在旁边的正文里重演一遍。

## 字段叫什么

**`desc` 是「簡介 / 简介」，不是「介绍」。** 依据是官方 APK 的中文资源
（`office/work/strings.json`），里面成对出现：

```
"簡介" / "简介"        ← 标签
"暫無簡介" / "暂无简介"  ← 空值占位
```

所以小标题按官方的叫法写「简介」，和已有的「标签」「内容预览」两个
`titleMedium` 小标题同一套规矩。

## 做了什么

| 位置 | 改动 |
|---|---|
| `ui/detail/DetailScreen.kt` | 删掉原来排在末尾的裸 `Text(detail.desc)`；在 `DownloadBlock` 与标签块之间插入「简介」块 |
| `ui/common/WorkSafe.kt` | 新增 `freeTextSuppressed(mode)`，与 `imagesSuppressed` 同一形状 |
| `ui/WorkSafeGuardTest.kt` | 新增规则三「渲染作品简介的地方必须同时调 `freeTextSuppressed`」；`albumTitleReceivers` 改名 `workReceivers`（两条规则共用） |

## 几个刻意的决定

### 空值整块隐藏，不做「暂无简介」占位

官方是**位置固定 + 没值写「暂无简介」**。我们不跟，理由是
**空值很常见**：`docs/api.md:633` 那份实测样本（`aid=385414`）就是 `"desc": ""`，
`tags` 也是空的。给一块只写「暂无简介」的死块，不如让它消失。

这也和同一个文件里 `detailMeta()` 的既有原则一致 —— 「缺项直接不出现 …
硬凑成固定四行会显示一堆「——」」。官方有固定槽位是因为它的页面是既定版式，
我们这里是 Compose 的滚动列表，段块本来就可以整体不存在。

### 隐蔽模式下整块收起，而不是遮成占位符

不走 `maskedTitle` 那条「换成 作品 #id」的路子：标题遮完还留下一个**可用**的信息
（知道是哪一本），简介遮完就只剩一句废话，不如整块收起。

实现放在 `WorkSafe.kt` 而不是内联在 `DetailScreen`：那个文件是「每种模式各意味着什么」
的唯一落点，以后还有别的自由文本字段（作者名等）时有地方可循。

### 顺手把 `padding(bottom = Spacing.lg)` 去掉了

原来那段 `Text` 带着 `Modifier.padding(bottom = Spacing.lg)` —— 它是**最后一项**，
那点底部留白是给滚动末尾的。挪到中间后外层 `Column` 的
`verticalArrangement = Arrangement.spacedBy(Spacing.lg)` 已经提供段间距，
留着就是双倍空隙。

### 本次**不动** `detail.author`

元信息行里作者照常显示。它是另一个决定（要不要一起遮、遮成什么），
不夹带在这次改动里。

## 顺带加了一条防绕过规则

`WorkSafeGuardTest` 原本只有「图片」「标题」「缓存 key」三条规则，自由文本没人守。
新增规则三扫「含 `Text(` 且匹配 `\b(album|detail|item|entry|work)\.desc\b`」的文件，
要求同时出现 `freeTextSuppressed(`。

**这条规则是有候选点的、不是安慰剂**：改完当前只有 `DetailScreen.kt` 命中，
而它自带 `freeTextSuppressed(` 所以为绿。以后谁在别处直接渲染简介，这条会红。

## 测试

`./gradlew :app:testDebugUnitTest` 通过，`WorkSafeGuardTest` 5 条全绿
（含新增的那一条）。

界面位置与隐蔽模式的表现验不出来，走
[`checklists/detail-desc-section.md`](../checklists/detail-desc-section.md)。
