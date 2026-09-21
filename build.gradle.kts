plugins {
    alias(libs.plugins.android.application) apply false
    // :libs:backdrop 用的同版本 AGP。必须在这里声明一次（`apply false`），
    // 否则子模块里带版本的 `com.android.library` 会因为「已在 classpath 上但版本未知」解析失败。
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
}
