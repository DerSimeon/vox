plugins { id("vox.kotlin-library") }

description = "Native libopus codec via opus4j (JNI) - preferred at runtime"

dependencies {
    api(project(":core"))
    implementation(libs.opus4j)
    testImplementation(project(":codec-jvm"))
}
