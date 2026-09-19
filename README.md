# wnacgReader

> 用 **Kotlin + Jetpack Compose** 重写的 wnacg 客户端 —— 无广告、无追踪、无账号。

<!--
徽章里的版本号是手写的，shields.io 不会自己去读 gradle 文件。
升 Kotlin / 换 JDK 时记得回来改这里 —— 过期版本号比没有徽章更误导人。
对应来源：gradle/libs.versions.toml 的 kotlin、app/build.gradle.kts 的 sourceCompatibility。
-->
![Kotlin](https://img.shields.io/badge/Kotlin-2.3.21-7F52FF?logo=kotlin&logoColor=white)
![JDK](https://img.shields.io/badge/JDK-17-007396?logo=openjdk&logoColor=white)
![Platform](https://img.shields.io/badge/platform-Android-3DDC84?logo=android&logoColor=white)
![minSdk](https://img.shields.io/badge/minSdk-26-orange)
![Compose](https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4?logo=jetpackcompose&logoColor=white)
![License](https://img.shields.io/badge/license-GPL--3.0--or--later-blue)

一个第三方客户端，全部功能基于站点**自有接口**实现，不需要 HTML 解析、不需要登录、
不需要 WebView。

> ⚠️ **非官方项目**，与站点官方无任何关系。免责声明见文末。

---

## 特性

**浏览与检索**

- 首页、分类、排行、搜索（带联想词与搜索历史）
- 详情页：内容预览九宫格（默认收起，收起时**一个图片请求都不发**）、热门推荐、标签点击直接跳搜索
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
把图片放到 docs/images/ 下，然后把下面这几行取消注释即可：

| 首页 | 详情页 | 阅读器 |
|---|---|---|
| ![首页](docs/images/home.png) | ![详情](docs/images/detail.png) | ![阅读器](docs/images/reader.png) |
-->

*待补充。*

---

## 技术栈

| 用途 | 选型 |
|---|---|
| 语言 / UI | Kotlin · Jetpack Compose · Material 3 |
| 网络 | OkHttp · Retrofit · kotlinx.serialization |
| 图片 | Coil 3（复用同一个带 DoH 与线路逻辑的 `OkHttpClient`） |
| 本地存储 | Room（书架 / 进度 / 历史 / 下载 / 分组） · DataStore（设置） |
| 导航 | Navigation Compose |
| 后台任务 | WorkManager |
| 依赖注入 | 手写 `AppContainer` |

具体版本号见下面的[构建](#构建)一节 —— **刻意只写一处**，避免升级时几处对不上。

---

## 构建

| 工具 | 版本 |
|---|---|
| JDK | **17+**（开发环境实测 21.0.7；编译目标是 Java 17 字节码） |
| Gradle | **8.14.3**（走 wrapper） |
| Android Gradle Plugin | **8.13.2** |
| Kotlin / KSP | **2.3.21** / **2.3.12** |
| Compose BOM | **2026.06.01**（foundation 1.11.4） |
| compileSdk / targetSdk / minSdk | **36** / **36** / **26** |
| build-tools | **36.0.0** |

```bash
./gradlew assembleDebug        # 编 debug 包
./gradlew installDebug         # 装到设备（release 同理）
./gradlew testDebugUnitTest    # 跑 JVM 单元测试
```

> ⚠️ `compileSdk 36` 是一道硬天花板，AGP 8.13.2 是配合它的最后一档，**别随手升依赖**。
> 每个库卡在哪一版、为什么，`gradle/libs.versions.toml` 里逐条写着。

### ⚠️ 换电脑时缺这两样（都不在 git 里）

| 文件 | 缺了会怎样 |
|---|---|
| `local.properties` | 找不到 SDK，**构建直接失败** |
| `keystore/*.jks` | 产出未签名 APK（不报错，但装不上） |

```properties
# local.properties
sdk.dir=F\:\\Android_SDK

# release 签名（四个键缺任意一个都会退化成未签名 APK，不会报错）
RELEASE_STORE_FILE=keystore/wnacg-release.jks
RELEASE_STORE_PASSWORD=...
RELEASE_KEY_ALIAS=...
RELEASE_KEY_PASSWORD=...
```

> ⚠️ **Windows 路径必须转义**：写成 `F:\Android_SDK` 会被 properties 把 `\A` 吃掉、
> 变成 `F:Android_SDK`，然后报「找不到 SDK」。或者直接用正斜杠 `F:/Android_SDK`。
>
> ⚠️ **AGP 8.x 只认 `platforms/android-36` 这个目录名**，只装了 `android-36.1` 会构建失败，
> 且不会自动下载。补装：解压 `platform-36_r02.zip` 到 `<SDK>/platforms/`。
>
> ⚠️ 当前 `release` buildType **刻意指向 debug 签名**（为了能覆盖安装、保住本地数据）。
> 正式发布前要换回来 —— 换签名必须先卸载，**会清空本地数据**。

---

## 项目文档

这个项目的文档比代码还多，而且**是有意为之** —— 很多结论是靠真机实测和读框架源码得到的，
不写下来就会重复踩。

| 文档 | 内容 |
|---|---|
| [`docs/implementation-plan.md`](docs/implementation-plan.md) | **当前**架构、技术选型、工程结构、阶段状态 |
| [`docs/api.md`](docs/api.md) · [`docs/reader-api.md`](docs/reader-api.md) | 站点接口的逆向成果（接口契约） |
| [`docs/changes/`](docs/changes/README.md) | 每次改动：为什么这么做、踩了哪些坑、真机验收清单 |
| [`docs/learning/`](docs/learning/README.md) | Android 开发知识笔记（面向第一次写 Android 的人） |

**改动代码前建议先搜一遍 `docs/changes/`** —— 每篇末尾的「别踩回去」列的都是已经踩过的坑。

---

## 贡献

欢迎提 Issue 与 PR。动手前请先读
[`docs/changes/README.md`](docs/changes/README.md) 里的写作约定 ——
本项目要求每次改动配一篇变更记录，说明**为什么**这么做（尤其是被否掉的方案和理由）。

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
Copyright (C) 2026 wnacgReader contributors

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
