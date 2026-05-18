plugins {
    id("java")
}

group = "com.shreyas"
version = "1.0-SNAPSHOT"

repositories {
    mavenCentral()
}

dependencies {
    // Hateoas dependencies
    implementation("org.springframework.boot:spring-boot-starter-hateoas")
    testImplementation("org.springframework.boot:spring-boot-starter-hateoas-test")
}

tasks.test {
    useJUnitPlatform()
}