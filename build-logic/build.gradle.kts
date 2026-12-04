plugins {
    `kotlin-dsl`
}

dependencies {
    implementation(libs.kotlin.gradle.plugin)
    implementation(libs.kotlin.allopen.plugin)
    implementation(libs.kotlin.serialization.plugin)
    implementation(libs.spring.boot.gradle.plugin)
    implementation(libs.shadow.gradle.plugin)
}
