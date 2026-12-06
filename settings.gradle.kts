plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "Vox"

// Composite build: each part is an independent Gradle build.
//  - engine : platform-independent voice engine (pure JVM, Java 21 bytecode)
//  - mod    : Fabric + NeoForge mods (Architectury + Stonecutter), consumes engine
//  - paper  : Paper/Folia plugin, consumes engine
includeBuild("engine")
// mod/ and paper/ are full builds of their own (Stonecutter / Loom roots); including them here gives the IDE
// one project with every module. Build them from their own directories on the command line.
includeBuild("mod")
includeBuild("paper")
