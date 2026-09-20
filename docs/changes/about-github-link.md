# 设置页「关于」加 GitHub 仓库入口

## 背景

设置页「关于」那一组原来只有**版本**一行（还是灰的、不可点），整个 App 没有任何
出口告诉用户「这东西的源码在哪」。加上仓库入口，点一下跳外部浏览器。

## 改了什么

- `SettingsScreen.kt` 顶部一个私有常量：

  ```kotlin
  private const val GITHUB_URL = "https://github.com/ldm0715/wnacgReader"
  ```

  2026-09-20 起**没有 `GITHUB_REPO` 了**：说明文字改成「访问 GitHub 代码仓库」，
  行尾那格不再显示 `owner/repo`，见下。

- 「关于」组在「版本」下面加一行 `SettingsNavRow(title = "GitHub 仓库", icon = Icons.Outlined.Code)`，
  `onClick` 走 `LocalUriHandler.current.openUri(GITHUB_URL)`。
- 「版本」那行补 `showDivider = true`（组内非末行都要有分割线）。
- 图标取 `Icons.Outlined.Code`（`material-icons-extended`，项目已依赖）而不是
  `OpenInNew`：`SettingsNavRow` 行尾本来就有一个右尖括号，再来一个"往外跳"的箭头是重复。

## 为什么要接住异常

```kotlin
onClick = { runCatching { uriHandler.openUri(GITHUB_URL) } }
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
放整条 URL 会被截成 `https://github.com/ldm0715/wnacg…` —— 截掉的恰好是唯一能认人的仓库名。
曾经用 `GITHUB_REPO` 截出 `owner/repo` 绕开这一点，2026-09-20 干脆整格去掉：
说明文字写「访问 GitHub 代码仓库」已经说清了这一行是干什么的，再挂一串库名只是噪声。

## 为什么地址是硬编码的

`BuildConfig` 里没有仓库字段，`git remote` 也进不了运行期 —— **这个值没有第二个来源**，
改仓库时只有 `GITHUB_URL` 一处要动。

## 刻意的取舍

**没有做「开源许可 / 第三方依赖」那些常规 About 页内容。** 这个 App 只是内部用的
阅读器，「关于」的诉求就是"源码在哪"这一件事，加一整页反而把入口藏起来。
真要做，位置是 `SettingsSection` 加一个枚举 + 二级页，不是往这一组里继续塞行。

## 别踩回去

- **`runCatching` 不能删。** 没有浏览器的设备上会崩。理由见上。
- **不要为了这一行给 `AndroidManifest` 加 `<queries>`。** 现在的写法不需要；
  加了不会坏，但会掩盖"其实不用加"这件事，下一个人会照抄。
- **行尾不要加回地址。** 会被省略号截掉仓库名。

## 验收清单

**通过的样子：**

1. 设置页拉到底，「关于」组里两行：**版本**（灰、不可点、带分割线）+ **GitHub 仓库**。
2. 那一行是「GitHub 仓库 / 访问 GitHub 代码仓库」，**行尾没有地址**。
3. 点它 → 跳出应用，浏览器打开 `https://github.com/ldm0715/wnacgReader`。
3. 摘要显示 `ldm0715/wnacgReader`，**没有被省略号截断**。
4. 从浏览器返回 App，还在设置页（不是被重建到首页）。

**失败的样子：**

- 点了没反应、Logcat 里有 `ActivityNotFoundException` → `runCatching` 被删了。
- 摘要显示成 `https://github.com/ldm0715/wnacg…` → 摘要被改成了整条 URL。
- 「版本」和「GitHub 仓库」两行之间没有分割线 → 「版本」那行的 `showDivider` 被删了。
- 行尾出现两个指向右边的图形 → 图标被换成了 `OpenInNew` 之类。
