import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar

plugins {
    id("vox.kotlin-library")
    id("com.gradleup.shadow")
}

description = "Web bridge: Netty HTTP/WebSocket signaling, token store, WebRTC DataChannel transport"

// webrtc-java natives for the machine running the tests
val webrtcClassifier: String = run {
    val os = System.getProperty("os.name").lowercase()
    val arch = System.getProperty("os.arch").lowercase()
    val cpu = if (arch.contains("aarch64") || arch.contains("arm64")) "aarch64" else "x86_64"
    when {
        os.contains("win") -> "windows-x86_64"
        os.contains("mac") -> "macos-$cpu"
        else -> "linux-$cpu"
    }
}

dependencies {
    // provided by the host (engine classes, Netty, Gson) or loaded next to this jar (webrtc-java)
    compileOnly(project(":server"))
    compileOnly(libs.netty.all)
    compileOnly(libs.gson)
    compileOnly(libs.webrtc.java)

    testImplementation(project(":server"))
    testImplementation(project(":codec-jvm"))
    testImplementation(testFixtures(project(":core")))
    testImplementation(libs.netty.all)
    testImplementation(libs.gson)
    testImplementation(libs.webrtc.java)
    testRuntimeOnly("${libs.webrtc.java.get().module}:${libs.versions.webrtc.get()}:$webrtcClassifier")
}

// The bridge jar embedded into mod/plugin jars: bridge classes + their own Kotlin stdlib (un-relocated; the
// child-first loader keeps it separate from the host's copy). Engine, Netty, Gson, webrtc-java stay external.
val bridgeJar = tasks.named<ShadowJar>("shadowJar") {
    archiveClassifier.set("bridge")
    // Unversioned file name: mod/ and paper/ copy it by name, and stale jars from older versions must not match.
    archiveVersion.set("")
    configurations = listOf(project.configurations.runtimeClasspath.get())
    dependencies {
        include(dependency("org.jetbrains.kotlin:kotlin-stdlib"))
        include(dependency("org.jetbrains:annotations"))
    }
    exclude("META-INF/*.kotlin_module", "META-INF/versions/**", "module-info.class", "META-INF/maven/**")
}

tasks.named("assemble") { dependsOn(bridgeJar) }

// Consumable configuration so mod/ and paper/ can embed the bridge jar as a resource.
val bridge: Configuration = configurations.create("bridge") {
    isCanBeConsumed = true
    isCanBeResolved = false
}
artifacts { add("bridge", bridgeJar) }
