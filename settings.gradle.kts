pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "PaperForgeLite"
include(":app")

// OCR 是可选能力。只有显式传 -PwithOcr=true 时才纳入 OCR 模块。
// 默认构建的 APK 不含模型、native 库或任何 OCR 依赖。
val enableOcr = gradle.startParameter.projectProperties["withOcr"] == "true"
if (enableOcr) {
    include(":ocrlib")
}
