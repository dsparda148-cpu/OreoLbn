plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.lbnstudio.app"
    compileSdk = 35
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }

    defaultConfig {
        applicationId = "com.lbnstudio.app"
        minSdk = 28
        targetSdk = 35
        versionCode = 6
        versionName = "0.8.0"
    }
}

dependencies {
    implementation("androidx.work:work-runtime-ktx:2.10.1")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("com.github.k2-fsa.sherpa-onnx:sherpa-onnx:v2.0.4")
}
