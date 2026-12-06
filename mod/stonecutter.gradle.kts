plugins {
    id("dev.kikugie.stonecutter")
    id("org.jetbrains.kotlin.jvm") version "2.4.10" apply false
    // detekt over the shared source tree (mod/src); version projects only compile generated copies
    id("vox.detekt")
}

repositories {
    mavenCentral()
}

stonecutter active "26.2.x-fabric"

stonecutter parameters {
    val (version, loader) = current.project.split('-', limit = 2)

    properties {
        tags(version, loader)
    }

    // `//? if fabric {` / `//? if neoforge {` in sources
    constants {
        match(loader, "fabric", "neoforge")
    }

    swaps["mod_version"] = "\"${properties.get<String>("mod.version")}\""
    swaps["minecraft"] = "\"${node.metadata.version}\""
}

// Builds every version + loader into build/libs/{mod.version}/
tasks.register("buildAll") {
    group = "build"
    description = "Builds all mod jars (every Minecraft version and loader)"
    dependsOn(stonecutter.tasks.named("buildAndCollect"))
}
