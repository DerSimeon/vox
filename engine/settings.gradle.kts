pluginManagement {
    includeBuild("build-logic")
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        maven("https://maven.maxhenkel.de/repository/public") { name = "henkelmax" }
    }
}

rootProject.name = "engine"

include("detekt-rules", "api", "core", "codec-jvm", "codec-opus4j", "server", "client", "server-web")
