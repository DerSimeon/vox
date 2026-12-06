plugins {
    id("vox.kotlin-library")
    `java-test-fixtures`
}

description = "Platform-independent voice engine core: protocol, audio, routing, occlusion, groups"

dependencies {
    api(project(":api"))
    testImplementation(project(":codec-jvm"))
}
