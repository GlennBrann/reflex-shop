// Fake services (catalog scenarios, recording haptics, in-memory cart) for the CLI,
// tests and Compose previews. Plain Kotlin.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

dependencies {
    api(project(":core"))

    testImplementation(libs.junit.jupiter)
    testImplementation(libs.kotlinx.coroutines.test)
    testRuntimeOnly(libs.junit.platform.launcher)
}
