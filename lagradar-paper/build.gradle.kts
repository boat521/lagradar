plugins {
    alias(libs.plugins.shadow)
}

dependencies {
    // Provided by the server. Never bundled.
    compileOnly(libs.paperApi)

    implementation(project(":lagradar-core"))
    implementation(libs.snakeyaml)
}

tasks.named<ProcessResources>("processResources") {
    // Keep the declared version in paper-plugin.yml in step with the build.
    val properties = mapOf("version" to project.version)
    inputs.properties(properties)
    filesMatching("paper-plugin.yml") {
        expand(properties)
    }
}

tasks.shadowJar {
    archiveBaseName.set("lagradar-paper")
    archiveClassifier.set("")

    // Relocated so Lag Radar can never collide with another plugin's snakeyaml,
    // which on a busy server is a real risk rather than a theoretical one.
    relocate("org.snakeyaml.engine", "com.lagradar.libs.snakeyaml")

    minimize {
        // Config parsing reaches snakeyaml reflectively in places; excluding it from
        // minimization avoids stripping classes that are needed at runtime.
        exclude(dependency("org.snakeyaml:snakeyaml-engine:.*"))
    }
}

tasks.named("build") {
    dependsOn(tasks.shadowJar)
}
