plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// 默认 false：零模型、零 native、零网络的最简版本。
// 打开方式：./gradlew -PwithOcr=true assembleDebug
val withOcr = gradle.startParameter.projectProperties["withOcr"] == "true"

android {
    namespace = "cn.paperforge.lite"
    compileSdk = 35

    defaultConfig {
        applicationId = "cn.paperforge.lite"
        // RapidOCR 依赖要求 minSdk 29；精简版保持 26。
        minSdk = if (withOcr) 29 else 26
        targetSdk = 35
        versionCode = 1
        versionName = if (withOcr) "1.0.0-ocr" else "1.0.0-lite"
    }

    sourceSets {
        getByName("main") {
            java.setSrcDirs(
                listOf(
                    "src/main/java",
                    if (withOcr) "src/ocr/java" else "src/clean/java",
                ),
            )
            res.setSrcDirs(
                listOf(
                    "src/main/res",
                    if (withOcr) "src/ocr/res" else "src/clean/res",
                ),
            )
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

// 所有依赖均在编译期拉取；应用运行时不发起任何网络请求。
dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.2")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.camera:camera-camera2:1.3.4")
    implementation("androidx.camera:camera-lifecycle:1.3.4")
    implementation("androidx.camera:camera-view:1.3.4")

    // 仅在显式开启 OCR 时引入；精简版完全不含 native 推理库。
    if (withOcr) {
        implementation(project(":ocrlib"))
    }
}
