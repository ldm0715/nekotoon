<p align="center">
  <img src="docs/images/logo_dark_256.png" alt="NekoToon" width="112">
</p>

<!--
应用名用 h3 而不是 h1：GitHub 给正文里的 h1/h2 都加了通栏下划线，
h3 没有下划线，整块才是完整的一个页眉。
-->
<h3 align="center">NekoToon</h3>

<p align="center"><b>Kotlin + Jetpack Compose</b> 编写的第三方 Android 客户端<br>免登录浏览 · 无广告 · 无遥测</p>

<p align="center">
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-2.3.21-7F52FF?logo=kotlin&amp;logoColor=white">
  <img alt="JDK" src="https://img.shields.io/badge/JDK-17-007396?logo=openjdk&amp;logoColor=white">
  <img alt="Platform" src="https://img.shields.io/badge/platform-Android-3DDC84?logo=android&amp;logoColor=white">
  <img alt="compileSdk" src="https://img.shields.io/badge/compileSdk-37.0-informational">
  <img alt="minSdk" src="https://img.shields.io/badge/minSdk-26-orange">
  <img alt="UI" src="https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4?logo=jetpackcompose&amp;logoColor=white">
  <img alt="License" src="https://img.shields.io/badge/license-GPL--3.0--or--later-blue">
</p>

---

NekoToon 是一个第三方漫画客户端，全部功能直连站点自有 API，不解析 HTML、不使用 WebView、无广告与遥测。基础浏览与离线阅读无需登录；登录官方账号后可使用 AI 翻译 / 上色与国内直连加速等服务。

> **非官方项目**，与站点运营方无任何隶属或合作关系。免责声明见文末。

## 核心特性

- **浏览与检索**：首页推荐、分类、排行与服务端多维筛选搜索（类型 / 语言 / 热度排序），支持合集按话浏览、投稿者主页及网格 / 列表切换。
- **沉浸阅读器**：上下滚动 / 单页 / 双页（宽屏自动对开）、缩放与自动滚动、合集拉伸切话；暗色玻璃控制层整合进度条、亮度滑轨与 AI 翻译气泡 / AI 上色浏览。
- **书架与离线**：收藏、自定义分组、收藏标签与阅读进度恢复；支持整本与合集按话断点续传下载（含离线合集切话）、本地及 WebDAV 备份恢复。
- **账号与加速（可选）**：支持登录官方账号，查看服务配额与系统收件箱、在 AI 中心跟踪与参与众筹任务；已开通服务可开启图片与下载的国内直连加速。
- **网络与隐私**：内置 DoH、线路测速与控制源救灾恢复；支持工作场合模式（封面遮挡 / 不出图 / 脱敏标题）、应用锁（PIN / 手势 / 生物识别）与代理检测门禁。
- **外观与更新**：Editorial Glass 液态玻璃界面（Android 11 及以下自动回落实心）、可选沉浸式视图、动态取色与种子色主题、内置 NekoToon Serif 字体，支持应用内校验签名更新。

## 截图

<!--
六张图位于 docs/images/（已裁去顶部状态栏）。首页与详情页均提供标准 / 沉浸式对比。
-->
|  |  |
|---|---|
| **首页（标准）**<br><img src="docs/images/home.png" width="260"> | **首页（沉浸式）**<br><img src="docs/images/home_immersive.png" width="260"> |
| **详情页（标准）**<br><img src="docs/images/detail.png" width="260"> | **详情页（沉浸式）**<br><img src="docs/images/detail_immersive.png" width="260"> |
| **阅读器**<br><img src="docs/images/reader.png" width="260"> | **设置页**<br><img src="docs/images/settings.png" width="260"> |

## 安装

从 [Releases](https://github.com/ldm0715/nekotoon/releases/latest) 下载 `nekotoon-<版本>.apk` 直接安装：

- **系统要求**：Android 8.0（API 26）及以上
- **覆盖升级**：签名一致可直接覆盖安装并保留数据；卸载重装会清除收藏、分组与阅读进度，重装前请先在设置中备份
- **完整性校验**：每个 Release 均附有 APK 的 SHA-256 校验值

## 从源码构建

前置环境：**JDK 17+**、Android SDK（含 `android-37.0` 平台与 `build-tools 36.0.0`），并在项目根目录创建 `local.properties` 指定 `sdk.dir`：

```bash
# local.properties 示例
echo "sdk.dir=/path/to/Android/Sdk" > local.properties

./gradlew assembleDebug        # 构建 debug APK
./gradlew installDebug         # 安装到已连接设备
./gradlew testDebugUnitTest    # 运行 JVM 单元测试
```

Release 签名配置（`RELEASE_STORE_FILE` 等四个键）写入 `local.properties` 即可生效，缺失时会退回生成未签名包；完整依赖与版本约束见 [gradle/libs.versions.toml](gradle/libs.versions.toml) 与 [app/build.gradle.kts](app/build.gradle.kts)。

## 相关文档

- **版本变更**：[CHANGELOG.md](CHANGELOG.md)
- **学习与开发笔记**：[docs/learning/README.md](docs/learning/README.md)
- **界面风格参考**：[AVBox](https://github.com/XiaochangXu/AVBox)

## 免责声明

- 本项目为**第三方非官方客户端**，与站点运营方无任何隶属或合作关系。
- 所有漫画内容、图片与商标均归原作者及站点所有；本客户端仅做接口调用与展示，不存储、不分发、不二次创作任何内容。
- 本项目仅供学习与技术交流，软件按「原样」提供，不附带任何担保，使用产生的后果由使用者自行承担。

## 许可证

基于 [GNU General Public License v3.0 or later](LICENSE) 开源。内置字体采用 OFL 1.1，其余第三方依赖以 Apache-2.0 / MIT 为主，完整清单见应用内「设置 → 关于 → 开源许可」。
