plugins {
    // Built-in Kotlin (AGP 9+): org.jetbrains.kotlin.android plugin no longer applied.
    // KGP 2.5.0 pinned via root buildscript classpath.
    id("com.android.library")
}

android {
    namespace = "com.danilkinkin.buckwheat.ocr"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        minSdk = 29
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(libs.mlkit.text.recognition)
    implementation(libs.coroutines.android)
}
