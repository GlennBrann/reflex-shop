// The `reflex` command-line tool. `./gradlew :cli:installDist` produces
// cli/build/install/reflex/bin/reflex, the same protocol as the Swift CLI.
plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

application {
    applicationName = "reflex"
    mainClass.set("dev.reflexarch.shop.cli.MainKt")
}

dependencies {
    implementation(project(":core"))
    implementation(project(":introspection"))
    implementation(project(":fixtures"))
}
