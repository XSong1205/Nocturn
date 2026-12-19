@file:OptIn(
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package dev.nocturn.app.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.nocturn.app.R
import dev.nocturn.app.ui.adaptive.LocalWindowWidthClass
import dev.nocturn.app.ui.components.BarBackButton
import dev.nocturn.app.ui.components.BarTitle
import dev.nocturn.app.ui.components.GlassScaffold
import dev.nocturn.app.ui.components.GlassTopBar
import dev.nocturn.app.ui.components.bottomContentPadding
import dev.nocturn.app.ui.components.pressScale
import dev.nocturn.app.ui.components.rememberHaptics
import dev.nocturn.app.ui.components.scrolledPast
import dev.nocturn.app.ui.preview.PreviewData
import dev.nocturn.app.ui.state.SettingsUiState
import dev.nocturn.app.ui.theme.NocturnText
import dev.nocturn.app.ui.theme.NocturnTheme

/** The live, public home of the Nocturn source code. */
internal const val NOCTURN_GITHUB_URL = "https://github.com/XSong1205/Nocturn"

private val aboutTechStack = listOf(
    "Kotlin Multiplatform",
    "Jetpack Compose",
    "Material 3 Expressive",
    "Navigation 3",
    "Media3 ExoPlayer",
    "Node.js Mobile",
    "Coil 3",
    "Lyricon",
    "Predictive Back",
)

/**
 * About Nocturn, composed as an editorial profile: an expressive identity card with the real
 * crescent-and-note mark, a single high-emphasis path to the live GitHub repository, then quiet
 * surfaces for the story, the stack and the independence disclaimer.
 *
 * The Nocturn mark is also the hidden reveal gesture for the Home free-listen entry; taps are
 * forwarded to the caller without advertising a counter or progress.
 */
@Composable
fun SettingsAboutScreen(
    state: SettingsUiState,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onLogoTap: () -> Unit = {},
) {
    val listState = rememberLazyListState()
    val collapsed by listState.scrolledPast(140)
    val uriHandler = LocalUriHandler.current
    val wideDetails = LocalWindowWidthClass.current.isExpanded

    GlassScaffold(
        modifier = modifier,
        topBar = {
            GlassTopBar(scrolled = collapsed) {
                BarBackButton(onBack = onBack, testTag = "settings-about-back")
                BarTitle(text = "关于", visible = collapsed)
            }
        },
    ) { topPadding ->
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxHeight()
                    .widthIn(max = 920.dp)
                    .fillMaxWidth()
                    .testTag("settings-about-screen"),
                contentPadding = PaddingValues(top = topPadding + 8.dp, bottom = bottomContentPadding()),
            ) {
                item(key = "identity") {
                    AboutHero(
                        version = state.version,
                        onLogoTap = onLogoTap,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                }

                item(key = "github") {
                    Spacer(Modifier.height(12.dp))
                    GitHubCallToAction(
                        onClick = { runCatching { uriHandler.openUri(NOCTURN_GITHUB_URL) } },
                    )
                }

                item(key = "details") {
                    AboutDetails(twoColumns = wideDetails)
                }
            }
        }
    }
}

/**
 * Identity card: tonal primary container, a soft two-orbit night-sky backdrop, and the brand tile.
 * The mark stays beside the name on roomy widths and stacks above it on narrow windows or when
 * large font scaling needs the full line length for the copy.
 */
@Composable
private fun AboutHero(
    version: String,
    onLogoTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings-about-hero"),
        shape = MaterialTheme.shapes.extraLarge,
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer,
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            HeroNightSky(Modifier.matchParentSize())
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 28.dp),
            ) {
                val largeText = LocalDensity.current.fontScale > 1.3f
                val stackIdentity = maxWidth < 300.dp || largeText
                if (stackIdentity) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        NocturnLogo(onClick = onLogoTap, modifier = Modifier.size(104.dp))
                        Spacer(Modifier.height(20.dp))
                        HeroIdentity(version = version, centered = true, largeText = largeText)
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        NocturnLogo(onClick = onLogoTap, modifier = Modifier.size(104.dp))
                        Spacer(Modifier.width(20.dp))
                        HeroIdentity(
                            version = version,
                            centered = false,
                            largeText = false,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

/** Soft radial light and thin orbital lines, all derived from the active semantic palette. */
@Composable
private fun HeroNightSky(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Canvas(modifier) {
        val width = size.width
        val height = size.height

        val upperGlowCenter = Offset(width * 0.94f, height * 0.02f)
        val upperGlowRadius = width * 0.56f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    colors.tertiaryContainer.copy(alpha = 0.92f),
                    colors.tertiaryContainer.copy(alpha = 0f),
                ),
                center = upperGlowCenter,
                radius = upperGlowRadius,
            ),
            radius = upperGlowRadius,
            center = upperGlowCenter,
        )

        val lowerGlowCenter = Offset(width * 0.03f, height * 1.02f)
        val lowerGlowRadius = width * 0.46f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    colors.secondaryContainer.copy(alpha = 0.68f),
                    colors.secondaryContainer.copy(alpha = 0f),
                ),
                center = lowerGlowCenter,
                radius = lowerGlowRadius,
            ),
            radius = lowerGlowRadius,
            center = lowerGlowCenter,
        )

        val orbitCenter = Offset(width * 0.9f, height * 0.05f)
        drawCircle(
            color = colors.onPrimaryContainer.copy(alpha = 0.12f),
            radius = width * 0.2f,
            center = orbitCenter,
            style = Stroke(width = 1.25.dp.toPx()),
        )
        drawCircle(
            color = colors.onPrimaryContainer.copy(alpha = 0.08f),
            radius = width * 0.32f,
            center = orbitCenter,
            style = Stroke(width = 1.dp.toPx()),
        )
        // Two quiet "stars" sitting on the orbit.
        drawCircle(
            color = colors.onPrimaryContainer.copy(alpha = 0.22f),
            radius = 2.5.dp.toPx(),
            center = Offset(width * 0.81f, height * 0.28f),
        )
        drawCircle(
            color = colors.onPrimaryContainer.copy(alpha = 0.16f),
            radius = 1.75.dp.toPx(),
            center = Offset(width * 0.91f, height * 0.37f),
        )
    }
}

/**
 * The real Nocturn crescent-and-note mark on a primary tile. It is a tappable image action with
 * a full-size target; the press spring and ripple are the only feedback before the fifth tap.
 */
@Composable
private fun NocturnLogo(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = MaterialTheme.shapes.extraLarge
    val haptics = rememberHaptics()
    Box(
        modifier = modifier
            .pressScale(0.92f)
            .shadow(elevation = 10.dp, shape = shape, clip = false)
            .clip(shape)
            .background(MaterialTheme.colorScheme.primary)
            .clickable(role = Role.Image, onClick = {
                haptics.tap()
                onClick()
            })
            .testTag("settings-about-logo"),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_nocturn_mark),
            contentDescription = "Nocturn 标志",
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(82.dp),
        )
    }
}

@Composable
private fun HeroIdentity(
    version: String,
    centered: Boolean,
    largeText: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val alignment = if (centered) Alignment.CenterHorizontally else Alignment.Start
    val textAlign = if (centered) TextAlign.Center else TextAlign.Start
    Column(modifier = modifier, horizontalAlignment = alignment) {
        Text(
            text = "Nocturn",
            style = MaterialTheme.typography.displaySmallEmphasized,
            color = colors.onPrimaryContainer,
            textAlign = textAlign,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "把夜晚，留给音乐。",
            style = MaterialTheme.typography.titleMediumEmphasized,
            color = colors.onPrimaryContainer,
            textAlign = textAlign,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            // At very large text sizes a balanced two-line lockup reads better than a two-character widow.
            text = if (largeText) "开源的第三方\n网易云音乐客户端" else "开源的第三方网易云音乐客户端",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onPrimaryContainer,
            textAlign = textAlign,
        )
        Spacer(Modifier.height(14.dp))
        Surface(
            shape = CircleShape,
            color = colors.surface,
            contentColor = colors.onSurface,
            modifier = Modifier.testTag("settings-about-version"),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .background(colors.primary, CircleShape),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "版本 $version",
                    style = MaterialTheme.typography.labelMediumEmphasized,
                )
            }
        }
    }
}

/** The page's single high-emphasis action: the verified public repository. */
@Composable
private fun GitHubCallToAction(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val haptics = rememberHaptics()
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Surface(
            onClick = {
                haptics.tap()
                onClick()
            },
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .pressScale(0.985f)
                .testTag("settings-about-github-card"),
            shape = MaterialTheme.shapes.large,
            color = colors.primary,
            contentColor = colors.onPrimary,
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val stackContent = maxWidth < 300.dp || LocalDensity.current.fontScale > 1.3f
                if (stackContent) {
                    // Large text gets the full card width: badge and arrow lead, copy follows below.
                    Column(modifier = Modifier.padding(20.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GitHubBadge()
                            Spacer(Modifier.weight(1f))
                            GitHubArrow()
                        }
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "在 GitHub 上查看源码",
                            style = MaterialTheme.typography.titleMediumEmphasized,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = NOCTURN_GITHUB_URL,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GitHubBadge()
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "在 GitHub 上查看源码",
                                style = MaterialTheme.typography.titleMediumEmphasized,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = NOCTURN_GITHUB_URL,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        GitHubArrow()
                    }
                }
            }
        }
    }
}

@Composable
private fun GitHubBadge() {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.onPrimary,
        contentColor = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(48.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(R.drawable.ic_github),
                contentDescription = null,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
private fun GitHubArrow() {
    Icon(
        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
        contentDescription = null,
        modifier = Modifier.size(20.dp),
    )
}

@Composable
private fun AboutDetails(twoColumns: Boolean) {
    if (twoColumns) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Box(modifier = Modifier.weight(1f)) { StorySection() }
                Box(modifier = Modifier.weight(1f)) { TechStackSection() }
            }
            DisclaimerSection(modifier = Modifier.padding(horizontal = 20.dp))
            AboutFooter()
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
        ) {
            StorySection()
            TechStackSection()
            DisclaimerSection()
            AboutFooter()
        }
    }
}

@Composable
private fun AboutSectionHeading(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLargeEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AboutInfoSurface(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        content = content,
    )
}

@Composable
private fun StorySection(modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth()) {
        Spacer(Modifier.height(28.dp))
        AboutSectionHeading(
            title = "关于 Nocturn",
            subtitle = "安静、专注，也足够灵动",
        )
        Spacer(Modifier.height(10.dp))
        AboutInfoSurface(modifier = Modifier.testTag("settings-about-story")) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = "为夜晚而作，也为每一天。",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Nocturn 是一款开源的第三方网易云音乐客户端，为 Android 与 Windows 而作。我们希望用 Material 3 Expressive 的灵动与克制，让界面退到音乐之后，把专注还给聆听。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun TechStackSection(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(modifier = modifier.fillMaxWidth()) {
        Spacer(Modifier.height(28.dp))
        AboutSectionHeading(
            title = "技术栈",
            subtitle = "跨平台，也拥抱开放生态",
        )
        Spacer(Modifier.height(10.dp))
        AboutInfoSurface(modifier = Modifier.testTag("settings-about-tech")) {
            FlowRow(
                modifier = Modifier.padding(18.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                aboutTechStack.forEachIndexed { index, label ->
                    val accent = when (index % 3) {
                        0 -> colors.primary
                        1 -> colors.secondary
                        else -> colors.tertiary
                    }
                    TechPill(text = label, accent = accent)
                }
            }
        }
    }
}

@Composable
private fun TechPill(
    text: String,
    accent: Color,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .background(accent, CircleShape),
            )
            Spacer(Modifier.width(6.dp))
            Text(text = text, style = NocturnText.chip)
        }
    }
}

@Composable
private fun DisclaimerSection(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(modifier = modifier.fillMaxWidth()) {
        Spacer(Modifier.height(28.dp))
        AboutSectionHeading(
            title = "声明与许可",
            subtitle = "独立开发，尊重创作与版权",
        )
        Spacer(Modifier.height(10.dp))
        AboutInfoSurface(modifier = Modifier.testTag("settings-about-disclaimer")) {
            Row(
                modifier = Modifier.padding(18.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Surface(
                    shape = CircleShape,
                    color = colors.tertiaryContainer,
                    contentColor = colors.onTertiaryContainer,
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "第三方开源客户端",
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = colors.onSurface,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Nocturn 是第三方开源客户端，与网易云音乐官方无关。歌曲、歌单及相关商标权归网易云音乐及其版权方所有。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    Surface(
                        shape = CircleShape,
                        color = colors.surfaceContainerHigh,
                        contentColor = colors.onSurfaceVariant,
                    ) {
                        Text(
                            text = "以 MIT 许可证开源",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AboutFooter() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 28.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "Nocturn · 把夜晚留给音乐",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Preview(name = "关于 · 浅色", showBackground = true)
@Composable
private fun SettingsAboutScreenPreview() {
    NocturnTheme {
        SettingsAboutScreen(state = PreviewData.settingsState)
    }
}

@Preview(name = "关于 · 深色", showBackground = true)
@Composable
private fun SettingsAboutScreenDarkPreview() {
    NocturnTheme(themeMode = dev.nocturn.app.data.model.ThemeMode.Dark) {
        SettingsAboutScreen(state = PreviewData.settingsState)
    }
}
