dependencies {
    // Brigadier is provided by the server at runtime on both Paper and Fabric.
    // Core compiles the shared command tree against it but must never bundle it.
    compileOnly(libs.brigadier)

    // The only runtime dependency core has. Shaded and relocated by each platform module
    // so that one config implementation serves both platforms identically.
    implementation(libs.snakeyaml)

    testImplementation(libs.junitJupiter)
    testImplementation(libs.brigadier)
    testRuntimeOnly(libs.junitPlatformLauncher)
}

/**
 * The architectural guard.
 *
 * lagradar-core holds every piece of diagnostic intelligence and must stay
 * platform-agnostic, so the engine is unit-testable without a server and a future
 * NeoForge port is a single adapter rather than a rewrite. A stray import is easy to
 * add and hard to notice in review, so the build fails on one.
 */
val checkCorePurity by tasks.registering {
    group = "verification"
    description = "Fails if lagradar-core references any Minecraft/Paper/Fabric/Adventure type."

    val srcDir = layout.projectDirectory.dir("src/main/java").asFile
    inputs.dir(srcDir).withPathSensitivity(PathSensitivity.RELATIVE)
    outputs.upToDateWhen { true }

    doLast {
        val banned = Regex("""^\s*import\s+(org\.bukkit|io\.papermc|net\.minecraft|net\.fabricmc|net\.kyori)""")
        val offenders = srcDir.walkTopDown()
            .filter { it.isFile && it.extension == "java" }
            .flatMap { file ->
                file.readLines().asSequence()
                    .withIndex()
                    .filter { banned.containsMatchIn(it.value) }
                    .map { "  ${file.relativeTo(srcDir)}:${it.index + 1}  ${it.value.trim()}" }
            }
            .toList()

        if (offenders.isNotEmpty()) {
            throw GradleException(
                "lagradar-core must stay platform-agnostic, but found platform imports:\n" +
                    offenders.joinToString("\n") +
                    "\n\nMove this code into lagradar-paper or lagradar-fabric, or express it " +
                    "through the PlatformBridge SPI."
            )
        }
    }
}

tasks.named("check") { dependsOn(checkCorePurity) }
