import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("net.neoforged.moddev") version "2.0.147"
    id("neoforge-mutex")
    id("org.jetbrains.kotlin.jvm")
    id("vox-mod-shade")
}

version = "${property("mod.version")}+${sc.current.version}"
base.archivesName = "${property("mod.id") as String}-neoforge"

val requiredJava: JavaVersion = if (sc.current.parsed >= "26.1") JavaVersion.VERSION_25 else JavaVersion.VERSION_21

repositories {
    maven("https://maven.architectury.dev/") { name = "Architectury" }
    maven("https://maven.maxhenkel.de/repository/public") { name = "henkelmax" }
}

dependencies {
    implementation("dev.architectury:architectury-neoforge:${sc.properties.get<String>("deps.architectury")}")
    for (m in listOf("api", "core", "server", "client", "codec-opus4j", "codec-jvm")) {
        "shade"("lol.simeon.vox:$m")
    }
    "shade"(kotlin("stdlib"))
}

neoForge {
    version = property("deps.neo_loader") as String

    mods {
        register("vox") {
            sourceSet(sourceSets.main.get())
        }
    }

    runs {
        register("client") {
            gameDirectory = rootProject.file("run/${sc.current.project}")
            client()
            // ./gradlew :26.2.x-neoforge:runClient -PvoxQuickPlay=127.0.0.1:25599 joins a server straight away
            (findProperty("voxQuickPlay") as String?)?.let { programArguments.addAll("--quickPlayMultiplayer", it) }
        }
        register("server") {
            gameDirectory = rootProject.file("run/${sc.current.project}-server")
            server()
        }
    }
}

java {
    withSourcesJar()
    targetCompatibility = requiredJava
    sourceCompatibility = requiredJava
    toolchain { languageVersion = JavaLanguageVersion.of(requiredJava.majorVersion) }
}

kotlin {
    jvmToolchain(requiredJava.majorVersion.toInt())
    compilerOptions { jvmTarget.set(JvmTarget.fromTarget(requiredJava.majorVersion)) }
}

tasks {
    processResources {
        val props = mapOf(
            "id" to sc.properties.get<String>("mod.id"),
            "name" to sc.properties.get<String>("mod.name"),
            "version" to sc.properties.get<String>("mod.version"),
            "minecraft" to sc.properties.get<String>("mod.mc_compat"),
            // NeoForge 26.2 and up shows players a warning screen for the old logoFile property
            "iconKey" to if (sc.current.parsed >= "26.2") "iconFile" else "logoFile",
        )
        inputs.properties(props)
        filesMatching("META-INF/neoforge.mods.toml") { expand(props) }
        exclude("fabric.mod.json")
    }

    named("createMinecraftArtifacts") {
        dependsOn("stonecutterGenerate")
    }

    named<Jar>("jar") { archiveClassifier.set("dev") }
    val shadowJar = named<ShadowJar>("shadowJar") { archiveClassifier.set("") }

    register<Copy>("buildAndCollect") {
        group = "build"
        description = "Builds the mod jar and copies it to build/libs/{mod version}/"
        from(shadowJar.flatMap { it.archiveFile })
        into(rootProject.layout.buildDirectory.file("libs/${project.property("mod.version")}"))
        dependsOn("build")
    }
}
