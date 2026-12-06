import com.vanniktech.maven.publish.JavadocJar
import com.vanniktech.maven.publish.KotlinJvm
import com.vanniktech.maven.publish.SonatypeHost

plugins {
    id("vox.kotlin-library")
    alias(libs.plugins.maven.publish)
}

description = "Public addon API for Vox (stable surface for other mods/plugins)"

// Stable module name for consumers on the module path.
tasks.withType<Jar>().configureEach {
    manifest {
        attributes("Automatic-Module-Name" to "lol.simeon.vox.api")
    }
}

// Same setup as Kocon and Polyglot. Addons use it as compileOnly; at runtime the classes come from Vox itself.
// Released by .github/workflows/publish.yml on a v* tag.
mavenPublishing {
    publishToMavenCentral(SonatypeHost.CENTRAL_PORTAL, automaticRelease = false)
    signAllPublications()
    coordinates("lol.simeon.vox", "vox-api", version.toString())
    // Empty javadoc jar: Dokka's pipeline does not yet run on the JDK 25 toolchain.
    configure(KotlinJvm(javadocJar = JavadocJar.Empty(), sourcesJar = true))

    pom {
        name.set("Vox API")
        description.set(project.description)
        url.set("https://github.com/DerSimeon/vox")
        licenses {
            license {
                name.set("MIT License")
                url.set("https://opensource.org/licenses/MIT")
            }
        }
        developers {
            developer {
                id.set("DerSimeon")
                name.set("Simeon L")
            }
        }
        scm {
            url.set("https://github.com/DerSimeon/vox")
            connection.set("scm:git:https://github.com/DerSimeon/vox.git")
            developerConnection.set("scm:git:ssh://git@github.com/DerSimeon/vox.git")
        }
    }
}
