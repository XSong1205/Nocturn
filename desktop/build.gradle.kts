plugins {
    kotlin("jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    application
}

kotlin {
    jvmToolchain(21)
    // Compile the platform-neutral Android repository, UI state and composables verbatim.
    // Platform-specific storage, runtime, media and window adapters stay in their own host.
    sourceSets.main {
        kotlin.srcDir(rootProject.file("app/src/main/kotlin"))
        kotlin.include(
            "dev/nocturn/desktop/**",
            "dev/nocturn/app/data/model/*.kt",
            "dev/nocturn/app/data/AccountAuthenticator.kt",
            "dev/nocturn/app/data/AccountSessions.kt",
            "dev/nocturn/app/data/FavoriteStateStore.kt",
            "dev/nocturn/app/data/LoginDeviceBranding.kt",
            "dev/nocturn/app/data/MusicRepository.kt",
            "dev/nocturn/app/data/NeteaseJson.kt",
            "dev/nocturn/app/data/RankedStreams.kt",
            "dev/nocturn/app/data/RepositoryErrors.kt",
            "dev/nocturn/app/data/ScrobbleQueue.kt",
            "dev/nocturn/app/data/SharedMusicRepository.kt",
            "dev/nocturn/app/data/TrackLoudness.kt",
            "dev/nocturn/app/ui/state/HomeUiState.kt",
            "dev/nocturn/app/ui/state/LibraryUiState.kt",
            "dev/nocturn/app/ui/state/LoginController.kt",
            "dev/nocturn/app/ui/state/RoamingUiState.kt",
            "dev/nocturn/app/ui/state/SearchUiState.kt",
            "dev/nocturn/app/ui/screens/home/HomeCards.kt",
            "dev/nocturn/app/ui/screens/playlist/PlaylistHero.kt",
            "dev/nocturn/app/ui/screens/settings/ColorPaletteSwatch.kt",
            "dev/nocturn/app/ui/screens/settings/CustomSeedColor.kt",
            "dev/nocturn/app/ui/screens/library/LibraryHeroes.kt",
            "dev/nocturn/app/ui/screens/search/SearchResultTabs.kt",
            "dev/nocturn/app/ui/screens/library/LoginContent.kt",
            "dev/nocturn/app/ui/screens/library/DesktopQr.kt",
            "dev/nocturn/app/ui/components/Common.kt",
            "dev/nocturn/app/ui/components/DesktopMembershipBadge.kt",
            "dev/nocturn/app/ui/components/NocturnBrandIcon.kt",
            "dev/nocturn/app/ui/components/DesktopBrand.kt",
            "dev/nocturn/app/ui/components/HeroCard.kt",
            "dev/nocturn/app/ui/components/PlaylistCard.kt",
            "dev/nocturn/app/ui/components/SongGrid.kt",
            "dev/nocturn/app/ui/components/PressScale.kt",
            "dev/nocturn/app/ui/components/CollectionCovers.kt",
            "dev/nocturn/app/ui/components/CoverArt.kt",
            "dev/nocturn/app/ui/components/Haptics.kt",
            "dev/nocturn/app/ui/components/SongRow.kt",
            "dev/nocturn/app/ui/components/SongTitleText.kt",
            "dev/nocturn/app/ui/components/MarqueeText.kt",
            "dev/nocturn/app/data/LyricsMapping.kt",
            "dev/nocturn/app/ui/util/Format.kt",
            "dev/nocturn/app/ui/screens/player/NowPlayingLayout.kt",
            "dev/nocturn/app/ui/screens/player/TrackSwap.kt",
            "dev/nocturn/app/ui/screens/player/PlayerControls.kt",
            "dev/nocturn/app/ui/screens/player/LyricsImmersion.kt",
            "dev/nocturn/app/ui/screens/player/LyricsView.kt",
            "dev/nocturn/app/ui/screens/player/LyricsPlaybackClock.kt",
            "dev/nocturn/app/ui/screens/player/AccompanistLyrics.kt",
            "dev/nocturn/app/ui/screens/player/DesktopLyricsPlatform.kt",
            "dev/nocturn/app/ui/screens/player/DesktopPlayerArtworkState.kt",
            "dev/nocturn/app/ui/screens/player/DesktopLyricEdge.kt",
            "dev/nocturn/app/ui/theme/Color.kt",
            "dev/nocturn/app/ui/theme/MonetColorScheme.kt",
            "dev/nocturn/app/ui/theme/Type.kt",
            "dev/nocturn/app/ui/components/SongListDensity.kt",
            "dev/nocturn/app/ui/components/SongListRows.kt",
        )
    }
}

tasks.processResources {
    from(rootProject.file("app/src/main/res/drawable/ic_nocturn_mark.xml"))
    from(rootProject.file("app/version.properties")) { rename { "nocturn-version.properties" } }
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
    implementation("com.materialkolor:material-color-utilities:6.0.0")
    implementation("io.coil-kt.coil3:coil-compose:3.6.3")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.6.3")
    for (module in listOf("base", "graphics", "media")) {
        implementation("org.openjfx:javafx-$module:21.0.12:win") { isTransitive = false }
    }
    testImplementation(kotlin("test-junit"))
    testImplementation("io.ktor:ktor-client-mock:3.6.1")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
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
