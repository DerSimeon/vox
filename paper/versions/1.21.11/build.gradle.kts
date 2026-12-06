plugins { id("vox.paper-plugin") }

voxPaper {
    minecraft.set("1.21.11")
    paperApi.set("1.21.11-R0.1-SNAPSHOT")
    java.set(21)
    polyglotPlatform.set("platform-paper-legacy")
}
