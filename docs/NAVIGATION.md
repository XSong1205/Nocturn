# Page navigation

The page transition engine is a ground-up rewrite based on the official Android CLI `navigation-3` and `navigation-event` skills (installed via `android skills find navigation`, `android skills add navigation-3` / `navigation-event`) and audited against Navigation 3 `1.2.2` and NavigationEvent `1.1.1` sources.

## Why not stock `NavDisplay`'s transition driver

Navigation 3 `1.2.2`'s `NavDisplay` drives predictive back with `LaunchedEffect(previousScene, progress) { seekTo(progress, previousScene) }` on a `SeekableTransitionState`, which cancels and relaunches `seekTo` (suspending on composition continuation) on every progress tick, seeks the spring's wall-clock timeline rather than a linear finger mapping, and settles commit/cancel with `tween(remainingDuration)` plus per-frame launched coroutines. Its `isSettled` gate then holds every scene at `STARTED` until `transition.currentState == transition.targetState`, which combined with `dropUnlessResumed` could leave pages unclickable.

`ScreenNavigationHost` keeps Navigation 3's route, scene and decorator semantics but renders through a dedicated continuous stack-coordinate transition instead.

## Architecture

- **Route and scene ownership (`AppNavigation.kt`)**: `NavState` (ViewModel `MutableStateFlow`) remains the single route source of truth; the host never delays, mirrors or replays back stack mutations. Entries are built with `ScreenDestination(tab, index, screen)` (unique `contentKey` per stack position so repeated albums/playlists keep independent state), decorated via `rememberDecoratedNavEntries` and `rememberSaveableStateHolderNavEntryDecorator`, and exposed through Navigation 3's public `rememberSceneState` + `SinglePaneSceneStrategy`. Each top-level tab has its own `rememberDecoratedNavEntries` and `SaveableStateHolder`, so switching tabs never fires `onPop` cleanup on an inactive tab's history.
- **Single call-site rendering**: active pages, outgoing pop exits and tab-crossfade layers all render in **one** `for` loop at **one** `PageLayer` call site keyed by `key(contentKey)` and sorted by `zOrder`. An entry never moves between composable call sites, preventing `SaveableStateProvider` / `ReusableContent` "key was used multiple times" crashes when `onRemembered` runs before `onForgotten` in one apply batch.
- **Continuous stack coordinate (`PageTransitionController.kt`)**: one `Animatable<Float>` (`position`) represents the viewport's position along stack indices (`0` = tab root, `1` = first pushed page, ...). Each page has a fixed `slot` and `delta = slot - position`:
  - `delta == 0` is resting (`translationX = 0`, `scale = 1`, `alpha = 1`).
  - `delta > 0` is a covering card displaced by `delta * width * slideSign`.
  - `delta < 0` is the underlying card parallaxing from 22% width offset and `0.94` scale back to rest, always opaque (alpha 1).
  - Only `{activeLastIndex, floor(position), ceil(position)}` active slots plus visible outgoing records are composed (1 page at rest, 2 during motion), and `position.value` is read only inside `graphicsLayer` draw scopes (and integer-window `derivedStateOf`), so routed page composables do not recompose per frame.
- **Physics and interruption (`PageTransitions.kt`)**: `position` uses a critically damped (`dampingRatio = 1f`) spring with stiffness from M3 Expressive `MotionScheme.fastSpatialSpec`, so `position` never overshoots past a route index or flips covering/underlying roles. Release velocity from predictive gestures is bounded by `omega * distance` (monotonic critically damped step-response bound) and carried into retargets.
- **Predictive back & back handler**: one unconditional `androidx.navigationevent.compose.NavigationBackHandler` is bound 1:1 to `navigationEventState` (`isBackEnabled = backEnabled && navigation.stack.isNotEmpty()`). During `InProgress`, finger `progress` maps linearly onto stack position via a sequential `snapTo` drain loop (never overlapping coroutines). `slideSign` is fixed from `swipeEdge` for the gesture and its release settle (`EDGE_LEFT` slides right in LTR, `EDGE_RIGHT` slides left), so commit and cancel continue in the physical swipe direction. Terminal callbacks guard on latest `backEnabled` so a back arriving after the player disables page back cannot pop underneath the player.
- **Lifecycle and click stability**: the current route's page gets `maxLifecycle = RESUMED` immediately upon becoming current — independent of spring tail convergence — so `dropUnlessResumed` / `rememberResumedNavigation` callbacks on a new page are accepted immediately, mid-push, after cancel and after settle. Non-current/exiting pages are capped at `STARTED` until disposal.
- **Reduced motion & wide screens**: `Animatable` respects `MotionDurationScale` (scale `0` completes instantly and exact-snaps). Wide (`isAtLeastMedium`) screens use non-lateral crossfade. Tab switches cross-dissolve outgoing tab layers over the incoming tab using `defaultEffectsSpec` and snap `position` to the new tab's current stack top.

## Validation

Run the focused host regression suites:

```powershell
.\gradlew.bat :app:testDebugUnitTest -PnoIncrement --tests 'dev.nocturn.app.ui.AppNavigationTest' --tests 'dev.nocturn.app.ui.NavigationStressTest' --tests 'dev.nocturn.app.ui.PredictiveBackPixelsTest' --tests 'dev.nocturn.app.ui.NavigationReducedMotionTest' --tests 'dev.nocturn.app.ui.PlayerSheetTest'
```

These cover rapid navigation and tab replacement, repeated destinations and fresh state after pop, per-tab scroll/saveable restoration across tab switches, predictive cancellation/restart/commit from both edges, cross-edge gesture restart during cancellation, mid-push clicks on new pages, real `performClick` after settle, rapid consecutive back presses, 60-step seeded random interruption storms, disabling page back mid-gesture, `RESUMED` lifecycle convergence, page composition stability during gestures, zero-duration animations and opaque full-coverage pixels. Pixel screenshots are host renders under `app/build/screenshots/`, not device screenshots.

