// The JSON contract: introspection nodes, the line protocol and the debug socket.
// Plain Kotlin. The app's screens never call it; only the debug build and the CLI do.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    api(project(":core"))

    testImplementation(project(":fixtures"))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.kotlinx.coroutines.test)
    testRuntimeOnly(libs.junit.platform.launcher)
}
