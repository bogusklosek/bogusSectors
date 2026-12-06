plugins {
    id("sectors.plugin-jar")
}

dependencies {
    implementation(project(":common"))
    implementation(project(":api"))

    compileOnly(libs.paper.api)
    compileOnly(libs.bundles.netty)
    compileOnly(libs.placeholderapi)
    implementation(libs.paperink.bukkit) {
        exclude(group = "org.slf4j")
        exclude(group = "org.yaml")
    }
    // Paper ships Adventure. The excluded adventure-platform-bukkit backs only Triumph's ItemBuilder, which this plugin does not use.
    implementation(libs.triumph.gui) {
        exclude(group = "net.kyori")
    }

    testImplementation(libs.paper.api)
    testImplementation(libs.bundles.netty)
    testImplementation(testFixtures(project(":common")))
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.kotlin.test.junit5)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
}