plugins {
    id("java")
    alias(libs.plugins.spring.boot)
}

group = "com.shreyas.batch"

dependencies {
    // Spring Batch with a JDBC JobRepository (metadata stored in a database)
    implementation(libs.spring.boot.starter.batch.jdbc)
    implementation(libs.spring.boot.starter.data.jpa)
    implementation(libs.spring.boot.starter.webmvc)
    implementation(libs.spring.boot.starter.validation)
    implementation(libs.spring.boot.starter.actuator)

    // Flyway as a plain library: wired manually
    implementation(libs.flyway.core)

    // H2 by default; PostgreSQL via --spring.profiles.active=postgres
    runtimeOnly(libs.h2)
    runtimeOnly(libs.postgresql)
    runtimeOnly(libs.flyway.database.postgresql)

    // Lombok + MapStruct. ORDER of annotationProcessor lines matters: Lombok -> binding -> MapStruct
    compileOnly(libs.lombok)
    annotationProcessor(libs.lombok)
    annotationProcessor(libs.lombok.mapstruct.binding)
    implementation(libs.mapstruct)
    annotationProcessor(libs.mapstruct.processor)

    testImplementation(libs.spring.batch.test)
}

tasks.withType<Javadoc>().configureEach {
    (options as StandardJavadocDocletOptions).addStringOption("Xdoclint:none", "-quiet")
}

tasks.named<org.springframework.boot.gradle.tasks.run.BootRun>("bootRun") {
    workingDir = rootProject.projectDir
}
