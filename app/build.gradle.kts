import java.time.Duration
import java.util.Properties

// Release signing credentials. Kept out of the repo (see .gitignore): if keystore.properties
// is missing, release builds fall back to the debug key so local/test builds still work.
// A PARTIAL properties file fails fast with a clear error instead of an NPE cast crash.
val keystoreProperties =
    Properties().apply {
        val file = rootProject.file("keystore.properties")
        if (file.exists()) {
            load(file.inputStream())
        }
    }
val requiredSigningKeys = listOf("storeFile", "storePassword", "keyAlias", "keyPassword")
if (keystoreProperties.isNotEmpty()) {
    val missing = requiredSigningKeys.filter { keystoreProperties.getProperty(it).isNullOrBlank() }
    require(missing.isEmpty()) {
        "keystore.properties is missing required keys: ${missing.joinToString(", ")}. " +
            "Provide all of storeFile/storePassword/keyAlias/keyPassword, or delete the file " +
            "to fall back to the debug key for local builds."
    }
}

// Unit-test JVM sizing is tunable from the command line (the job queue forwards -P
// args through gradle-flow -ExtraArgs):
//   -PtestHeap=512m -PtestForks=2
// Defaults preserve the known-green full-suite configuration; experiments change one
// value at a time and compare full-suite duration from the flow summary.
val testHeapSize = (findProperty("testHeap") ?: "512m").toString()
val testForkCount = (findProperty("testForks") ?: "2").toString().toInt()

plugins {
    alias(libs.plugins.android.application)
    // Built-in Kotlin (AGP 9+): org.jetbrains.kotlin.android plugin no longer applied.
    // KGP 2.5.0 pinned via root buildscript classpath.
    id("dagger.hilt.android.plugin")
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlin.compose)
}

// Hilt 2.61 (latest Dagger) bundles kotlin-metadata-jvm 2.4.x, which reads at most
// Kotlin metadata 2.4.0; with KGP 2.5.0 compiled classes carry 2.5.0 metadata and
// :app:hiltJavaCompileDebug fails. Force the 2.5.0 reader (matches KGP 2.5.0) on
// annotation-processing classpaths. Remove when Dagger ships a 2.5-capable reader.
configurations.configureEach {
    resolutionStrategy.force("org.jetbrains.kotlin:kotlin-metadata-jvm:2.5.0")
}

android {
    compileSdk = 37
    // 37.2: Compose 1.13.1 AAR metadata requires compileSdk >= 37.1 (targetSdk stays 36)
    compileSdkMinor = 2

    defaultConfig {
        applicationId = "com.danilkinkin.buckwheat"
        minSdk = 29
        targetSdk = 36
        versionCode = 38
        versionName = "11.3.0"
        testInstrumentationRunner = "com.danilkinkin.buckwheat.CustomTestRunner"
    }

    ksp {
        arg("room.schemaLocation", "$projectDir/schemas")
        arg("dagger.hilt.disableModulesHaveInstallInCheck", "true")
        arg("room.incremental", "true")
    }

    sourceSets {
        // MigrationTestHelper (Robolectric unit tests) reads the exported Room schemas
        // from the assets packaged into the local-test APK; unit-test source-set assets
        // never reach that APK. app/schemas is the canonical Room export, so the debug
        // variant ships it directly (debug builds only; release never does). The older
        // duplicated copies under src/debug/assets are superseded by it.
        getByName("debug").assets.setSrcDirs(listOf("$projectDir/schemas"))
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("debug")
        }

        getByName("release") {
            isMinifyEnabled = true
            signingConfig =
                if (keystoreProperties.isNotEmpty()) {
                    signingConfigs.create("release") {
                        storeFile = rootProject.file(keystoreProperties["storeFile"] as String)
                        storePassword = keystoreProperties["storePassword"] as String
                        keyAlias = keystoreProperties["keyAlias"] as String
                        keyPassword = keystoreProperties["keyPassword"] as String
                    }
                } else {
                    signingConfigs.getByName("debug")
                }

            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true

        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            // Framework stubs such as android.util.Log throw "not mocked" by default, which makes
            // otherwise pure unit tests fail on their logging calls. Returning defaults keeps the
            // JVM test source set usable without a full Robolectric runner on every class.
            isReturnDefaultValues = true
            all {
                it.jvmArgs("-ea")
                // Was forkEvery = 1 (fresh JVM per test class): with ~99 test classes that meant
                // ~99 sequential JVM startups, each re-loading Robolectric's instrumented
                // android-all jar and destroying sandbox reuse between classes. The original
                // reason was DataStore leaking between classes sharing a process, but the
                // production DataStore cache is now keyed by applicationContext
                // (MainActivity.kt, WeakHashMap) and tests clear() preferences in @Before.
                // Staged rollout: forkEvery = 10 ran two full real suites clean (819 tests,
                // 0 failures), so now forkEvery = 0 (Gradle default: maxParallelForks JVMs
                // reused for all classes). Verify with two full suite runs; on any
                // order-dependent flake revert to 10. maxParallelForks = 2 assumes the
                // daemon heap caps in gradle.properties are in effect (8 GB RAM machine).
                it.forkEvery = 0
                it.maxParallelForks = testForkCount
                // Gradle's Test task default is 512m. Explicit so a future Gradle
                // default change cannot silently shrink it, and tunable via -PtestHeap.
                it.maxHeapSize = testHeapSize
                // Safety net: a hung test used to burn the whole 30-45 min job timeout.
                // The full suite takes ~10 min, so this only trips on a real hang.
                it.timeout = Duration.ofMinutes(20)
            }
        }
    }

    bundle {
        language {
            enableSplit = false
        }
    }

    // Per-ABI splits: the universal debug APK was ~147 MB because LiteRT-LM/ML Kit
    // ship native libraries for four ABIs (~88 MB of .so alone). Each split APK now
    // carries only its own ABI. Emulator installs must pick the x86_64 split; phones
    // take arm64-v8a. AAB builds are unaffected.
    splits {
        abi {
            isEnable = true
            reset()
            include("armeabi-v7a", "arm64-v8a", "x86", "x86_64")
            isUniversalApk = false
        }
    }

    packaging {
        // Multiple dependency bring these files in. Exclude them to enable
        // our test APK to build (has no effect on our AARs)
        resources.excludes += "/META-INF/AL2.0"
        resources.excludes += "/META-INF/LGPL2.1"
    }
    namespace = "com.danilkinkin.buckwheat"
}

// LiteRT-LM ships classes with Kotlin 2.4 metadata; allow the 2.2 compiler to read them
// (plan §2). Remove once the project moves to Kotlin 2.4.
tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    compilerOptions.freeCompilerArgs.add("-Xskip-metadata-version-check")
}

dependencies {
    // Core
    implementation(libs.kotlin.stdlib)
    implementation(libs.coroutines.android)

    // AndroidX
    implementation(libs.appcompat)
    implementation(libs.fragment)
    implementation(libs.activity.compose)

    // Compose
    implementation(libs.bundles.compose)
    implementation(libs.compose.material3.window.size)
    implementation(libs.compose.ui.tooling.preview)

    // DataStore
    implementation(libs.datastore.preferences)

    // RecyclerView
    implementation(libs.recyclerview)

    // Room
    implementation(libs.bundles.room)
    implementation("net.zetetic:sqlcipher-android:4.22.0@aar")
    ksp(libs.room.compiler)

    // Hilt
    implementation(libs.bundles.hilt)

    // Lifecycle
    implementation(libs.bundles.lifecycle)
    implementation(libs.lifecycle.runtime)
    implementation(libs.lifecycle.service)

    // Glance
    implementation(libs.bundles.glance)

    // Core
    implementation(libs.core.splashscreen)

    // Accompanist
    implementation(libs.accompanist.systemuicontroller)

    // Dagger/Hilt
    implementation(libs.dagger)
    implementation(libs.hilt.android)
    // libs.bundles.hilt.ksp already contains dagger-compiler; a second
    // ksp(libs.bundles.dagger.ksp) registered the same processor twice.
    ksp(libs.bundles.hilt.ksp)

    // Utils
    implementation(libs.commons.csv)
    implementation(libs.coil.compose)
    // ML Kit OCR lives in :ocr (PdfStatementExtractor + recognizeText* moved verbatim).
    implementation(project(":ocr"))

    // Pure-JVM notification/statement parsers live in :parser (no Android dependencies).
    implementation(project(":parser"))

    // On-device LLM engine + model store live in :llm (LiteRT-LM dep moved there,
    // kotlin-reflect exclusion replicated in llm/build.gradle.kts).
    implementation(project(":llm"))

    // Desugar
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    // Work
    implementation(libs.work.runtime.ktx)
    // Guava: WorkManager's setProgressAsync() returns ListenableFuture, so the compiler
    // needs com.google.common.util.concurrent.ListenableFuture visible. It used to arrive
    // transitively; the :llm split hid it. Explicit dep restores visibility at the use site.
    implementation(libs.guava)

    // Transcodes a generated baseline profile when one is committed (see improvement-plan S11)
    implementation(libs.profileinstaller)

    // Debug
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)

    // Testing
    testImplementation(libs.bundles.testing)
    testImplementation(libs.room.testing)
    androidTestImplementation(libs.bundles.android.test)
    kspAndroidTest(libs.hilt.android.compiler)
}
