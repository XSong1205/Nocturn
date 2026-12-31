package dev.nocturn.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.rememberLifecycleOwner
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SinglePaneSceneStrategy
import androidx.navigation3.scene.rememberNavigationEventState
import androidx.navigation3.scene.rememberSceneState
import androidx.navigationevent.compose.NavigationBackHandler
import dev.nocturn.app.ui.adaptive.LocalWindowWidthClass
import dev.nocturn.app.ui.components.NocturnBackdrop
import dev.nocturn.app.ui.state.AppTab
import dev.nocturn.app.ui.state.NavState
import dev.nocturn.app.ui.state.Screen
import dev.nocturn.app.ui.state.tabRoot

private const val TAB_METADATA = "dev.nocturn.page.tab"
private const val DEPTH_METADATA = "dev.nocturn.page.depth"

/** Stack position distinguishes repeated visits to the same album, artist or playlist. */
internal data class ScreenDestination(val tab: AppTab, val index: Int, val screen: Screen) {
    val contentKey: String get() = "${tab.name}/$index/$screen"
}

/**
 * Navigation 3 page host backed by Nav3's [androidx.navigation3.scene.SceneState] and
 * `rememberDecoratedNavEntries` lifecycle/saveable-state pipeline, rendered with one continuous
 * stack-coordinate transition instead of NavDisplay's per-frame seek coroutines.
 *
 * - Route source of truth stays in [NavState]; this host never mirrors or delays route mutations.
 * - Each tab owns its own decorated entries and saveable state holder, so tab switches never trigger
 *   `onPop` cleanup for an inactive tab's back stack.
 * - Every rendered entry lives in a single `key(contentKey)` loop at one composable call site for its
 *   whole lifetime, so Nav3's `movableContent`/`SaveableStateProvider` never see cross-call-site moves.
 */
@Composable
internal fun ScreenNavigationHost(
    navigation: NavState,
    backEnabled: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (Screen) -> Unit,
) {
    val latestContent = rememberUpdatedState(content)
    val latestOnBack = rememberUpdatedState(onBack)
    val latestBackEnabled = rememberUpdatedState(backEnabled)
    val latestStackSize = rememberUpdatedState(navigation.stack.size)
    val entryProvider: (ScreenDestination) -> NavEntry<ScreenDestination> = remember(latestContent) {
        { destination ->
            NavEntry(
                key = destination,
                contentKey = destination.contentKey,
                metadata = mapOf(
                    TAB_METADATA to destination.tab,
                    DEPTH_METADATA to destination.index,
                ),
            ) {
                RoutedPage(destination.screen, latestContent)
            }
        }
    }

    // One rememberDecoratedNavEntries per tab keeps inactive tab back stacks (and their SaveableStateHolder
    // states) alive across tab switches; only entries removed from their own tab's stack fire onPop.
    val entriesByTab = mutableMapOf<AppTab, List<NavEntry<ScreenDestination>>>()
    for (tab in AppTab.entries) {
        key(tab) {
            val tabStack = listOf(tabRoot(tab)) + (navigation.stacks[tab] ?: emptyList())
            val tabDestinations = remember(tab, tabStack) {
                tabStack.mapIndexed { index, screen -> ScreenDestination(tab, index, screen) }
            }
            val decorators = listOf(rememberSaveableStateHolderNavEntryDecorator<ScreenDestination>())
            entriesByTab[tab] = rememberDecoratedNavEntries(tabDestinations, decorators, entryProvider)
        }
    }

    val destinations = remember(navigation.tab, navigation.stack) {
        (listOf(tabRoot(navigation.tab)) + navigation.stack).mapIndexed { index, screen ->
            ScreenDestination(navigation.tab, index, screen)
        }
    }
    val activeEntries = entriesByTab.getValue(navigation.tab)
    val sceneStrategies = remember { listOf(SinglePaneSceneStrategy<ScreenDestination>()) }
    val sceneState = rememberSceneState(
        entries = activeEntries,
        sceneStrategies = sceneStrategies,
        onBack = { latestOnBack.value() },
    )
    val navigationEventState = rememberNavigationEventState(sceneState)
    val gestureTransition = navigationEventState.transitionState

    val directionSign = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    val isWide = LocalWindowWidthClass.current.isAtLeastMedium
    val motionScheme = MaterialTheme.motionScheme
    val positionSpec = remember(motionScheme) { PageTransitions.positionSpring(motionScheme) }
    val tabExitSpec = remember(motionScheme) { PageTransitions.tabExitSpec(motionScheme) }

    val scope = rememberCoroutineScope()
    val initialLastIndex = navigation.stack.size
    val controller = remember(scope) {
        PageTransitionController(
            initialTab = navigation.tab,
            initialLastIndex = initialLastIndex,
            initialSlideSign = directionSign,
            scope = scope,
        )
    }

    val scenesByContentKey = remember(sceneState) {
        buildMap<String, Scene<ScreenDestination>>(sceneState.entries.size) {
            for (scene in sceneState.previousScenes + sceneState.currentScene) {
                scene.entries.firstOrNull()?.let { entry ->
                    (entry.contentKey as? String)?.let { key -> put(key, scene) }
                }
            }
        }
    }

    // One unconditional handler per NavigationEventState (1:1 binding per NavigationEvent spec).
    NavigationBackHandler(
        state = navigationEventState,
        isBackEnabled = backEnabled && navigation.stack.isNotEmpty(),
        onBackCancelled = { controller.onBackCancelled() },
        onBackCompleted = {
            if (latestBackEnabled.value && latestStackSize.value >= 1) {
                controller.onBackCompleted { latestOnBack.value() }
            } else {
                controller.onBackCancelled()
            }
        },
    )

    SideEffect {
        controller.sync(
            tab = navigation.tab,
            destinations = destinations,
            scenes = scenesByContentKey,
            gesture = gestureTransition,
            backEnabled = backEnabled,
            layoutDirectionSign = directionSign,
            positionSpec = positionSpec,
            tabExitSpec = tabExitSpec,
        )
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopStart,
    ) {
        val drawnLayers by remember(controller, destinations, scenesByContentKey) {
            derivedStateOf { controller.drawnLayers(controller.position.value, destinations, scenesByContentKey) }
        }
        // Single loop + single call site + stable key(contentKey): never move an entry across call sites.
        for (layer in drawnLayers) {
            key(layer.contentKey) {
                PageLayer(
                    layer = layer,
                    controller = controller,
                    crossfade = isWide,
                )
            }
        }
    }
}

@Composable
private fun PageLayer(
    layer: RenderLayer,
    controller: PageTransitionController,
    crossfade: Boolean,
) {
    val maxLifecycle = if (layer.isCurrent) Lifecycle.State.RESUMED else Lifecycle.State.STARTED
    val owner = rememberLifecycleOwner(maxLifecycle = maxLifecycle)
    CompositionLocalProvider(LocalLifecycleOwner provides owner) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val exitDelta = layer.exitDelta
                    val exitAlpha = layer.tabExitAlpha
                    if (exitDelta != null && exitAlpha != null) {
                        val visual = PageTransitions.transformFor(
                            delta = exitDelta,
                            widthPx = size.width,
                            slideSign = layer.exitSlideSign,
                            crossfade = crossfade,
                        )
                        translationX = visual.translationX
                        scaleX = visual.scale
                        scaleY = visual.scale
                        alpha = visual.alpha * exitAlpha.value
                    } else {
                        val visual = PageTransitions.transformFor(
                            delta = layer.slot - controller.position.value,
                            widthPx = size.width,
                            slideSign = controller.slideSign,
                            crossfade = crossfade,
                        )
                        translationX = visual.translationX
                        scaleX = visual.scale
                        scaleY = visual.scale
                        alpha = visual.alpha
                    }
                },
        ) {
            layer.scene.content()
        }
    }
}

/** Keep page content independent of the host's transition and gesture recompositions. */
@Composable
private fun RoutedPage(screen: Screen, content: State<@Composable (Screen) -> Unit>) {
    NocturnBackdrop(Modifier.clipToBounds()) { content.value(screen) }
}
