import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

val distribution = Properties().apply {
    rootProject.file("distribution.properties").inputStream().use { load(it) }
}
val armAbis = listOf("armeabi-v7a", "arm64-v8a")

android {
    namespace = "org.tvtorrentplayer.tv"
    compileSdk = 35

    defaultConfig {
        applicationId = "org.tvtorrentplayer.tv"
        minSdk = 30
        targetSdk = 35
        versionCode = distribution.getProperty("versionCode").toInt()
        versionName = distribution.getProperty("versionName")
        buildConfigField("String", "DEFAULT_HOME_NODE", "\"\"")
        buildConfigField("boolean", "DEFAULT_SEARCH_VIA_HOME_NODE", "false")
        buildConfigField("boolean", "DEFAULT_OFFICIAL_PROXY", "true")
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            resValue("string", "update_repository", "")
        }
        release {

            resValue("string", "update_repository", distribution.getProperty("repository"))
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
        create("updateQa") {

            applicationIdSuffix = ".updateqa"
            matchingFallbacks += "release"
            resValue("string", "update_repository", "tvtp-fixture/updates")
        }
        configureEach {
            ndk { abiFilters += if (this@configureEach.name == "updateQa") listOf("x86") else armAbis }
        }
    }

    sourceSets.getByName("debug").java.srcDir("src/distribution/kotlin")
    sourceSets.getByName("release").java.srcDir("src/distribution/kotlin")

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }

    packaging {
        jniLibs {
            pickFirsts += listOf("lib/**/libc++_shared.so")
        }
    }
}

androidComponents.onVariants(androidComponents.selector().withBuildType("updateQa")) { variant ->
    val code = providers.gradleProperty("updateQaCode").orElse("165").get().toInt()
    variant.outputs.forEach {
        it.versionCode.set(code)
        it.versionName.set("0.5.$code")
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("androidx.leanback:leanback:1.0.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    val room = "2.6.1"
    implementation("androidx.room:room-runtime:$room")
    implementation("androidx.room:room-ktx:$room")
    ksp("androidx.room:room-compiler:$room")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jsoup:jsoup:1.18.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    implementation("io.coil-kt:coil:2.7.0")
    implementation("com.google.zxing:core:3.5.3")

    implementation("com.frostwire:jlibtorrent-android:2.1.3.5@aar")

    val media3 = "1.5.1"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-ui:$media3")
    implementation("androidx.media3:media3-ui-leanback:$media3")

    implementation(project(":decoder-ffmpeg"))

    val ktor = "2.3.12"
    implementation("io.ktor:ktor-server-core:$ktor")
    implementation("io.ktor:ktor-server-cio:$ktor")

    testImplementation("junit:junit:4.13.2")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("com.squareup.okhttp3:okhttp-tls:4.12.0")
}
