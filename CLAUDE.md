# 项目概览

NekoToon —— Kotlin + Jetpack Compose 的第三方 Android 客户端。
全部功能走站点自有 API，不解析 HTML、不登录、无广告、无遥测。单模块 `:app`。

## 红线操作

- 自己去请求接口
- 将函数名写成中文，在注释中加emoji等奇怪的符号

## 核心规则

- **只用 Material 3**（`androidx.compose.material3`）。禁止引入 Material 2 的依赖或组件；
  `androidx.compose.material.icons.*` 是图标资源库，是唯一允许的 `compose.material` 前缀。
- **零阴影**：层次只靠明度差。禁止 `elevation` / `tonalElevation`。
  唯一例外：液态玻璃（`ui/theme/Glass.kt`，主题页里默认关的开关）自带高光边与外/内阴影，
  那是参照实现 AVBox 的形态，不要按本条把它删掉。
- 页面内不得书写 dp / sp / 颜色 / 时长字面量，一律取 `ui/theme/` 的 token
  （`Spacing` · `Sizes` · `AppShapes` · `AppTypography` · `Motion`）。
- 封面只能走 `ui/common/AlbumCover.kt`；页图只能走 `ui/common/ReaderPageImage.kt`；
  按钮只能走 `ui/common/Buttons.kt`；设置页只能走 `ui/common/SettingsCard.kt` 系列。
- 渲染作品标题必须先过 `maskedTitle()`（工作场合模式）。
- 手写 `AppContainer`，不用 Hilt。ViewModel 走 `viewModel(factory = XxxViewModel.factory(container))`。
- `blockTouches()` 只消费 DOWN，绝不消费 MOVE。
- 阅读器跳页一律瞬移，不用 `animateScrollToPage`。
- 不改 Coil 的三个 `*CoroutineContext`。
- Room 升版本必须手写 `Migration`，禁止 `fallbackToDestructiveMigration()`。
- 对齐 `AVBox/`（UI 样式）与 `FlClash 0.9.0`（动效）时读源码，不对着截图目测；
  不自造参照实现里没有的机制或数字。⚠️ FlClash 是 Flutter，**只搬参数、不搬实现**。
- 注释简要：不写长篇 KDoc、不复述实现。

## 详细规范（按需加载）

- 架构：@.claude/ARCHITECTURE.md
- 前端工程约定：@.claude/rules/frontend.md
- UI / UX 视觉规范：@.claude/rules/ui-design.md

## 常用命令

```bash
./gradlew assembleDebug            # 构建 debug 包
./gradlew assembleRelease          # 构建 release 包（性能验证一律用它）
./gradlew testDebugUnitTest        # JVM 单元测试
"F:/Android_SDK/platform-tools/adb.exe" install -r app/build/outputs/apk/debug/app-debug.apk
"F:/Android_SDK/platform-tools/adb.exe" logcat -s NekoToon:V JankMonitor:V ReqCount:V
```

`adb` 不在 PATH，用绝对路径。SDK 在 `F:\Android_SDK`，Gradle 缓存在 `F:\Android_cache\gradle`。

## 真机验证

- 真机操作交给用户：不自己盲点击 + 截图，也不自己启动 App（会消耗用户 IP 的 API 配额）。
- 改动前先取证据（trace / 日志 / 请求计数），一次只改一个变量。观测到「硬」不等于它是元凶。

## 文档约定

- `docs/` 是给人看的，**不要阅读**，除非用户明确指明某个文件。
- 修改 `CLAUDE.md` 或 `.claude/rules/*.md` 时**覆盖修改**，严禁在末尾追加历史记录。
- 历史变更以 `git log` 为准，禁止写入 `CLAUDE.md` 或 `.claude/rules/`， `CHANGELOG.md`是版本变更记录
- 不自动 `git commit` / `git push`。commit message 用 Conventional Commits：`type(scope): subject`。
- 只有明说发布新版本才写changes
