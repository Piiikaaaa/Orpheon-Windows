// Orpheon for Windows: a desktop app (Compose Multiplatform) in a build of its own.
//
// It reuses the plain-JVM modules of the Android app (:api, :catalog, :extensions) straight from ../base, and
// needs no Android SDK: the Android modules are never configured here.
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
    // The same versions as the phone app (Kotlin, Compose Multiplatform, OkHttp, coroutines...).
    versionCatalogs {
        create("libs") { from(files("../base/gradle/libs.versions.toml")) }
    }
}

rootProject.name = "Orpheon-Windows"

include(":app")
for (shared in listOf("api", "catalog", "extensions")) {
    include(":$shared")
    project(":$shared").projectDir = file("../base/$shared")
}
