/*
 * Static analysis with detekt, run through its CLI on a JDK 21 launcher.
 *
 * Why not the detekt Gradle plugin: detekt 1.23's embedded Kotlin compiler cannot start in-process on a
 * JDK 25 Gradle daemon (fails parsing "25.x" as a Java version). Running the CLI in a forked JDK 21 JVM
 * side-steps that and keeps analysis identical across the engine, mod and paper builds.
 */

plugins {
    `java-base`
}

val libs = the<VersionCatalogsExtension>().named("libs")

// Shared config lives at the repository root so mod/ and paper/ builds use the same rules.
val detektConfigFile: File = generateSequence(project.rootDir) { it.parentFile }
    .map { it.resolve("config/detekt/detekt.yml") }
    .first { it.exists() }

val detektCli: Configuration by configurations.creating {
    isCanBeConsumed = false
}

val detektPlugins: Configuration by configurations.creating {
    isCanBeConsumed = false
}

dependencies {
    detektCli(libs.findLibrary("detekt-cli").get())
    // Custom rules (one class per file, ...). Resolved through the engine build in composite setups.
    detektPlugins("lol.simeon.vox:detekt-rules")
}

val detektReportDir = layout.buildDirectory.dir("reports/detekt")

val detekt by tasks.registering(JavaExec::class) {
    group = "verification"
    description = "Runs detekt static analysis"

    val sourceDirs = listOf("src/main/kotlin", "src/test/kotlin", "src/testFixtures/kotlin").map { project.file(it) }.filter { it.isDirectory }
    inputs.files(sourceDirs.map { fileTree(it) })
    inputs.file(detektConfigFile)
    inputs.files(detektPlugins)
    outputs.dir(detektReportDir)

    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(21)) })
    classpath = detektCli
    mainClass.set("io.gitlab.arturbosch.detekt.cli.Main")

    onlyIf { sourceDirs.isNotEmpty() }

    doFirst {
        val reports = detektReportDir.get().asFile.also { it.mkdirs() }
        args(
            "--config", detektConfigFile.absolutePath,
            "--build-upon-default-config",
            "--input", sourceDirs.joinToString(",") { it.absolutePath },
            // detekt splits plugin paths on "," or ";", never ":" (the Linux path separator asPath would use)
            "--plugins", detektPlugins.files.joinToString(",") { it.absolutePath },
            "--jvm-target", "21",
            "--report", "html:${reports.resolve("detekt.html").absolutePath}",
            "--report", "sarif:${reports.resolve("detekt.sarif").absolutePath}",
            "--excludes", "**/build/**",
        )
    }
}

tasks.named("check") { dependsOn(detekt) }
