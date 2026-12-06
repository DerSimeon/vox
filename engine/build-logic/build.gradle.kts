plugins {
    `kotlin-dsl`
}

dependencies {
    implementation(plugin(libs.plugins.kotlin.jvm))
}

fun plugin(provider: Provider<PluginDependency>) =
    provider.map { "${it.pluginId}:${it.pluginId}.gradle.plugin:${it.version}" }
