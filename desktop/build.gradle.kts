plugins {
    kotlin("jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    application
}

kotlin {
    jvmToolchain(21)
    // Compile the same Now Playing composables on both targets. Platform adapters live in desktop.
    sourceSets.main {
        kotlin.srcDir(rootProject.file("app/src/main/kotlin"))
        kotlin.include(
            "dev/nocturn/desktop/**",
            "dev/nocturn/app/data/model/Models.kt",
            "dev/nocturn/app/data/LyricsMapping.kt",
            "dev/nocturn/app/ui/util/Format.kt",
            "dev/nocturn/app/ui/screens/player/NowPlayingLayout.kt",
            "dev/nocturn/app/ui/screens/player/PlayerControls.kt",
            "dev/nocturn/app/ui/screens/player/LyricsImmersion.kt",
            "dev/nocturn/app/ui/screens/player/LyricsView.kt",
            "dev/nocturn/app/ui/screens/player/LyricsPlaybackClock.kt",
            "dev/nocturn/app/ui/screens/player/AccompanistLyrics.kt",
            "dev/nocturn/app/ui/screens/player/DesktopLyricsPlatform.kt",
            "dev/nocturn/app/ui/screens/player/DesktopPlayerArtworkState.kt",
            "dev/nocturn/app/ui/screens/player/DesktopLyricEdge.kt",
            "dev/nocturn/app/ui/components/DesktopPlayerComponents.kt",
            "dev/nocturn/app/ui/theme/Color.kt",
            "dev/nocturn/app/ui/theme/Type.kt",
            "dev/nocturn/app/ui/components/SongListDensity.kt",
        )
    }
}

dependencies {
    implementation(project(":local-api"))
    implementation("net.java.dev.jna:jna-platform:5.17.0")
    implementation(project(":lyrics-ui"))
    implementation("com.mocharealm.accompanist:lyrics-core:0.5.0")
    implementation("io.ktor:ktor-client-okhttp:3.6.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.11.0")
    implementation("org.jetbrains.compose.desktop:desktop-jvm-windows-x64:1.13.0")
    implementation("org.jetbrains.compose.material3:material3:1.13.0")
    implementation("org.jetbrains.compose.material:material-icons-extended:1.7.3")
    implementation("io.coil-kt.coil3:coil-compose:3.6.3")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.6.3")
    for (module in listOf("base", "graphics", "media")) {
        implementation("org.openjfx:javafx-$module:21.0.12:win") { isTransitive = false }
    }
    testImplementation(kotlin("test-junit"))
}

application {
    mainClass.set("dev.nocturn.desktop.MainKt")
}

// Use the same reviewed bundle as Android, without building JNI or installing the mobile runtime.
val nodeDir = rootProject.file("local-api-android/build/generated/nodeAssets/nocturn-local-api")
tasks.named<JavaExec>("run") {
    dependsOn(":local-api-android:buildNodeAssets")
    systemProperty("nocturn.nodeDir", nodeDir.absolutePath)
}

tasks.test {
    dependsOn(":local-api-android:buildNodeAssets")
    systemProperty("nocturn.nodeDir", nodeDir.absolutePath)
}

// JetBrains' forwarding artifacts have the same filenames as the actual AndroidX JVM jars.
// Resolve to the implementation directly so neither installDist nor jpackage drops runtime classes.
configurations.configureEach {
    resolutionStrategy.dependencySubstitution {
        for (artifact in listOf("runtime", "runtime-saveable")) {
            substitute(module("org.jetbrains.compose.runtime:$artifact"))
                .using(module("androidx.compose.runtime:$artifact:1.13.0"))
        }
    }
}

tasks.register<JavaExec>("audioSmoke") {
    group = "verification"
    description = "Exercise JavaFX playback with a silent WAV on a Windows audio device."
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("dev.nocturn.desktop.AudioSmokeKt")
}
