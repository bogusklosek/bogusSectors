plugins {
    id("sectors.kotlin-jvm")
    id("java-test-fixtures")
}

kotlin {
    compilerOptions {
        optIn.add("kotlinx.serialization.ExperimentalSerializationApi")
    }
}

dependencies {
    api(libs.kotlinx.serialization.protobuf)

    // Provided at runtime by whoever loads common (Paper/Velocity server, backend), so never packaged with it.
    compileOnly(libs.bundles.netty)
    compileOnly(libs.fastutil)

    testImplementation(libs.bundles.netty)
    testImplementation(variantOf(libs.netty.transport.native.epoll) { classifier("linux-x86_64") })
    testImplementation(variantOf(libs.netty.transport.native.io.uring) { classifier("linux-x86_64") })
    testImplementation(libs.netty.pkitesting)
    testImplementation(libs.fastutil)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.kotlin.test.junit5)
    testRuntimeOnly(libs.junit.platform.launcher)

    testFixturesImplementation(platform(libs.junit.bom))
    testFixturesImplementation(libs.junit.jupiter.api)
    testFixturesImplementation(libs.netty.pkitesting)
    testFixturesCompileOnly(libs.netty.common)
    testFixturesCompileOnly(libs.netty.buffer)
}

tasks.test {
    useJUnitPlatform()
    jvmArgs("-Dio.netty.leakDetection.level=paranoid", "--enable-native-access=ALL-UNNAMED")
    systemProperty("junit.jupiter.extensions.autodetection.enabled", "true")
    systemProperty("updateSchemaSnapshot", providers.gradleProperty("updateSchemaSnapshot").getOrElse("false"))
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
