plugins {
    id("java")
    alias(libs.plugins.spring.boot)
}

group = "com.shreyas"

dependencies {
    implementation(libs.spring.boot.starter.webmvc)
}