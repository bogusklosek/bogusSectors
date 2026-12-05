plugins {
    id("sectors.spring-boot")
}

dependencies {
    implementation(project(":common"))
    implementation(libs.spring.boot.starter.data.mongodb)
    implementation(libs.kotlin.reflect)

    // Netty versions come from the Spring Boot BOM, which outranks the catalog's compile floor.
    implementation(libs.bundles.netty)
    runtimeOnly(variantOf(libs.netty.transport.native.epoll) { classifier("linux-x86_64") })
    runtimeOnly(variantOf(libs.netty.transport.native.epoll) { classifier("linux-aarch_64") })
    runtimeOnly(variantOf(libs.netty.transport.native.io.uring) { classifier("linux-x86_64") })
    runtimeOnly(variantOf(libs.netty.transport.native.io.uring) { classifier("linux-aarch_64") })
    runtimeOnly(variantOf(libs.netty.tcnative.boringssl.static) { classifier("linux-x86_64") })
    runtimeOnly(variantOf(libs.netty.tcnative.boringssl.static) { classifier("linux-aarch_64") })

    testImplementation(libs.spring.boot.starter.test)
    testImplementation(libs.spring.boot.starter.data.mongodb.test)
    testImplementation(libs.spring.boot.testcontainers)
    testImplementation(libs.testcontainers.mongodb)
    testImplementation(libs.testcontainers.junit.jupiter)
    testImplementation(libs.netty.pkitesting)
    testImplementation(testFixtures(project(":common")))
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
    jvmArgs("-Dio.netty.leakDetection.level=paranoid")
    systemProperty("junit.jupiter.extensions.autodetection.enabled", "true")
}

// Protocol rules: no Google protobuf anywhere in the graph, no field-number annotations or Netty protobuf codecs in sources.
val verifyProtocolRules = tasks.register("verifyProtocolRules") {
    group = "verification"
    description = "Fails when Google's protobuf library is on a classpath or sources use forbidden protobuf APIs."
    val checkedClasspaths = listOf("compileClasspath", "runtimeClasspath", "testCompileClasspath", "testRuntimeClasspath")
        .map { name -> configurations.named(name).flatMap { it.incoming.artifacts.resolvedArtifacts } }
    val sources = fileTree("src") { include("**/*.kt") }
    inputs.files(sources)
    doLast {
        val googleProtobuf = checkedClasspaths.flatMap { it.get() }
            .map { it.id.componentIdentifier.displayName }
            .filter { it.startsWith("com.google") && it.contains("protobuf") }
            .distinct()
        check(googleProtobuf.isEmpty()) { "Google protobuf library on the classpath: $googleProtobuf" }
        val forbidden = Regex("""Proto(Number|OneOf)|io\.netty\.handler\.codec\.protobuf""")
        val offenders = sources.files.filter { forbidden.containsMatchIn(it.readText()) }
        check(offenders.isEmpty()) { "Forbidden protobuf API used in: $offenders" }
    }
}

tasks.check { dependsOn(verifyProtocolRules) }
