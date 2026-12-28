import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/*
 * One Paper plugin jar per Minecraft version. Shared sources live in paper/src, the per-version project
 * only adds a tiny platform bridge (Polyglot legacy vs modern) and picks the API + Java level.
 */

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("com.gradleup.shadow")
}

val voxPaper = extensions.create<VoxPaperExtension>("voxPaper")

group = "lol.simeon.vox"
version = rootProject.version

val shared = rootProject.layout.projectDirectory.dir("src/main")
sourceSets {
    main {
        kotlin.srcDir(shared.dir("kotlin"))
        resources.srcDir(shared.dir("resources"))
    }
}

val shade: Configuration = configurations.create("shade") {
    isCanBeConsumed = false
    isTransitive = true
}
configurations.named("implementation") { extendsFrom(shade) }

val libs = the<VersionCatalogsExtension>().named("libs")
val polyglotVersion: String = libs.findVersion("polyglot").get().requiredVersion

dependencies {
    compileOnly(voxPaper.paperApi.map { "io.papermc.paper:paper-api:$it" })
    for (m in listOf("api", "core", "server", "codec-opus4j", "codec-jvm")) {
        "shade"("lol.simeon.vox:$m")
    }
    "shade"(voxPaper.polyglotPlatform.map { "lol.simeon.polyglot:$it:$polyglotVersion" })
    "shade"(kotlin("stdlib"))
    "shade"(kotlin("reflect"))
}

val javaVersion = voxPaper.java.map { JavaLanguageVersion.of(it) }
java { toolchain { languageVersion.set(javaVersion) } }
kotlin {
    jvmToolchain { languageVersion.set(javaVersion) }
    compilerOptions {
        jvmTarget.set(voxPaper.java.map { JvmTarget.fromTarget(it.toString()) })
        // Polyglot resolves command arguments by parameter name.
        javaParameters.set(true)
    }
}
base.archivesName.set(voxPaper.minecraft.map { "vox-paper-$it" })

tasks {
    processResources {
        val props = mapOf("version" to project.version.toString())
        inputs.properties(props)
        filesMatching("paper-plugin.yml") { expand(props) }
    }

    named<Jar>("jar") { archiveClassifier.set("dev") }

    named<ShadowJar>("shadowJar") {
        archiveClassifier.set("")
        configurations = listOf(shade)
        from(rootProject.files("../LICENSE", "../licenses")) { into("META-INF/licenses") }
        // Kotlin (+reflect, used by Polyglot) cannot be relocated: kotlin-reflect resolves built-ins by their
        // original names. Not needed either: paper-plugin.yml plugins get an isolated classpath, so a bundled
        // stdlib never clashes with other plugins. opus4j is not relocated because of JNI symbol names.
        relocate("io.github.jaredmdobson.concentus", "lol.simeon.vox.shaded.concentus")
        mergeServiceFiles()
        exclude("META-INF/*.kotlin_module", "META-INF/versions/**", "module-info.class", "META-INF/maven/**")
        exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "META-INF/proguard/**", "META-INF/com.android.tools/**")
        exclude("org/jetbrains/annotations/**", "org/intellij/lang/annotations/**")
        duplicatesStrategy = DuplicatesStrategy.INCLUDE
    }

    named("build") { dependsOn("shadowJar") }
}

// Browser bridge jar embedded as a resource (loaded at runtime by WebBridgeLoader, natives downloaded on first use).
val webBridgeDir = layout.buildDirectory.dir("generated/vox-web")
val copyWebBridge = tasks.register<Copy>("copyWebBridge") {
    dependsOn(gradle.includedBuild("engine").task(":server-web:shadowJar"))
    from(rootProject.file("../engine/server-web/build/libs")) {
        include("server-web-bridge.jar")
        rename { "vox-server-web.jar" }
    }
    into(webBridgeDir.map { it.dir("vox-web") })
}
sourceSets.named("main") { resources.srcDir(webBridgeDir) }
tasks.named("processResources") { dependsOn(copyWebBridge) }
tasks.named { it == "sourcesJar" }.configureEach { dependsOn(copyWebBridge) }
