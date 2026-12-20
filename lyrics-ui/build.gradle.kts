import org.gradle.api.file.ArchiveOperations
import org.gradle.api.file.FileSystemOperations
import javax.inject.Inject

plugins {
    kotlin("multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

val upstreamLyricsSources by configurations.creating {
    isCanBeConsumed = false
    isTransitive = false
}

val jvmLyricsSources by configurations.creating {
    isCanBeConsumed = false
    isTransitive = false
}

val lyricsUiVersion = "2.0.0-rc.3"
dependencies {
    jvmLyricsSources("com.mocharealm.accompanist:lyrics-ui-jvm:$lyricsUiVersion:sources@jar")
    upstreamLyricsSources("com.mocharealm.accompanist:lyrics-ui-android:$lyricsUiVersion:sources@jar")
}

// Apply Nocturn's caption spacing, colors and press shape to the pinned Apache-2.0 engine.
abstract class PrepareLyricsSources : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val archive: RegularFileProperty

    @get:OutputDirectory
    abstract val commonSources: DirectoryProperty

    @get:OutputDirectory
    abstract val androidSources: DirectoryProperty

    @get:Inject abstract val archives: ArchiveOperations
    @get:Inject abstract val files: FileSystemOperations

    @TaskAction
    fun prepare() {
        val upstream = archives.zipTree(archive)
        files.sync {
            from(upstream) { extractSourceSet("androidMain") }
            into(androidSources)
        }
        val captionGap = "5f"
        files.sync {
            from(upstream) { extractSourceSet("commonMain") }
            into(commonSources)
            filesMatching("**/LyricsLineItem.kt") {
                filter { line: String ->
                    line.replace(
                        "import com.mocharealm.gaze.capsule.ContinuousRoundedRectangle",
                        "import androidx.compose.material3.MaterialTheme",
                    ).replace("clip(ContinuousRoundedRectangle(8.dp))", "clip(MaterialTheme.shapes.small)")
                        // The interaction box covers every wrapped row and both captions. Keep
                        // upstream hit testing, ripple clipping and click-to-follow behavior.
                        .replace(
                            "isInteractive: Boolean = true,",
                            "isInteractive: Boolean = true,\n    interaction: (@Composable (() -> Unit) -> Modifier)? = null,",
                        )
                        .replace(
                            ".combinedClickable(onClick = onLineClicked, onLongClick = onLinePressed)",
                            ".then(interaction?.invoke(onLineClicked) ?: Modifier.combinedClickable(onClick = onLineClicked, onLongClick = onLinePressed))",
                        )
                }
            }
            filesMatching("**/PreparedLineText.kt") {
                filter { line: String ->
                    when (line.trim()) {
                        "activeColor.copy(alpha = activeColor.alpha * FocusedRowUnlitAlpha)," ->
                            line.replace(line.trim(), "layout.layoutInput.style.color.takeOrElse { activeColor },")
                        "drawText(layout, paints.phoneticColor)" ->
                            line.replace("paints.phoneticColor", "layout.layoutInput.style.color.takeOrElse { paints.phoneticColor }")
                        "8f" -> line.replace("8f", captionGap)
                        else -> line
                    }
                }
            }
            filesMatching("**/LyricsItemHeight.kt") {
                filter { line: String -> line.replace("extent += 8f * density", "extent += $captionGap * density") }
            }
            // Publish a complete replacement atomically. Width and typography changes must
            // keep the previous scene attached, while new lyrics start with a clean scene.
            filesMatching("**/RememberLyricsScene.kt") {
                filter { line: String ->
                    line.replace("remember(request, preparedLyrics)", "remember(request.lyrics, preparedLyrics)")
                        .replace("LaunchedEffect(layoutState)", "LaunchedEffect(layoutState, request)")
                        .replace("remember(prepared, timeline)", "remember(layoutState)")
                        .replace("LaunchedEffect(sceneState, color", "LaunchedEffect(sceneState, session, color")
                }
            }
            filesMatching("**/KaraokeLyricsView.kt") {
                filter { line: String ->
                    line.replace("8f * density.density", "$captionGap * density.density")
                        .replace(
                            "scrollChain: LyricsScrollChain? = LyricsScrollChain(),",
                            "scrollChain: LyricsScrollChain? = LyricsScrollChain(),\n    lineInteraction: (@Composable (Int, () -> Unit) -> Modifier)? = null,",
                        )
                        .replace(
                            "onLinePressed = { onLinePressed(line) },",
                            "onLinePressed = { onLinePressed(line) },\n                            interaction = lineInteraction?.let { row -> { click -> row(index, click) } },",
                        )
                }
            }
        }
    }

    private fun CopySpec.extractSourceSet(sourceSet: String) {
        include("$sourceSet/com/mocharealm/accompanist/lyrics/ui/**/*.kt")
        includeEmptyDirs = false
        eachFile {
            relativePath = RelativePath(true, *relativePath.segments.drop(1).toTypedArray())
        }
    }
}

val prepareLyricsSources by tasks.registering(PrepareLyricsSources::class) {
    archive.set(layout.file(upstreamLyricsSources.elements.map { it.single().asFile }))
    // AGP looks for baselineProfiles beside Kotlin source directories.
    commonSources.set(layout.buildDirectory.dir("generated/lyrics/commonMain/kotlin"))
    androidSources.set(layout.buildDirectory.dir("generated/lyrics/androidMain/kotlin"))
}

// Only take platform actuals. Both targets compile the patched common engine above.
val prepareJvmLyrics by tasks.registering(Sync::class) {
    from(zipTree(jvmLyricsSources.elements.map { it.single().asFile }))
    include("jvmMain/com/mocharealm/accompanist/lyrics/ui/**/*.kt")
    includeEmptyDirs = false
    into(layout.buildDirectory.dir("generated/lyrics/jvm"))
}

kotlin {
    jvm()
    android {
        namespace = "dev.nocturn.lyricsui"
        compileSdk = 37
        minSdk = 24
    }
    sourceSets {
        commonMain {
            kotlin.srcDir(prepareLyricsSources.flatMap { it.commonSources })
            dependencies {
                implementation("org.jetbrains.compose.foundation:foundation:1.12.0")
                implementation("org.jetbrains.compose.material3:material3:1.9.0")
                implementation("com.mocharealm.accompanist:lyrics-core:0.5.0")
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
            }
        }
        jvmMain {
            kotlin.srcDir(prepareJvmLyrics)
            dependencies {
                implementation("org.jetbrains.compose.foundation:foundation:1.13.0")
                implementation("org.jetbrains.compose.material3:material3:1.13.0")
                implementation("com.ibm.icu:icu4j:78.3")
            }
        }
        androidMain {
            kotlin.srcDir(prepareLyricsSources.flatMap { it.androidSources })
        }
    }
    jvmToolchain(21)
}
