import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm") version "2.2.20"
    kotlin("plugin.serialization") version "2.2.20"
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.20"
    id("org.jetbrains.compose") version "1.12.2"
}

group = "org.tvtorrentplayer.desktop"
version = "0.1.0"

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation("org.jetbrains.compose.material:material:1.12.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")

    testImplementation(kotlin("test"))
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
}

tasks.named<Test>("test") {
    useJUnitPlatform()
}

compose.desktop {
    application {
        mainClass = "org.tvtorrentplayer.desktop.DesktopAppKt"
        nativeDistributions {
            modules("java.management", "java.naming", "java.net.http", "java.security.jgss", "java.sql", "jdk.unsupported")
            targetFormats(TargetFormat.Deb, TargetFormat.Msi, TargetFormat.Dmg)
            packageName = "tvtp-node"
            packageVersion = "0.1.0"
            description = "TV Torrent Player home node"
            vendor = "TV Torrent Player"
            linux {
                iconFile.set(project.file("src/main/resources/icon.png"))
                appCategory = "Utility"
            }
        }
    }
}

val nodeDistribution = layout.projectDirectory.dir("../services/node/build/install/tvtp-node/lib")
val serverLauncher = layout.projectDirectory.file("packaging/tvtp-server")
val linuxLauncher = layout.projectDirectory.file("packaging/apply_linux_launcher.py")
tasks.configureEach {
    if (name != "packageDeb") return@configureEach
    inputs.file(linuxLauncher)
    inputs.file(serverLauncher)
    inputs.dir(nodeDistribution)
    inputs.file(layout.projectDirectory.file("../services/node/config/video-forum-ids.txt"))
    inputs.dir(layout.projectDirectory.dir("../services/node/vendor/flow"))
    doLast {
        val deb = project.layout.buildDirectory.file("compose/binaries/main/deb/tvtp-node_0.1.0_amd64.deb").get().asFile
        val code = ProcessBuilder(
            "python3",
            linuxLauncher.asFile.absolutePath,
            deb.absolutePath,
        ).inheritIO().start().waitFor()
        if (code != 0) error("linux launcher patch failed with exit $code")
    }
}
