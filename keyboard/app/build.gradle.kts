plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.mintui.keyboard"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.mintui.keyboard"
        minSdk = 34          // Android 14+ (stylus handwriting API)
        targetSdk = 35
        versionCode = 6
        versionName = "2.1.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    // Handwriting recognition (Apple-Pencil-style Scribble). Model (~20 MB/language) downloads on first use.
    implementation("com.google.mlkit:digital-ink-recognition:19.0.0")
}
