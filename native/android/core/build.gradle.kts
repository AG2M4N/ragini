// Pure Kotlin: the data model, HTTP client and session logic. No Android
// dependency, so its tests run on a plain JVM.
//
// The app supports Android 7 (API 24), so do not use java.time or other Java
// APIs that Android only gained in API 26 — this module would compile and pass
// its tests, then crash on an old phone.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    api(libs.okhttp)
    api(libs.kotlinx.serialization.json)
    api(libs.kotlinx.coroutines.core)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

tasks.test {
    useJUnit()
    // The API tests talk to a live test server, so a cached result means nothing.
    outputs.upToDateWhen { false }
    testLogging {
        events("passed", "skipped", "failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
