pluginManagement {
    repositories {
        // 国内镜像优先：dl.google.com 在本机网络不稳定（实测时通时断）
        maven("https://maven.aliyun.com/repository/google")
        maven("https://maven.aliyun.com/repository/public")
        maven("https://maven.aliyun.com/repository/gradle-plugin")
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven("https://maven.aliyun.com/repository/google")
        maven("https://maven.aliyun.com/repository/public")
        google()
        mavenCentral()
    }
}

rootProject.name = "wnacgReader"
include(":app")
// 液态玻璃库的本地 fork（Apache-2.0，见 libs/backdrop/NOTICE）。
// 为什么 vendor 而不是走 Maven：上游 2.0.1 是 Kotlin 2.4.10 编的，本项目 2.3.21 读不了。
include(":libs:backdrop")
