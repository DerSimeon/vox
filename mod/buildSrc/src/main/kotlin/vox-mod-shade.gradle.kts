import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar

plugins {
    id("com.gradleup.shadow")
}

/*
 * Shared shading rules for the mod jars: the engine modules plus kotlin-stdlib are merged into the jar
 * and relocated, so players need neither Fabric Language Kotlin nor Kotlin for Forge.
 */

val shade: Configuration = configurations.create("shade") {
    isCanBeConsumed = false
    isTransitive = true
}

// Everything in `shade` is also needed at compile time and in dev runs.
configurations.named("implementation") { extendsFrom(shade) }

tasks.withType<ShadowJar>().configureEach {
    configurations = listOf(shade)
    from(rootProject.files("../LICENSE", "../licenses")) { into("META-INF/licenses") }
    relocate("kotlin", "lol.simeon.vox.shaded.kotlin")
    relocate("io.github.jaredmdobson.concentus", "lol.simeon.vox.shaded.concentus")
    // opus4j is deliberately NOT relocated: its JNI symbols are derived from the original class names.
    mergeServiceFiles()
    exclude("META-INF/*.kotlin_module")
    exclude("META-INF/versions/**")
    exclude("module-info.class")
    exclude("META-INF/maven/**")
    exclude("META-INF/proguard/**")
    exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA")
    // compile-time only annotation libraries pulled in transitively
    exclude("org/jetbrains/annotations/**", "org/intellij/lang/annotations/**")
    duplicatesStrategy = DuplicatesStrategy.INCLUDE
}

// The browser bridge (server-web + its own Kotlin) rides along as a resource and is loaded at runtime
// by WebBridgeLoader together with the WebRTC natives (downloaded on first use, see engine/server).
val webBridgeDir = layout.buildDirectory.dir("generated/vox-web")
val copyWebBridge = tasks.register<Copy>("copyWebBridge") {
    dependsOn(gradle.includedBuild("engine").task(":server-web:shadowJar"))
    from(rootProject.file("../engine/server-web/build/libs")) {
        include("server-web-bridge.jar")
        rename { "vox-server-web.jar" }
    }
    into(webBridgeDir.map { it.dir("vox-web") })
}
plugins.withId("java") {
    extensions.configure<SourceSetContainer>("sourceSets") { named("main") { resources.srcDir(webBridgeDir) } }
    tasks.named("processResources") { dependsOn(copyWebBridge) }
    tasks.named { it == "sourcesJar" }.configureEach { dependsOn(copyWebBridge) }
}
