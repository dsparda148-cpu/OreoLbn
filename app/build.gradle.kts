plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.lbnstudio.app"
    compileSdk = 35
    ndkVersion = "29.0.13113456"
    externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.31.6" } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    defaultConfig {
        applicationId = "com.lbnstudio.app"
        minSdk = 28
        targetSdk = 35
        versionCode = 23
        versionName = "2.5.0"
        ndk { abiFilters += "arm64-v8a" }
    }
}

dependencies {
    implementation("androidx.work:work-runtime-ktx:2.10.1")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("com.github.k2-fsa.sherpa-onnx:sherpa-onnx:v2.0.4")
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.16.1")
    testImplementation("junit:junit:4.13.2")
    // Android platform org.json stubs throw in local JVM tests; use the real implementation.
    testImplementation("org.json:json:20240303")
}
