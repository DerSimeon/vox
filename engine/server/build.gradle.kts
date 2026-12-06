plugins { id("vox.kotlin-library") }

description = "Voice server: UDP endpoint, session management, routing loop, Backend SPI"

dependencies {
    api(project(":core"))
    // Gson is bundled by every host (Minecraft, Paper); only needed for the settings file
    compileOnly(libs.gson)
    testImplementation(libs.gson)
    testImplementation(project(":codec-jvm"))
    testImplementation(testFixtures(project(":core")))
    testImplementation(project(":client"))
    testImplementation(libs.kotlinx.coroutines.test)
}
