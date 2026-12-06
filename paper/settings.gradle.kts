pluginManagement {
    includeBuild("../engine/build-logic")
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

includeBuild("../engine")

dependencyResolutionManagement {
    versionCatalogs {
        create("libs") { from(files("../engine/gradle/libs.versions.toml")) }
    }
    repositories {
        mavenCentral()
        maven("https://repo.papermc.io/repository/maven-public/") { name = "PaperMC" }
        maven("https://maven.maxhenkel.de/repository/public") { name = "henkelmax" }
    }
}

rootProject.name = "vox-paper"

include("paper-1.21.11", "paper-26.2", "paper-26.3")
project(":paper-1.21.11").projectDir = file("versions/1.21.11")
project(":paper-26.2").projectDir = file("versions/26.2")
project(":paper-26.3").projectDir = file("versions/26.3")
