plugins { id("vox.kotlin-library") }

description = "Loader-agnostic client engine: capture/playback SPI, VAD/PTT, jitter buffers, UDP client"

dependencies {
    api(project(":core"))
    testImplementation(project(":codec-jvm"))
}
