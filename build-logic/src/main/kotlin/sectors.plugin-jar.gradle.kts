plugins {
    id("sectors.kotlin-jvm")
    id("com.gradleup.shadow")
}

val bundledPackages = listOf(
    "kotlin",
    "kotlinx",
    "org.intellij.lang.annotations",
    "org.jetbrains.annotations",
    "dev.klosek.paperink",
    "dev.triumphteam",
)

tasks.jar {
    archiveClassifier = "plain"
}

tasks.shadowJar {
    archiveClassifier = ""
    mergeServiceFiles()
    // Plugin classloaders see each other's classes, so bundled libraries must live under our own package.
    bundledPackages.forEach { relocate(it, "dev.klosek.sectors.libs.$it") }
}

tasks.assemble {
    dependsOn(tasks.shadowJar)
}

val projectVersion = project.version.toString()

tasks.processResources {
    // Without this input, a version change would leave the expanded descriptors up to date.
    inputs.property("version", projectVersion)
    filesMatching(listOf("plugin.yml", "velocity-plugin.json")) {
        expand("version" to projectVersion)
    }
}
