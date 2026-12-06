plugins { id("vox.kotlin-library") }

description = "Pure-JVM Opus codec (Concentus) - fallback and test implementation"

dependencies {
    api(project(":core"))
    implementation(libs.concentus)
}
