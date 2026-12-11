plugins {
    // Built-in Kotlin (AGP 9+): org.jetbrains.kotlin.android plugin no longer applied.
    // KGP 2.5.0 pinned via root buildscript classpath.
    id("com.android.library")
}

android {
    namespace = "com.danilkinkin.buckwheat.llm"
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

// LiteRT-LM ships classes with Kotlin 2.4 metadata; allow the 2.2 compiler to read them
// (plan §2, mirrors app/build.gradle.kts). Remove once the project moves to Kotlin 2.4.
tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    compilerOptions.freeCompilerArgs.add("-Xskip-metadata-version-check")
}

dependencies {
    // On-device LLM (LiteRT-LM 0.20.1 is built against Kotlin 2.4 metadata and coroutines
    // 1.11; kotlin-reflect is excluded so KSP symbol processing keeps working on the
    // project's Kotlin 2.2 compiler. See plan §2. Moved verbatim from app module.)
    implementation(libs.litertlm.android) {
        exclude(group = "org.jetbrains.kotlin", module = "kotlin-reflect")
    }
    implementation(libs.coroutines.android)
    // @Inject / @Singleton / @ApplicationContext annotations only; no @Module here,
    // Hilt binds the @Inject constructors from the app component at app compile time.
    implementation(libs.hilt.android)
}
