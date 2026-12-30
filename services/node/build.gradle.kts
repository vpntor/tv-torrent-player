plugins {
    kotlin("jvm") version "2.3.21"
    kotlin("plugin.serialization") version "2.3.21"
    application
}

group = "tvtp.node"
version = "1.0.0"

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

kotlin {
    sourceSets.main {
        kotlin.srcDir("vendor/flow")
    }
}

application {
    mainClass.set("tvtp.node.ApplicationKt")
}

tasks.named<JavaExec>("run") {
    workingDir = layout.projectDirectory.asFile
}

tasks.register<JavaExec>("extractForumIds") {
    group = "node"
    description = "Populate config/video-forum-ids.txt from live RuTracker forum tree"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("tvtp.node.tools.ExtractForumIdsKt")
    workingDir = layout.projectDirectory.asFile
}

dependencies {
    implementation("com.fleeksoft.ksoup:ksoup:0.2.6")

    val ktor = "3.5.0"
    implementation("io.ktor:ktor-server-core-jvm:$ktor")
    implementation("io.ktor:ktor-server-netty-jvm:$ktor")
    implementation("io.ktor:ktor-server-content-negotiation-jvm:$ktor")
    implementation("io.ktor:ktor-server-status-pages-jvm:$ktor")
    implementation("io.ktor:ktor-server-call-logging-jvm:$ktor")
    implementation("io.ktor:ktor-serialization-kotlinx-json-jvm:$ktor")
    implementation("io.ktor:ktor-client-core-jvm:$ktor")
    implementation("io.ktor:ktor-client-cio-jvm:$ktor")
    implementation("io.ktor:ktor-client-content-negotiation-jvm:$ktor")
    implementation("io.ktor:ktor-client-logging-jvm:$ktor")

    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")
    implementation("ch.qos.logback:logback-classic:1.5.18")
    implementation("com.frostwire:jlibtorrent:2.0.15.3")
    implementation("com.frostwire:jlibtorrent-linux-x86_64:2.0.15.3")

    testImplementation("org.jetbrains.kotlin:kotlin-test-junit5:2.3.21")
}

tasks.named<Test>("test") {
    useJUnitPlatform()
    systemProperty(
        "jlibtorrent.cache.dir",
        layout.buildDirectory.dir("jlibtorrent-cache").get().asFile.absolutePath,
    )
}
