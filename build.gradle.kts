// AGP 9 built-in Kotlin: pin KGP 2.5.0 + KSP 2.3.15 on the classpath so all modules
// (:app via kotlin-compose alignment, :llm/:ocr via this pin) compile with Kotlin 2.5.0.
buildscript {
    dependencies {
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.5.0")
        classpath("com.google.devtools.ksp:symbol-processing-gradle-plugin:2.3.15")
    }
}

subprojects {
    pluginManager.apply("com.diffplug.spotless")

    configure<com.diffplug.gradle.spotless.SpotlessExtension> {
        kotlin {
            // by default the target is every '.kt' and '.kts` file in the java sourcesets
            ktfmt()    // has its own section below
            ktlint()   // has its own section below
            diktat()   // has its own section below
            prettier() // has its own section below
            licenseHeaderFile(rootProject.file("spotless/copyright.kt")) // or licenseHeaderFile
        }
        kotlinGradle {
            target("*.gradle.kts") // default target for kotlinGradle
            ktlint() // or ktfmt() or prettier()
        }
    }
}

plugins {
    id("com.android.application") version "9.5.3" apply false
    id("com.android.library") version "9.5.3" apply false
    // org.jetbrains.kotlin.android removed: AGP 9 built-in Kotlin (KGP pinned in buildscript above)
    id("com.google.dagger.hilt.android") version "2.61" apply false
    id("com.diffplug.spotless") version "8.12.0"
    id("com.google.android.libraries.mapsplatform.secrets-gradle-plugin") version "2.0.1" apply false
    id("com.github.ben-manes.versions") version "0.67.0"
    id("com.google.devtools.ksp") version "2.3.15" apply false
}
