import org.gradle.api.provider.Property

/** Per-version settings for the Paper plugin build. */
interface VoxPaperExtension {
    val minecraft: Property<String>
    val paperApi: Property<String>
    val java: Property<Int>
    val polyglotPlatform: Property<String>
}
