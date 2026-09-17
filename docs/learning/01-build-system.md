# 01 · 构建系统

> 一个 Android 项目从源码变成能装的 APK，中间经过了什么。

## 一、先搞清楚有哪几个东西

新手最容易晕的是：**为什么装了一个又一个**。它们其实是四层，各管各的：

```
你的 Kotlin 代码
      ↓
[JDK]          编译成 JVM 字节码 / 给 Gradle 本身用
      ↓
[Gradle]       构建工具：按脚本执行任务，下载依赖，产出 APK
      ↓
[AGP]          Android Gradle Plugin：Gradle 的插件，告诉它"Android 项目该怎么构建"
      ↓
[Android SDK]  平台 jar、构建工具（aapt2/d8）、adb 等实际干活的程序
```

| 东西 | 是什么 | 谁提供 |
|---|---|---|
| **JDK** | Java 开发工具包。Kotlin 编译器和 Gradle 自己都跑在 JVM 上 | Oracle / Azul / 各种发行版 |
| **Gradle** | 通用构建工具。不是 Android 专用的 | gradle.org |
| **AGP** | 谷歌写的 Gradle 插件，把 Gradle 变成"会构建 Android 的" | Google Maven（通过 Gradle 自动下载） |
| **Android SDK** | 平台 jar（`android.jar`）、构建工具（`aapt2`、`d8`）、`adb` | 谷歌，用 `sdkmanager` 装 |

**关键理解**：Gradle 和 AGP 不用你手动装 —— 它们在项目的配置文件里声明版本，
Gradle 自己会去下载。你**只需要手装 JDK 和 Android SDK**。

---

## 二、Gradle Wrapper —— 为什么项目里有个 `gradlew`

### 它解决的问题

Gradle 版本更新很快，不同项目可能需要不同版本。如果每个人都在自己机器上装一个全局
Gradle，就会出现「我这能跑你那跑不了」。

**Wrapper（包装器）** 的解法是：把「这个项目该用哪个 Gradle 版本」写进项目里。

```
gradlew                          ← Linux/macOS 用的启动脚本（shell）
gradlew.bat                      ← Windows 用的启动脚本
gradle/wrapper/gradle-wrapper.jar         ← 一小段引导程序
gradle/wrapper/gradle-wrapper.properties  ← 关键：声明要用哪个 Gradle
```

`gradle-wrapper.properties` 长这样：

```properties
distributionBase=GRADLE_USER_HOME
distributionPath=wrapper/dists
distributionUrl=https\://mirrors.cloud.tencent.com/gradle/gradle-8.14.3-bin.zip
```

**运行 `./gradlew` 时发生的事情：**

1. 跑那个小 `gradle-wrapper.jar`（用你机器上的 JDK）
2. 它读 `distributionUrl`，看本地缓存（`GRADLE_USER_HOME/wrapper/dists/`）里有没有这个版本
3. 没有就去下载、解压，**然后才**用这个 Gradle 执行真正的构建
4. 以后再用就直接走缓存

**所以 `./gradlew` 第一次跑会等很久** —— 它在下载一个 137MB 的压缩包。

### 为什么本项目用了腾讯镜像

`services.gradle.org` 在国内直连很不稳定。实测下到一半会 EOF 断掉，而腾讯镜像
0.2 秒响应。这是一个**针对国内网络**的实用选择，如果不介意慢可以换回官方地址。

---

## 三、脚本文件的分工

一个 Android 项目里有这几个构建脚本：

```
settings.gradle.kts        这个项目包含哪些模块、依赖从哪些仓库下载
build.gradle.kts（根）      顶层配置，通常只声明插件版本
gradle.properties          构建的全局参数
app/build.gradle.kts       真正描述 app 模块怎么构建
```

### `settings.gradle.kts`

```kotlin
pluginManagement {
    repositories {
        maven("https://maven.aliyun.com/repository/google")   // 国内镜像优先
        google()                                              // 谷歌官方仓库
        mavenCentral()                                        // 中央仓库
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories { /* 同上 */ }
}

rootProject.name = "wnacgReader"
include(":app")     // 项目包含 app 这个模块
```

⚠️ **仓库的顺序有意义**：Gradle 会按声明顺序去找。本机 `dl.google.com` 时通时断，
所以把阿里云镜像放在了前面。

### `app/build.gradle.kts`

```kotlin
android {
    namespace = "com.wnacgreader.app"   // 代码的包名（影响 R 类的位置）
    compileSdk = 36                     // 用哪个版本的 Android SDK 编译
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "com.wnacgreader.app"   // 应用在设备上的唯一标识
        minSdk = 26                              // 最低支持到哪个 Android 版本
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }
}
```

---

## 四、四个「版本号」到底什么意思

新手最容易被这四个搞晕。它们**互不相同，各管各的**：

| 名字 | 含义 | 影响 |
|---|---|---|
| `compileSdk` | **用哪个版本的 SDK 编译** | 决定了你能调用哪些 API。写代码时「能不能用这个类/方法」看它 |
| `minSdk` | **最低支持到哪个版本** | 低于这个版本的设备装不上。用高版本 API 时要判断 `Build.VERSION.SDK_INT` |
| `targetSdk` | **声明你适配到了哪个版本** | 系统会根据它决定用哪些**新行为**。调高了可能行为变化（比如强制 edge-to-edge） |
| `buildToolsVersion` | **用哪版构建工具**（aapt2/d8 等） | 一般跟着 AGP 默认值走，不用管 |

**常见的困惑：为什么 `compileSdk` 要比 `minSdk` 高那么多？**

因为 `compileSdk` 只决定「我编译时能看到哪些 API」，不代表「我运行时需要这些 API」。
你可以用 `compileSdk = 36` 编译，同时 `minSdk = 26` 支持老设备 ——
只要你在调用新 API 前判断一下系统版本。

### 本项目的实际坑 ★

```
AGP 8.x 只认 platforms/android-36 这个目录名，不认 android-36.1
```

本机 SDK 里装的是 `android-36.1`（Android 16 的一个 minor 版本），
但 AGP 8.x 找的是 `platforms/android-36`，找不到就直接构建失败，
而且**不会自动下载**（没装 cmdline-tools 时）。

解决方法是手动补装：

```bash
# 从谷歌官方仓库下 platform 包，解压到 SDK 的 platforms/ 目录
https://dl.google.com/android/repository/platform-36_r02.zip
→ 解压到 F:\Android_SDK\platforms\
```

> 支持 minor SDK 版本（36.1 这种）需要 **AGP 9.x**。本项目为了稳定性选的 AGP 8.13，
> 所以就补装了 `android-36`。

---

## 五、依赖管理与 Version Catalog

### 依赖是怎么来的

你在 `build.gradle.kts` 里写：

```kotlin
implementation("com.squareup.okhttp3:okhttp:5.4.0")
//              └── group ──┘└─ name ─┘└version┘
```

Gradle 就按 `settings.gradle.kts` 里声明的仓库顺序去找这个坐标，
下载 jar/aar 到本地缓存，加到编译路径里。

**这就是为什么第一次构建特别慢** —— 要把整个依赖树（几十上百个包）拉下来。

### Version Catalog

版本号散落在各个 `build.gradle.kts` 里很难维护。Gradle 提供了
**Version Catalog**：把所有版本集中在一个文件里。

`gradle/libs.versions.toml`：

```toml
[versions]
agp = "8.13.2"
kotlin = "2.3.21"
okhttp = "5.4.0"

[libraries]
okhttp = { group = "com.squareup.okhttp3", name = "okhttp", version.ref = "okhttp" }

[plugins]
android-application = { id = "com.android.application", version.ref = "agp" }
```

然后脚本里这样引用：

```kotlin
dependencies {
    implementation(libs.okhttp)     // 类型安全，IDE 能补全
}
```

好处：版本集中、改名一处生效、IDE 能提示有哪些可用。

### ★ 注解处理：`implementation` 之外的第二条依赖通道

有些库**一半是编译期的**。最典型的是 Room：

```kotlin
@Query("SELECT * FROM reading_progress WHERE aid = :aid")
suspend fun progressOf(aid: Long): ProgressEntity?
```

这条 SQL 到 `Cursor` 的转换代码，是**构建时自动生成**的。

这类库会拆成两个 artifact：

| artifact | 干什么 | 怎么声明 |
|---|---|---|
| `room-runtime` | 运行时真正用到的代码 | `implementation(...)` |
| `room-compiler` | **编译器**，生成上面那些代码 | `ksp(...)` |

```kotlin
dependencies {
    implementation(libs.androidx.room.runtime)
    ksp(libs.androidx.room.compiler)      // ← 不是 implementation
}
```

处理器本身**不进 APK**，所以不能写成 `implementation`（那会白白增大包体）。

**KSP**（Kotlin Symbol Processing）就是跑这类处理器的框架，
需要在插件里单独声明版本：

```kotlin
plugins { alias(libs.plugins.ksp) }
```

⚠️ **KSP 的版本号要单独确认**。它以前是 `2.3.21-1.0.30` 这种
「Kotlin 版本 + KSP 版本」的形式，**现在改成了独立版本号**（如 `2.3.12`）。
升级 Kotlin 时不能想当然认为 KSP 跟着走 —— 去查它 POM 里依赖的 `kotlin-stdlib` 版本。

> 项目里还有一条相关约定：**不用 Hilt**。它也需要 KSP，会显著增加构建的失败面，
> 而本项目界面数量有限，一个手写的 `AppContainer` 足够 ——
> **能少一层编译期魔法就少一层**。
>
> 详见 [13 · Room 数据库](13-room.md) 第二节。

---

## 六、AAR 元数据 —— 「这个库要求什么」

Android 的库包格式叫 **AAR**（相当于 Android 版的 jar，里面还有资源文件）。
每个 AAR 里有一个文件：

```
META-INF/com/android/build/gradle/aar-metadata.properties
```

里面可能有：

```properties
minCompileSdk=37
minAgpVersion=9.1.0
```

意思是「依赖我的项目，`compileSdk` 至少 37、AGP 至少 9.1」。构建时会检查，
不满足就**直接失败**：

```
Dependency 'io.coil-kt.coil3:coil-compose-android:3.6.2' requires libraries
and applications that depend on it to compile against version 37 or later
of the Android APIs. :app is currently compiled against android-36.
```

### 本项目的三个版本上限 ★

| 库 | 最新版要求 | 能用的最高 |
|---|---|---|
| Compose foundation | 1.12.0 要求 compileSdk 37 + AGP 9.1 | BOM 2026.06.01 |
| Coil | 3.6.0+ 要求 compileSdk 37 | 3.5.0 |
| OkHttp | 5.5.0 要求 compileSdk 37 | 5.4.0 |

**排查技巧**：不要靠反复试构建，直接读 AAR 里的这个属性文件最快。

⚠️ **KMP（Kotlin Multiplatform）库要看 `-android` 变体**。
比如 Compose 的 `foundation` 在主构件里**没有**这个属性文件，
真正的要求在 `foundation-android` 里。第一次会误判成「它没要求」。

---

## 七、常用命令

```bash
./gradlew assembleDebug        # 构建 debug APK
./gradlew installDebug         # 构建并直接装到连接的设备
./gradlew testDebugUnitTest    # 跑 JVM 单元测试
./gradlew clean                # 清掉构建产物
./gradlew tasks                # 列出所有可用任务

./gradlew assembleDebug --info      # 卡住时看详细信息
./gradlew assembleDebug --stacktrace # 失败了看完整堆栈
```

**产物位置**：`app/build/outputs/apk/debug/app-debug.apk`

---

## 八、本项目里的位置

| 文件 | 内容 |
|---|---|
| `settings.gradle.kts` | 仓库顺序（镜像优先） |
| `gradle/libs.versions.toml` | 版本矩阵，含三个版本上限的注释 |
| `gradle/wrapper/gradle-wrapper.properties` | 腾讯镜像地址 |
| `gradle.properties` | JVM 内存、AndroidX 开关 |
| `app/build.gradle.kts` | 四个版本号、打包配置、依赖列表 |

## 延伸

- [Gradle 官方文档](https://docs.gradle.org/current/userguide/userguide.html)
- [Android 构建概览](https://developer.android.com/build)
