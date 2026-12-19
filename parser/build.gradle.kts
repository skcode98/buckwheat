plugins {
    id("org.jetbrains.kotlin.jvm")
}

// Pure JVM module: no Android plugin, so parser tests compile and run in isolation
// from the heavyweight :app module. Kotlin is pinned to 2.5.0 by the root buildscript.
kotlin {
    jvmToolchain(17)
}

dependencies {
    testImplementation(libs.junit)
}
