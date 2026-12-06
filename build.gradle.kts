// Aggregator build. Real work happens in the included builds (engine/, mod/, paper/).
// mod/ and paper/ are separate Gradle builds (Stonecutter / Loom need their own roots); run them directly:
//   cd mod && ./gradlew buildAll      cd paper && ./gradlew buildAll

tasks.register("engineTest") {
    group = "verification"
    description = "Runs all engine tests"
    dependsOn(gradle.includedBuild("engine").task(":test"))
}

tasks.register("engineCheck") {
    group = "verification"
    description = "Engine tests + detekt"
    dependsOn(gradle.includedBuild("engine").task(":check"))
}

tasks.register("engineBuild") {
    group = "build"
    dependsOn(gradle.includedBuild("engine").task(":build"))
}
