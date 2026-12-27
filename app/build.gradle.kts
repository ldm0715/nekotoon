import java.net.URI
import java.security.MessageDigest
import java.util.Properties
import java.util.zip.ZipInputStream

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

// release 签名凭据从 local.properties 读（该文件已 gitignore）。
// 缺失时不报错，只是退回产出 unsigned APK —— 别的机器 clone 下来照样能构建。
val releaseKeystore = Properties().apply {
    rootProject.file("local.properties")
        .takeIf { it.exists() }
        ?.inputStream()
        ?.use { load(it) }
}
val hasReleaseSigning = releaseKeystore.getProperty("RELEASE_STORE_FILE") != null

android {
    namespace = "com.nekotoon.app"
    // ⚠️ API 37 起 Google 改成**按小版本发布平台包**：SDK 里只有 `android-37.0` /
    // `android-37.1` / `android-37.2`，**没有** `android-37`（见 repository2-3.xml）。
    // 只写 `compileSdk = 37` 时 AGP 会去找 hash 字符串 `android-37`，报
    // "Failed to find target with hash string 'android-37'" —— 必须配 `compileSdkMinor`。
    compileSdk = 37
    compileSdkMinor = 0
    // 显式指定，避免 AGP 去下载未安装的版本。AGP 9.x 的默认 build-tools 也是 36.0.0，
    // 保留是防御性的；本机 build-tools 只有 36.0.0，不需要装新的。
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "com.nekotoon.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 16
        versionName = "1.2.1"
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = rootProject.file(releaseKeystore.getProperty("RELEASE_STORE_FILE"))
                storePassword = releaseKeystore.getProperty("RELEASE_STORE_PASSWORD")
                keyAlias = releaseKeystore.getProperty("RELEASE_KEY_ALIAS")
                keyPassword = releaseKeystore.getProperty("RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            // 正式签名。别的机器 clone 下来没有 local.properties 时退回 unsigned APK，
            // 不报错 —— 那条路径上 hasReleaseSigning 为 false。
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            // R8 压缩优化（2026-09-19 打开）。实测（JankMonitor，见
            // docs/changes/reader-prefetch-and-jank-monitor.md）：「数据落地瞬间的首帧
            // 组合」在 debug 包上普遍 100~300ms —— debug 构建没有 R8、JIT 全程冷启动，
            // 会把 Compose 首帧成本放大 2~3 倍。所依赖的库（kotlinx-serialization /
            // Retrofit / OkHttp / Coil / Room / WorkManager）都自带 consumer 规则。
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // 别把 git 提交号写进 APK。默认会写进 META-INF/version-control-info.textproto，
            // 于是每 commit 一次、重建出来的 hash 就变一次，CHANGELOG 里的校验值永远追不上。
            // ⚠️ 这个开关在 `BuildType` 上，不在 `android {}` 里 —— 放外面不会生效，
            // 门禁是 `ApplicationTaskManager` 里的 `includeVcsInfo`（见 AGP 源码）。
            vcsInfo {
                include = false
            }
        }
    }

    // AGP 会把 SDK 依赖元数据加密后塞进 APK 签名块的 0x504b4453 里，而那一步用的是
    // **Tink 非确定性加密** —— 内容一样，密文每次构建都不同，于是同一个 APK 的 hash
    // 永远对不上（Google issue 268071369，2023 年开的，至今没修，理由是确定式加密更不安全）。
    // 关掉之后 release 包才逐字节可复现。这个块只服务于 Play Console 的依赖上报。
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    // AGP 8.x 打包时会对齐合并后的 META-INF，重复的 license 文件会让构建失败
    packaging {
        resources.excludes += setOf(
            "/META-INF/{AL2.0,LGPL2.1}",
            "/META-INF/DEPENDENCIES",
            "/META-INF/LICENSE*",
            "/META-INF/NOTICE*",
        )
    }

    // 主资源由下方的 prepareMainResources 过滤后交给各构建变体。
    sourceSets.getByName("main").res.setSrcDirs(emptyList<File>())

    androidResources {
        // 允许 Android 直接映射字体，避免首帧解压。
        noCompress += "ttf"
    }

    testOptions {
        unitTests {
            // 让 android.util.Log 这类桩方法返回默认值而不是抛 "not mocked"。
            // DownloadRepo 里有 Log 调用，没这行就没法在 JVM 上测它的文件逻辑。
            isReturnDefaultValues = true
        }
    }
}

// 保留旧字体和对应许可的源文件，避免它们进入资源表和 APK。
abstract class PrepareMainResources : Sync() {
    @get:OutputDirectory
    abstract val resDir: DirectoryProperty
}

val prepareMainResources = tasks.register<PrepareMainResources>("prepareMainResources") {
    from("src/main/res") {
        exclude("font/nekotoon_serif.ttf", "raw/ofl.txt")
    }
    resDir.set(layout.buildDirectory.dir("generated/mainResources/res"))
    into(resDir)
}

// MiSans VF 4.009 仅随应用分发。可通过 -PmiSansFile 指定本地官方原件。
abstract class PrepareMiSans : DefaultTask() {
    @get:Optional
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val localFont: RegularFileProperty

    @get:OutputDirectory
    abstract val resDir: DirectoryProperty

    @get:Internal
    abstract val offline: Property<Boolean>

    @TaskAction
    fun prepare() {
        val output = resDir.file("font/misans_vf.ttf").get().asFile
        val expected = "0ddef90648998900175cfdca9a6f087a2544c182f130b0ad4f7e94a03a115e79"
        if (!localFont.isPresent && output.isFile && sha256(output.readBytes()) == expected) return
        val bytes = localFont.orNull?.asFile?.readBytes() ?: downloadFont()
        check(sha256(bytes) == expected) { "Unexpected checksum. Use the official MiSans VF 4.009 file." }
        output.parentFile.mkdirs()
        output.writeBytes(bytes)
    }

    private fun sha256(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun downloadFont(): ByteArray {
        check(!offline.get()) { "Run once online or provide -PmiSansFile=/path/to/MiSansVF.ttf" }
        val url = URI("https://hyperos.mi.com/font-download/MiSans.zip").toURL()
        val connection = url.openConnection().apply {
            connectTimeout = 15_000
            readTimeout = 60_000
            // 从官方压缩包中可变字体条目的起点读取，避免下载其他格式和静态字重。
            setRequestProperty("Range", "bytes=213458452-")
        }
        ZipInputStream(connection.getInputStream().buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.name.endsWith("/MiSansVF.ttf")) return zip.readNBytes(20_093_424 + 1)
            }
        }
        error("MiSans.zip has changed. Provide -PmiSansFile=/path/to/MiSansVF.ttf (4.009).")
    }
}

val prepareMiSans = tasks.register<PrepareMiSans>("prepareMiSans") {
    localFont.set(layout.file(providers.gradleProperty("miSansFile").map { rootProject.file(it) }))
    offline.set(gradle.startParameter.isOffline)
    resDir.set(layout.buildDirectory.dir("generated/misans/res"))
}

// 发布包命名成 `nekotoon-<versionName>.apk`，省得每次上传 Release 前手动改名。
// 只改 release —— debug 产物留着 `app-debug.apk`，CLAUDE.md 里的安装命令按它写的。
// 走公开的 `VariantOutput.outputFileName`，不碰内部类。
androidComponents {
    onVariants { variant ->
        variant.sources.res?.addGeneratedSourceDirectory(prepareMainResources, PrepareMainResources::resDir)
        variant.sources.res?.addGeneratedSourceDirectory(prepareMiSans, PrepareMiSans::resDir)
        if (variant.buildType == "release") {
            variant.outputs.forEach { output ->
                output.outputFileName.set(output.versionName.map { "nekotoon-$it.apk" })
            }
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

// Room 的 schema 导出 —— 别省：Phase 6 要给 downloads 加表、DB 升 v2，
// 没有 v1 的 schema 就没法写可验证的 Migration。产物在 app/schemas/，要提交进 git。
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    // 启动密码的指纹解锁。会把 androidx.fragment 带进来，MainActivity 因此继承
    // FragmentActivity（它是 ComponentActivity 的子类，仍然不依赖 appcompat）。
    implementation(libs.androidx.biometric)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.core)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.coil.gif)

    implementation(libs.androidx.room.runtime)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.work.runtime)

    // 由种子色派生整套 M3 配色（主题页的多套预设色板）。
    implementation(libs.material.kolor)

    // 检查更新的 release notes（Markdown）。只有解析器，渲染见 `ui/common/Markdown.kt`。
    implementation(libs.jetbrains.markdown)

    // 液态玻璃（主题页可开的开关，默认关）。本地 fork 的 io.github.kyant0:backdrop，
    // 走模块而不是 Maven 的理由见 `libs/backdrop/build.gradle.kts` 的头部注释。
    implementation(project(":libs:backdrop"))

    testImplementation(libs.junit)
    testImplementation(libs.mockwebserver)
}
