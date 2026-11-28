plugins {
    id("java")
    alias(libs.plugins.spring.boot)
}

group = "dev.shreyas"

dependencies {
    implementation(libs.spring.boot.starter.webmvc)
    implementation(libs.spring.boot.starter.data.jpa)
    runtimeOnly(libs.h2)
}