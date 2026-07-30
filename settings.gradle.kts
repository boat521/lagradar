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

// Fabric is planned for 1.1.0 and is deliberately not in this build.
//
// Minecraft 26.x ships unobfuscated and Mojang publishes no mapping files, so Fabric
// Loom cannot yet configure a 26.x project and Fabric's replacement tooling
// (fabric-loom-no-remap) is an unpublished placeholder. Fabric's server launcher for
// 26.2 is also absent, so a Fabric build could not be runtime-tested even if it
// compiled -- and this project does not advertise what it has not verified.
//
// See docs/COMPATIBILITY.md for the full findings.
