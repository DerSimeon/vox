plugins {
    base
    id("vox.detekt")
}

group = "lol.simeon.vox"
version = "0.1.0"

// detekt (from vox.detekt) scans the shared sources under paper/src once; version projects add only tiny bridges.

tasks.register("buildAll") {
    group = "build"
    description = "Builds the Paper plugin for every supported Minecraft version"
    dependsOn(subprojects.map { "${it.path}:build" })
}
