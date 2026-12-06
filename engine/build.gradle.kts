plugins {
    base
    // Loaded once here so every subproject (convention plugins and detekt-rules) shares one instance.
    alias(libs.plugins.kotlin.jvm) apply false
    id("com.gradleup.shadow") version "9.6.1" apply false
}

group = "lol.simeon.vox"
// Release version comes from the publish tag (v1.2.3 -> 1.2.3); the Central Portal rejects SNAPSHOTs.
version = providers.gradleProperty("vox.version").orElse("0.1.1").get()

allprojects {
    group = "lol.simeon.vox"
    version = rootProject.version
}

// Root `test` runs every module's tests
tasks.register("test") {
    group = "verification"
    dependsOn(subprojects.map { "${it.path}:test" })
}

// Inside this build, the detekt-rules coordinate resolves to the local subproject.
subprojects {
    configurations.all {
        resolutionStrategy.dependencySubstitution {
            substitute(module("lol.simeon.vox:detekt-rules")).using(project(":detekt-rules"))
        }
    }
}
