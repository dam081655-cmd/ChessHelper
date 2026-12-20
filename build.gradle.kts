plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.chesshelper"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.chesshelper"
        minSdk = 26
        targetSdk = 34
        versionCode = (System.getenv("RUN_NUMBER") ?: "1").toInt()
        versionName = "1.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    packaging { jniLibs { useLegacyPackaging = true; keepDebugSymbols += "**/libstockfish.so" } }
    buildTypes { release { isMinifyEnabled = false } }
    if (file("chess.keystore").exists()) {
        signingConfigs {
            create("fixed") {
                storeFile = file("chess.keystore")
                storePassword = "chesshelper"
                keyAlias = "chess"
                keyPassword = "chesshelper"
            }
        }
        buildTypes { getByName("debug") { signingConfig = signingConfigs.getByName("fixed") } }
    }
}
