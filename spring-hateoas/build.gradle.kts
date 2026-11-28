plugins {
    id("java")
    alias(libs.plugins.spring.boot)
}

group = "com.shreyas"

dependencies {
    implementation(libs.spring.boot.starter.hateoas)
    testImplementation(libs.spring.boot.starter.hateoas.test)
}