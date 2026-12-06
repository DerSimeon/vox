pluginManagement {
    includeBuild("../engine/build-logic")
    repositories {
        mavenCentral()
        gradlePluginPortal()
        maven("https://maven.fabricmc.net/") { name = "FabricMC" }
        maven("https://maven.neoforged.net/releases/") { name = "NeoForged" }
        maven("https://maven.kikugie.dev/releases") { name = "KikuGie Releases" }
        maven("https://maven.kikugie.dev/snapshots") { name = "KikuGie Snapshots" }
    }
}

plugins {
    id("dev.kikugie.stonecutter") version "0.9.8"
    // Applies the right Loom variant per Minecraft version (unobfuscated 26.1+ vs mapped 1.21.x)
    id("dev.kikugie.loom-back-compat") version "0.4.2"
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

// The platform-independent voice engine (core, server, client, codecs, api) is a separate build.
includeBuild("../engine")

dependencyResolutionManagement {
    versionCatalogs {
        create("libs") { from(files("../engine/gradle/libs.versions.toml")) }
    }
}

stonecutter {
    create(rootProject) {
        fun match(project: String, vararg loaders: String, version: String = project) {
            for (loader in loaders) version("$project-$loader", version).buildscript("build.$loader.gradle.kts")
        }
        match("1.21.11", "fabric", "neoforge")
        match("26.2.x", "fabric", "neoforge", version = "26.2")
        match("26.3.x", "fabric", "neoforge", version = "26.3")
        vcsVersion = "26.2.x-fabric"
    }
}

rootProject.name = "vox-mod"
