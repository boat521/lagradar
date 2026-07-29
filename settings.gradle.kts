pluginManagement {
    repositories {
        maven("https://maven.fabricmc.net/") { name = "Fabric" }
        gradlePluginPortal()
        mavenCentral()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "lagradar"

include("lagradar-core")
include("lagradar-paper")
// Enabled in Task 20. Fabric Loom downloads and remaps Minecraft on configuration,
// so it stays out of the build until the module actually exists.
// include("lagradar-fabric")
