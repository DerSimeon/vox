import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("dev.kikugie.loom-back-compat")
    id("org.jetbrains.kotlin.jvm")
    id("vox-mod-shade")
}

version = "${property("mod.version")}+${sc.current.version}"
base.archivesName = "${property("mod.id") as String}-fabric"

val requiredJava: JavaVersion = if (sc.current.parsed >= "26.1") JavaVersion.VERSION_25 else JavaVersion.VERSION_21
val unobfuscated = sc.current.parsed >= "26.1"

repositories {
    maven("https://maven.architectury.dev/") { name = "Architectury" }
    maven("https://maven.maxhenkel.de/repository/public") { name = "henkelmax" }
}

dependencies {
    minecraft("com.mojang:minecraft:${sc.current.version}")
    loomx.applyMojangMappings()
    modImplementation("net.fabricmc:fabric-loader:${property("deps.fabric_loader")}")
    modImplementation("net.fabricmc.fabric-api:fabric-api:${sc.properties.get<String>("deps.fabric_api")}")
    modImplementation("dev.architectury:architectury-fabric:${sc.properties.get<String>("deps.architectury")}")

    // Engine (composite build) - compiled against and shaded into the jar
    for (m in listOf("api", "core", "server", "client", "codec-opus4j", "codec-jvm")) {
        "shade"("lol.simeon.vox:$m")
    }
    "shade"(kotlin("stdlib"))
}

loom {
    runConfigs.all {
        preferGradleTask = true
        generateRunConfig = true
        runDirectory = rootProject.file("run/${sc.current.project}")
    }
    // separate directory so client and server runs do not fight over logs/ and the world
    runConfigs.named("server") { runDirectory = rootProject.file("run/${sc.current.project}-server") }
    // ./gradlew :26.2.x-fabric:runClient -PvoxQuickPlay=127.0.0.1:25598 joins a server straight away (smoke tests)
    (findProperty("voxQuickPlay") as String?)?.let { address ->
        runConfigs.named("client") { programArgs("--quickPlayMultiplayer", address) }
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
        )
        inputs.properties(props)
        filesMatching("fabric.mod.json") { expand(props) }
        exclude("META-INF/neoforge.mods.toml")
    }

    val shadowJar = named<ShadowJar>("shadowJar")

    if (unobfuscated) {
        // 26.1+: no remapping; the shaded jar is the release artifact.
        named<Jar>("jar") { archiveClassifier.set("dev") }
        shadowJar { archiveClassifier.set("") }
    } else {
        shadowJar { archiveClassifier.set("dev-shaded") }
        named<net.fabricmc.loom.task.RemapJarTask>("remapJar") {
            inputFile.set(shadowJar.flatMap { it.archiveFile })
            dependsOn(shadowJar)
        }
    }

    register<Copy>("buildAndCollect") {
        group = "build"
        description = "Builds the mod jar and copies it to build/libs/{mod version}/"
        val artifact = if (unobfuscated) shadowJar.flatMap { it.archiveFile } else loomx.modJar.flatMap { it.archiveFile }
        from(artifact)
        into(rootProject.layout.buildDirectory.file("libs/${project.property("mod.version")}"))
        dependsOn("build")
    }
}
