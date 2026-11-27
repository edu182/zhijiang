plugins {
    id("com.android.library")
}

// 本模块源码由 scripts/prepare-ocr.sh（或 .bat）从 Apache-2.0 上游拉取，
// 默认工程不包含任何第三方源码或模型文件。
android {
    namespace = "io.github.hzkitty"
    compileSdk = 35

    defaultConfig {
        minSdk = 29
        targetSdk = 35
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    // 固定版本，避免动态版本引入不可控变更；运行时不联网。
    api("org.opencv:opencv:4.9.0")
    api("com.microsoft.onnxruntime:onnxruntime-android:1.18.0")
}
