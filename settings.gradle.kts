rootProject.name = "Spring-Projects"

pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        mavenCentral()
    }
}

include(
    "logging",
    "intro-spring",
    "spring-web",
    "spring-annotations",
    "spring-aop",
    "spring-transaction-management",
    "spring-boot-async-programming",
    "interceptors-filter",
    "spring-hateoas",
    "spring-batch"
)