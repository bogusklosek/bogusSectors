plugins {
    id("sectors.plugin-jar")
}

dependencies {
    implementation(project(":common"))

    compileOnly(libs.paper.api)
    compileOnly(libs.bundles.netty)
    implementation(libs.paperink.bukkit) {
        exclude(group = "org.slf4j")
        exclude(group = "org.yaml")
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