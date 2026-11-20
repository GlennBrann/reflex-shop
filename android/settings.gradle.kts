// Reflex Shop for Android.
//
//   core           the Reflex core: ViewModels, navigation, deep links. Plain Kotlin, NO Android.
//   introspection  the JSON contract: nodes, the line protocol, the debug socket. Plain Kotlin.
//   fixtures       fake services for the CLI, tests and previews. Plain Kotlin.
//   cli            the `reflex` command-line tool. Plain Kotlin.
//   app            the Android app: Compose UI + real platform services.
//
// Everything except :app builds and tests on any JVM, with no Android SDK. Pass
// -Preflex.jvmOnly=true to leave :app out (CI does this on a runner without the SDK).

pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "reflex-shop-android"

include(":core", ":introspection", ":fixtures", ":cli")

// The Android app needs the Android SDK; everything above doesn't.
if (providers.gradleProperty("reflex.jvmOnly").orNull != "true") {
    include(":app")
}
