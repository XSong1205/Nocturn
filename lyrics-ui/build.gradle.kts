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

// Apply Nocturn's caption spacing, colors and motion/blur tuning to the pinned Apache-2.0 engine.
// Files placed under src/commonMain/kotlin replace the upstream commonMain file of the same path,
// so non-trivial overrides stay reviewable Kotlin source instead of string-patching build logic.
abstract class PrepareLyricsSources : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val archive: RegularFileProperty

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val localCommonDir: DirectoryProperty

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
        val localDir = localCommonDir.get().asFile
        val overrides = localCommonDir.get().asFileTree.files
            .map { it.relativeTo(localDir).invariantSeparatorsPath }
            .toSet()
        val captionGap = "5f"
        files.sync {
            from(upstream) {
                extractSourceSet("commonMain")
                eachFile {
                    val segments = relativePath.segments.drop(1)
                    val targetRel = segments.joinToString("/")
                    if (targetRel in overrides) {
                        exclude()
                    } else {
                        relativePath = RelativePath(true, *segments.toTypedArray())
                    }
                }
            }
            into(commonSources)
            // Scene identity survives width/typography/color updates so active animations continue.
            filesMatching("**/RememberLyricsScene.kt") {
                filter { line: String ->
                    line.replace("remember(request, preparedLyrics)", "remember(request.lyrics, preparedLyrics)")
                        .replace("LaunchedEffect(layoutState)", "LaunchedEffect(layoutState, request)")
                        .replace("remember(prepared, timeline)", "remember(layoutState)")
                        .replace("LaunchedEffect(sceneState, color", "LaunchedEffect(sceneState, session, color")
                }
            }
            filesMatching("**/LyricsItemHeight.kt") {
                filter { line: String -> line.replace("extent += 8f * density", "extent += $captionGap * density") }
            }
            // Route per-syllable glow blur through the shared sub-pixel RenderEffect cache instead
            // of allocating 64 BlurEffect objects per line and per raster.
            filesMatching("**/PreparedTextRaster.kt") {
                filter { line: String ->
                    when {
                        "paints.blurEffects[shadowIndex]" in line ->
                            line.replace("paints.blurEffects[shadowIndex]", "LyricsBlurCache.glowEffect(shadowIndex)")
                        line.trim() == "import com.mocharealm.accompanist.lyrics.ui.internal.diagnostics.traceLyrics" ->
                            line + "\nimport com.mocharealm.accompanist.lyrics.ui.internal.effects.LyricsBlurCache"
                        else -> line
                    }
                }
            }
        }
    }

    private fun CopySpec.extractSourceSet(sourceSet: String) {
        include("$sourceSet/com/mocharealm/accompanist/lyrics/ui/**/*.kt")
        includeEmptyDirs = false
    }
}

val prepareLyricsSources by tasks.registering(PrepareLyricsSources::class) {
    archive.set(layout.file(upstreamLyricsSources.elements.map { it.single().asFile }))
    localCommonDir.set(layout.projectDirectory.dir("src/commonMain/kotlin"))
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
        jvmTest {
            dependencies {
                implementation(kotlin("test-junit"))
                implementation("junit:junit:4.13.2")
            }
        }
    }
    jvmToolchain(21)
}
