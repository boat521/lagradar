plugins {
    // The plugin id is net.fabricmc.fabric-loom, and the 1.17 line is published as a
    // snapshot. Fabric's own example mod uses exactly this.
    id("net.fabricmc.fabric-loom") version "1.17-SNAPSHOT"
}

// Minecraft 26.x ships unobfuscated, so there is deliberately no `mappings(...)`
// declaration here. Adding one — even officialMojangMappings() — makes Loom fail during
// setup looking for mapping files Mojang no longer publishes.

dependencies {
    minecraft("com.mojang:minecraft:${libs.versions.minecraft.get()}")

    implementation(libs.fabricLoader)
    implementation(libs.fabricApi)

    // Fabric has no shared-library mechanism, so core and its one dependency are
    // nested into the mod jar with Loom's include().
    implementation(project(":lagradar-core"))
    include(project(":lagradar-core"))
    implementation(libs.snakeyaml)
    include(libs.snakeyaml)
}

tasks.named<ProcessResources>("processResources") {
    val properties = mapOf("version" to project.version)
    inputs.properties(properties)
    filesMatching("fabric.mod.json") {
        expand(properties)
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
}
