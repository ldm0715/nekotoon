import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// 本地 fork 自 io.github.kyant0:backdrop 2.0.1（Apache-2.0，来源与许可见 NOTICE）。
//
// ## 为什么是 vendor 而不是走 Maven
//
// 上游 2.0.1 的 POM 依赖 kotlin-stdlib **2.4.10**，即由 Kotlin 2.4 编译；本项目 Kotlin 是
// **2.3.21**，读不了更新版本写出的 metadata。上游 2.0.0 确实是 2.3.21 编的，但缺这个 fork
// 的两处性能优化（高光/阴影层输入未变时跳过离屏 record；源层只录一条带而非整屏）——
// 那正是这个特性最需要的部分。所以按 AVBox 的做法把 fork 编进本项目。
//
// ⚠️ 升级上游要手工合并这几处偏离：
//   ① `internal/LayerRecorder.kt` 去掉 context receivers（来自 AVBox 的 fork）；
//   ② 高光 / 阴影 / 内阴影加「记录输入未变则跳过离屏 record」的缓存（同上）；
//   ③ `layerBackdrop(backdrop, recordBounds)` 新增源层局部记录（同上）；
//   ④ **`DrawBackdropElement.update()` 补一次 `invalidateDraw()`**（本项目补的，
//      2026-09-21）—— 上游只调 `invalidateDrawCache()`，那个不重绘，导致换主题后
//      玻璃的体色要等下一次点击才生效。详见那里的注释。
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.kyant.backdrop"
    // 与 :app 保持一致。API 37 起 Android 按小版本发布平台包，只写 compileSdk 会找不到
    // `android-37` 这个 hash（详见 app/build.gradle.kts 里那段注释）。
    compileSdk = 37
    compileSdkMinor = 0

    defaultConfig {
        minSdk = 26
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.foundation)
    implementation(libs.androidx.annotation)
    // lens 的圆角 SDF 形状。⚠️ 钉 1.2.0 而不是 1.2.1 —— 1.2.1 是 Kotlin 2.4.10 编的，
    // 理由同上。
    implementation(libs.kyant.shapes)
}
