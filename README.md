<p align="center">
  <img src="docs/images/logo_dark_256.png" alt="NekoToon" width="112">
</p>

<!--
应用名用 h3 而不是 h1：GitHub 给正文里的 h1/h2 都加了通栏下划线，那条线会把标题和
紧跟着它的定位语切开，看着像章节分隔线。h3 没有下划线，整块才是完整的一个页眉。
-->
<h3 align="center">NekoToon</h3>

<p align="center"><b>Kotlin + Jetpack Compose</b> 重写的第三方客户端<br>无广告 · 无追踪 · 无账号</p>

<p align="center">
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-2.3.21-7F52FF?logo=kotlin&amp;logoColor=white">
  <img alt="JDK" src="https://img.shields.io/badge/JDK-17-007396?logo=openjdk&amp;logoColor=white">
  <img alt="Platform" src="https://img.shields.io/badge/platform-Android-3DDC84?logo=android&amp;logoColor=white">
  <img alt="compileSdk" src="https://img.shields.io/badge/compileSdk-37-informational">
  <img alt="minSdk" src="https://img.shields.io/badge/minSdk-26-orange">
  <img alt="UI" src="https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4?logo=jetpackcompose&amp;logoColor=white">
  <img alt="License" src="https://img.shields.io/badge/license-GPL--3.0--or--later-blue">
</p>

---

一个第三方客户端，全部功能基于站点**自有接口**实现，不需要 HTML 解析、不需要登录、不需要 WebView。

> ⚠️ **非官方项目**，与站点官方无任何关系。免责声明见文末。

---

## 特性

**浏览与检索**

- 首页、分类、排行、搜索（带联想词与搜索历史）
- 详情页：内容预览九宫格（默认收起，收起时**一个图片请求都不发**）、热门推荐（横向滑动，按当前分类随机抽）、标签点击直接跳搜索
- 网格 / 列表两种呈现方式，可随时切换

**阅读器**

- 三种阅读模式：**上下滚动 / 单页 / 双页**，共享同一个阅读位置
- 双指缩放、双击缩放、放大后自由拖动
- 点击分区翻页（左 / 中 / 右），中心点击切换控制层
- 进度条拖动跳页，页码实时跟手
- 前后各 2 页图片预热，翻页不闪白

**本地**

- 书架：收藏、自定义分组、阅读进度自动恢复
- 整本下载与离线阅读（支持断点续传，跨进程用 `WorkManager`）
- 存储占用查看与缓存上限设置

**网络**

- **内置 DoH**（DNS over HTTPS）：图片域名被 DNS 污染，不换域名无法访问
- 线路管理：接口线路与图片域名可切换、可测速（串行探测 + 冷却，避免触发服务端限流）
- 自动重试与退避，`verify` 签名过期自动续跑

**隐私**

- **零分析、零遥测、零账号**，不收集任何数据
- 应用锁：PIN / 手势 / 生物识别，支持离开一段时间后自动重新验证
- 可选的启动代理检测门禁

---

## 截图

<!--
四张图放在 docs/images/ 下。2x2 而不是一行三张：手机截图是竖图，一行三张每张只有
280px 宽，界面上的字全糊了；2x2 每张能给到 260px 宽又不会把页面撑成一条长龙。

⚠️ 换图时先看一眼有没有漏内容：封面必须走「马赛克」或「不出图」档截，
详情页的标签区会露出真实标签，状态栏别带运营商与通知。
-->
|  |  |
|---|---|
| **首页**<br><img src="docs/images/home.png" width="260"> | **详情页**<br><img src="docs/images/detail.png" width="260"> |
| **阅读器**<br><img src="docs/images/reader.png" width="260"> | **设置页**<br><img src="docs/images/settings.png" width="260"> |

---

## 安装

从 [Releases](https://github.com/ldm0715/nekotoon/releases/latest) 下载 `nekotoon-<版本号>.apk` 后直接安装。

| | |
|---|---|
| 系统要求 | **Android 8.0**（API 26）及以上 |
| 覆盖升级 | 签名一致可**直接覆盖安装**，本地数据保留 |
| 完整性校验 | 每个 Release 说明里都附了 APK 的 SHA-256（`sha256sum` / `certutil -hashfile` 都可算） |

> ⚠️ **卸载重装会清掉收藏、分组与阅读进度**，重装前先在设置里做一次备份。
> 安装时系统若拦截，需在「安装未知应用」里放行你用的浏览器或文件管理器。

---

## 技术栈

| 用途 | 选型 |
|---|---|
| 语言 / UI | Kotlin · Jetpack Compose · Material 3（Expressive） |
| 配色 | MaterialKolor（种子色派生，含系统动态取色） |
| 网络 | OkHttp · Retrofit · kotlinx.serialization |
| 图片 | Coil 3（复用同一条带 DoH 的 `OkHttpClient`） |
| 本地存储 | Room · DataStore |
| 导航 | Navigation Compose |
| 后台任务 | WorkManager |
| 应用锁 | androidx.biometric |
| 视觉特效 | 本地 fork 的 `backdrop` —— 液态玻璃，默认关 |
| 依赖注入 | 手写 `AppContainer`，不用 Hilt |
| 测试 | JUnit 4 · MockWebServer |

具体版本号见下面的[构建](#构建)一节 

---

## 构建

| 工具 | 版本 |
|---|---|
| JDK | **17+**（开发环境实测 Oracle JDK 21.0.7；编译目标是 Java 17 字节码） |
| Gradle | **9.7.1**（走 wrapper） |
| Android Gradle Plugin | **9.3.2** |
| Kotlin / KSP | **2.3.21** / **2.3.12** |
| Compose BOM | **2026.09.00**（foundation 1.12.1） |
| Material 3 | **1.5.0-alpha28**（显式覆盖 BOM，见下） |
| compileSdk / targetSdk / minSdk | **37** / **36** / **26** |
| build-tools | **36.0.0** |

```bash
./gradlew assembleDebug        # 编 debug 包
./gradlew installDebug         # 装到设备（release 同理）
./gradlew testDebugUnitTest    # 跑 JVM 单元测试
```

> ⚠️ 版本互相咬合，别随手升单个依赖。最容易踩的两条：`material3` 走 1.5.0-alpha 线
> （Expressive 无稳定版），会把 foundation 拉到 1.13.0-alpha01 与 BOM 的 ui 1.12.1 混编 ——
> 这个组合与 AVBox 一致、已验证可用；`compileSdk = 37` 必须配 `compileSdkMinor`
> （API 37 起没有 `android-37` 这个 hash）。逐条理由见 `gradle/libs.versions.toml`。

### ⚠️ 换电脑时缺这两样（都不在 git 里）

| 文件 | 缺了会怎样 |
|---|---|
| `local.properties` | 找不到 SDK，**构建直接失败** |
| `keystore/*.jks` | 产出未签名 APK（不报错，但装不上） |

```properties
# local.properties
sdk.dir=F\:\\Android_SDK

# release 签名（四个键缺任意一个都会退化成未签名 APK，不会报错）
RELEASE_STORE_FILE=keystore/nekotoon-release.jks
RELEASE_STORE_PASSWORD=...
RELEASE_KEY_ALIAS=...
RELEASE_KEY_PASSWORD=...
```

### 发版

签名密钥**只在本机**：CI（`.github/workflows/ci.yml`）仅跑单测与编译，不签名、不出包。
发布包每次在本机构建：

```bash
./gradlew clean assembleRelease
```

产物 `app/build/outputs/apk/release/nekotoon-<versionName>.apk`（如 `nekotoon-0.1.0.apk`），
上传到 GitHub Release 时一并附上 `sha256sum` 的值（Windows 用
`certutil -hashfile nekotoon-0.1.0.apk SHA256`）。
版本更新写进 `CHANGELOG.md`。

#### Release 说明的格式

⚠️ **两个硬要求，都来自 App 里的「检查更新」**：

1. **tag 必须是版本号**（`v0.2.0`），且**比本机 `versionName` 高** —— App 拿它比大小，
   比不出来就不提示。
2. **必须附一个 `.apk` 资产**。没有它，弹层里那枚「更新」整个不出现，只剩「前往下载」。
   附了 App 会下载它、**校验签名与本机一致**之后才交给系统安装器。

Release 的正文就是 App 里那张更新弹层的说明，会按 Markdown 渲染，所以：

- **别把 `CHANGELOG.md` 整段贴进来** —— 开头那行 `## 0.1.0 — 2026-09-21` 会和弹层标题
  重复（App 会掐掉它，但掐得掉不代表该写）。日期弹层自己从发布时间取。
- **写短一点。** 弹层里那段是可滚动的，但没人会把一屏半的更新日志读完。
- 标题、列表、粗体、行内码、链接都正常渲染；表格之类没专门支持（当普通文本出）。
- ⚠️ 正文里写了什么就会显示什么 —— **校验段这类内容是发版的人自己该拿捏的**，
  App 侧没有「过滤掉某一段」的规则，也不打算加（见 `docs/changes/update-check.md`）。

---

## 鸣谢

界面风格参考： **[AVBox](https://github.com/XiaochangXu/AVBox)**

---

## 免责声明

- 本项目是**第三方非官方客户端**，与站点运营方无任何隶属或合作关系。
- 所有漫画内容、图片、商标均归**原作者与站点**所有。本客户端只做接口调用与展示，
  不存储、不分发、不二次创作任何内容。
- 本项目仅供**学习与技术交流**。请在符合你所在地区法律法规及站点服务条款的前提下使用。
- 软件按「原样」提供，不附带任何担保。使用产生的任何后果由使用者自行承担。

---

## 许可证

[GNU General Public License v3.0 or later](LICENSE)

```
Copyright (C) 2026 NekoToon contributors

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
GNU General Public License for more details.
```

本项目依赖的所有第三方库均为 Apache-2.0 许可，与 GPLv3 兼容。
