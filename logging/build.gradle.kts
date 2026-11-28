plugins {
    id("java")
    alias(libs.plugins.spring.boot)
}

group = "com.shreyas.logging"

dependencies {
    implementation(libs.spring.boot.starter.logging)
    implementation(libs.spring.boot.starter.webmvc)
}