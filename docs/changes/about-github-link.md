# 设置页「关于」加 GitHub 仓库入口

> **后续修订（2026-09-22，未另开文档）：**
>
> - 仓库改名 + 常量搬家：`GITHUB_URL`（`SettingsScreen.kt` 里的私有字面量）
>   → **`REPO_URL` / `REPO_SLUG`（`data/repo/UpdateRepo.kt`）**。仓库也从
>   `ldm0715/wnacgReader` 变成 **`ldm0715/nekotoon`**。
>   ⚠️ 本文下面那句「这个值没有第二个来源」**已经作废** —— 检查更新那条链路
>   （[update-check](update-check.md)）同源引用它。
> - 「关于」组从**一张卡一行**变成**两张卡两行**：新增「自动检查更新」开关
>   （`SettingsCardPosition.FIRST`），GitHub 仓库那行变 `LAST`。
>   组内 position 改错一处，该组的 2dp 缝隙与 28/4dp 内外圆角会一起崩。
> - 组件名以**现在的代码为准**：`SettingsNavRow` 不存在（是 `SettingsRow`），
>   `SettingsRow` 也没有 `showDivider` 参数（分割线早已全项目删除）。
>
> **后续修订（2026-09-23，未另开文档）：**
>
> - 「自动检查更新」的副标题从「启动时查一次，有新版本才提示」改成
>   **「启动时检查是否有新版本」**（同批把「下载进度通知」的副标题一起压短，
>   见 [download-progress-notification](download-progress-notification.md)）。

## 背景

设置页「关于」那一组原来只有**版本**一行（还是灰的、不可点），整个 App 没有任何
出口告诉用户「这东西的源码在哪」。加上仓库入口，点一下跳外部浏览器。

## 改了什么

- 常量在 **`data/repo/UpdateRepo.kt`**：

  ```kotlin
  const val REPO_SLUG = "ldm0715/nekotoon"
  const val REPO_URL = "https://github.com/$REPO_SLUG"
  ```

  **全 App 唯一一份** —— 检查更新那条链路（`RELEASE_API`）也从它拼出来。改仓库只改这里。

- 「关于」组里一行 `SettingsRow(title = "GitHub 仓库", icon = Icons.Outlined.Code)`，
  `onClick` 走 `LocalUriHandler.current.openUri(REPO_URL)`。
- 图标取 `Icons.Outlined.Code`（`material-icons-extended`，项目已依赖）而不是
  `OpenInNew`：行尾本来就有一个右尖括号（`RowChevron`），再来一个"往外跳"的箭头是重复。

## 为什么要接住异常

```kotlin
onClick = { runCatching { uriHandler.openUri(REPO_URL) } }
```

`AndroidUriHandler.openUri` 的实现是**直接 `context.startActivity(Intent(ACTION_VIEW, uri))`、
不先 `resolveActivity`** —— 设备上一个能处理 `https` 的应用都没有时抛
`ActivityNotFoundException`。不接就是**点一下崩一次**。

⚠️ 也因此**不需要给 `AndroidManifest` 加 `<queries>`**：包可见性限制影响的是
「查得到谁」，不影响 `startActivity` 本身。（反过来，哪天改成先 `resolveActivity` 再跳，
就必须补 `<queries>`，否则在 Android 11+ 上永远查不到浏览器。）

失败时静默吞掉是**有意的**：设置页没有 snackbar 宿主，为这个弹层或 Toast 不值 ——
点了没反应，用户会再点一次或者放弃，没有更坏的结果。

## 行尾为什么不显示地址

`SettingsRow` 的取值那一格宽度上限 120dp（`Sizes.SettingsValueMaxWidth`）且**末尾省略**，
放整条 URL 会被截成 `https://github.com/ldm0715/nekot…` —— 截掉的恰好是唯一能认人的仓库名。
曾经用 `GITHUB_REPO` 截出 `owner/repo` 绕开这一点，后来干脆整格去掉：
说明文字写「访问 GitHub 代码仓库」已经说清了这一行是干什么的，再挂一串库名只是噪声。

## 刻意的取舍

**没有做「开源许可 / 第三方依赖」那些常规 About 页内容。** 这个 App 只是内部用的
阅读器，「关于」的诉求就是"源码在哪"这一件事，加一整页反而把入口藏起来。
真要做，位置是 `SettingsSection` 加一个枚举 + 二级页，不是往这一组里继续塞行。

## 别踩回去

- **`runCatching` 不能删。** 没有浏览器的设备上会崩。理由见上。
- **不要为了这一行给 `AndroidManifest` 加 `<queries>`。** 现在的写法不需要；
  加了不会坏，但会掩盖"其实不用加"这件事，下一个人会照抄。
- **行尾不要加回地址。** 会被省略号截掉仓库名。
- **不要再引一份仓库地址常量。** 从 `UpdateRepo.REPO_URL` 取，见上面那条修订。

## 验收清单

**通过的样子：**

1. 设置页拉到底，「关于」组里两行：**自动检查更新**（开关，默认开，副标题
   「启动时检查是否有新版本」）+ **GitHub 仓库**。两张卡各自圆角正常、中间那道 2dp 缝隙在。
2. 仓库那行是「GitHub 仓库 / 访问 GitHub 代码仓库」，**行尾没有地址**。
3. 点它 → 跳出应用，浏览器打开 `https://github.com/ldm0715/nekotoon`。
4. 从浏览器返回 App，还在设置页（不是被重建到首页）。

**失败的样子：**

- 点了没反应、Logcat 里有 `ActivityNotFoundException` → `runCatching` 被删了。
- 「关于」组两张卡贴在一起或圆角不对 → `SettingsCardPosition` 有一处还是 `SINGLE`。
- 行尾出现两个指向右边的图形 → 图标被换成了 `OpenInNew` 之类。
- 换仓库地址时只改了一处、检查更新还打旧仓库 → 常量被复制成了两份。
