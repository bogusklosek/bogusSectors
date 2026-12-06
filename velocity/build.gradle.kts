plugins {
    id("sectors.plugin-jar")
}

dependencies {
    implementation(project(":common"))

    compileOnly(libs.velocity.api)
    compileOnly(libs.bundles.netty)
    implementation(libs.paperink.core) {
        exclude(group = "org.slf4j")
    }

    testImplementation(libs.velocity.api)
    testImplementation(libs.bundles.netty)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.kotlin.test.junit5)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
}
