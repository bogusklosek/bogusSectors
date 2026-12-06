plugins {
    `java-library`
    `maven-publish`
}

// JitPack serves a module as com.github.<user>.<repo>:<module>:<tag> and passes those parts in GROUP, ARTIFACT and VERSION.
if (System.getenv("JITPACK") == "true") {
    group = "${System.getenv("GROUP")}.${System.getenv("ARTIFACT")}"
    version = System.getenv("VERSION")
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
    withSourcesJar()
}

dependencies {
    compileOnly(libs.paper.api)
}

publishing {
    publications {
        register<MavenPublication>("maven") {
            from(components["java"])
        }
    }
}
