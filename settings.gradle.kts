pluginManagement {
    // 本机对 dl.google.com 时通时断，靠 aliyun 镜像兜底；但 GitHub 的 runner 在海外，
    // 连 aliyun 国内镜像会失败（实测同一路径带代理请求返回 502），所以 CI 上只用官方源。
    // GitHub Actions 会把 CI 置为 true。
    val useChinaMirrors = System.getenv("CI") != "true"
    repositories {
        if (useChinaMirrors) {
            maven("https://maven.aliyun.com/repository/google")
            maven("https://maven.aliyun.com/repository/public")
            maven("https://maven.aliyun.com/repository/gradle-plugin")
        }
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    val useChinaMirrors = System.getenv("CI") != "true"
    repositories {
        if (useChinaMirrors) {
            maven("https://maven.aliyun.com/repository/google")
            maven("https://maven.aliyun.com/repository/public")
        }
        google()
        mavenCentral()
    }
}

rootProject.name = "wnacgReader"
include(":app")
// 液态玻璃库的本地 fork（Apache-2.0，见 libs/backdrop/NOTICE）。
// 为什么 vendor 而不是走 Maven：上游 2.0.1 是 Kotlin 2.4.10 编的，本项目 2.3.21 读不了。
include(":libs:backdrop")
