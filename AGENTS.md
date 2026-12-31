# Repository Guidelines & Specification

Nocturn is a private, offline-first NetEase Cloud Music ecosystem providing a local Node.js service embedded into an Android runtime, a Kotlin Multiplatform (KMP) client library, and an expressive Android client built with Jetpack Compose, Material Design 3 Expressive, and Navigation 3.

---

## 1. Project Structure & Module Organization

- `app/`: Android reference client (`dev.nocturn.app`).
  - `src/main/kotlin/dev/nocturn/app/data`: `MusicRepository` implementation, NetEase JSON normalization, and encrypted session store (`SessionStore`).
  - `src/main/kotlin/dev/nocturn/app/playback`: Media3 `MediaSessionService`, ExoPlayer engine, and Lyricon floating lyrics manager.
  - `src/main/kotlin/dev/nocturn/app/ui`: Jetpack Compose Material 3 Expressive UI layer.
    - `theme/`: Semantic colors (`NocturnDarkColors`, `NocturnLightColors`), Chinese-optimized typography (`NocturnTypography`, `NocturnText`), shape scale (`NocturnShapes`), and `NocturnTheme`.
    - `adaptive/`: Window width classes (`Compact`, `Medium`, `Expanded`), `LocalWindowWidthClass`, and responsive layout helpers.
    - `desktop/`: Expanded/large window layouts (`DesktopScaffold`, `DesktopSidebar`, `DesktopPlayerBar`, `DesktopLyricsPanel`).
    - `components/`: Shared design components (`GlassBars`, `Blur`, `CoverArt`, `SongRow`, `PlaylistCard`, `HeroCard`, `Backdrop`).
    - `screens/`: Feature screens (Home, Library, Player, Playlist, Search, Settings).
    - `state/`: Unidirectional UI state contracts and store holders.
  - `src/test`: Robolectric + Compose UI tests and host-rendered deterministic screenshots in `app/build/screenshots/`.
- `desktop/`: Windows x64 desktop preview (`dev.nocturn.desktop`): Compose Desktop UI, JavaFX Media playback, LocalAPI child-process runtime and self-contained portable packaging. Uses the shared `NowPlayingLayout`, `PlayerControls` and `LyricsView` sources with JVM platform adapters; see `desktop/README.md`.
- `local-api/`: Kotlin Multiplatform (KMP) client.
  - `src/commonMain`: HTTP client, endpoints, operations, data models, and lyrics parsers.
  - `src/androidMain`: Android platform factory.
  - `src/commonTest`: Multiplatform contract tests and parsing tests.
  - `host`: JVM target for running test suites.
- `local-api-android/`: Android lifecycle orchestration for the embedded Node service.
  - `src/main/kotlin`: Android service lifecycle, local token management, and health checks.
  - `src/main/cpp`: JNI bridge and CMake build definitions for the embedded Node runtime.
  - `src/main/res`: Network security configuration enforcing loopback-only traffic.
  - `src/androidTest`: On-device instrumented tests.
- `local-api-node/`: Node.js Mobile service wrapper.
  - `src/`: Allowlisted endpoints, provider adapters (`provider.cjs`, `playlist-tracks.cjs`), and server entrypoints.
  - `test/`: Node test suites (`node:test`).
  - `scripts/`: Bundle and live smoke check tools.
- `scripts/prepare-node-runtime.mjs`: Tooling to download, verify, and unpack the pinned Node.js Mobile runtime for Android.
- `docs/`: In-depth engineering specifications:
  - `API_REFERENCE.md`: Implementation comparison and LocalAPI contracts.
  - `DOCS_REFRESH_2026-11-01.md`: Audit of upstream route additions.
  - `LYRICS_UI.md`: Fluid lyrics rendering, timing clock synchronization, and performance benchmarks.
  - `NAVIGATION.md`: Jetpack Navigation 3 recipes, predictive back gestures, and scene lifecycle.
  - `NODE_RUNTIME.md`: Android Node.js Mobile runtime integration and memory constraints.

---

## 2. Build, Test, and Development Commands

### Toolchain Prerequisites
- **JDK**: JDK 21
- **Node.js**: Node 18+ (LTS)
- **Android SDK**: Compile SDK `37`, Target SDK `36`, Min SDK `28`
- **NDK**: `28.2.13676358`
- **CMake**: `3.22.1`
- **Gradle**: Pin Gradle `9.8.2` with AGP `9.5.0` and Kotlin `2.4.21` (always bump together due to minimum AGP version constraints).

### Root Gradle Commands (PowerShell)
以下为全量校验命令，仅在改动跨模块、涉及公共契约、发布前，或用户明确要求时执行；日常修 Bug / 小改动只运行受影响模块或测试类（见第 6 节）。
```powershell
# Full validation: build debug APK, run host unit tests, and execute Android lint
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug

# Build KMP and Android local-api libraries
.\gradlew.bat :local-api:assemble :local-api-android:assembleDebug

# Run KMP host tests and Android static analysis
.\gradlew.bat :local-api:hostTest :local-api-android:lintDebug

# Run on-device instrumentation tests (requires connected device)
.\gradlew.bat :local-api-android:connectedDebugAndroidTest
```

### Local API Node Commands
From `local-api-node/`:
```powershell
npm.cmd ci
npm.cmd test
npm.cmd run smoke
```
- Tests compile the bundle before testing.
- `npm.cmd start` requires `NOCTURN_API_TOKEN` and an absolute `NOCTURN_DATA_DIR`.
- Live smoke checks require `NOCTURN_REFERENCE_API=https://ncmapi.rpixel.online`.

---

## 3. Coding Style & Naming Conventions

- **Kotlin / C++**: 4-space indentation. PascalCase for class/interface names and file names; camelCase for functions and variables.
- **JavaScript**: 2-space indentation. Single quotes, semicolons, `.mjs` for ESM modules, and explicit `.cjs` for CommonJS adapters.
- **Compose**: PascalCase for `@Composable` functions returning `Unit` or emitting UI; camelCase for composables returning values.
- **Static Analysis**: Android Lint is the authoritative static checker. Zero warnings/errors tolerated in release paths.

---

## 4. Material Design 3 (M3) & Expressive UI/UX Architecture

Nocturn adheres strictly to Google Material Design 3 (M3) and Material 3 Expressive design systems. The interface is engineered to **behave like Material 3**, not merely apply arbitrary rounded corners or pastel colors.

### 4.1 System Hierarchy & Design Philosophy
Treat M3 as a cohesive pipeline:
**User Goal → Information Architecture → Hierarchy → Adaptive Layout → Semantic Tokens → Components → States & Feedback → Motion → Accessibility → Expressive Restraint**

- Custom components must inherit token, state, motion, and accessibility behavior from the platform theme.
- Never "Materialize" a screen by merely adding large corner radii, gradients, or Material Symbols.
- Distinguish primary actions from secondary and destructive actions.

### 4.2 Semantic Theming & Design Tokens (`dev.nocturn.app.ui.theme`)

1. **Color Roles (`Color.kt`)**:
   - **Dark Palette (`NocturnDarkColors`)**: Night background (`#100D14`), Coral primary (`#FFB4A8`), Lime secondary accent (`#CDF56E`), Sky Cyan tertiary accent (`#7BD8FF`), container hierarchy (`surfaceContainerLowest` through `surfaceContainerHighest`).
   - **Light Palette (`NocturnLightColors`)**: CoralDeep primary (`#B02D1C`), warm paper surfaces (`#FFF8F4`).
   - **Dynamic Color (Monet)**: Automatically supported on Android 12+ (API 31+) via `dynamicDarkColorScheme()` / `dynamicLightColorScheme()` when enabled in Settings.
   - **Rule**: Hardcoded hex color literals in UI screens and composables are strictly prohibited. Always consume semantic tokens from `MaterialTheme.colorScheme` (e.g., `surface`, `onSurface`, `surfaceContainer`, `outlineVariant`, `errorContainer`).

2. **Typography Scale (`Type.kt`)**:
   - **Chinese / CJK Optimization**:
     - Uses `CenteredLineHeight` (`LineHeightStyle.Alignment.Center`, `Trim.None`) to ensure vertical optical centering inside chips, buttons, and row items.
     - Drops Latin-specific positive tracking on body and label styles (as CJK characters have inherent side bearings).
     - Tightens letter spacing and increases font weight on display and headline styles.
     - Configures explicit `*Emphasized` variants (`ExtraBold` / `Bold`) for expressive moments.
   - **Ad-hoc Text Styles (`NocturnText`)**:
     - `eyebrow`: All-caps bold Latin badges (e.g., "VIP", "Hi-Res").
     - `chip`: Semi-bold CJK pill labels (e.g., "编辑精选", "12 首歌曲").
     - `numeric`: Monospaced numbers with tabular figures enabled (`fontFeatureSettings = "tnum"`).

3. **Shape Scale (`NocturnShapes`)**:
   - Expressive rounded corner scale: `extraSmall` (10dp), `small` (14dp), `medium` (20dp), `large` (28dp), `largeIncreased` (32dp), `extraLarge` (36dp), `extraLargeIncreased` (44dp), `extraExtraLarge` (52dp).

4. **Expressive Theme Setup (`Theme.kt`)**:
   - Configured via `MaterialExpressiveTheme` with `MotionScheme.expressive()`.
   - Injects `LocalIsDarkTheme` and ensures proper `LocalContentColor` fallbacks over transparent layered backdrops.

### 4.3 Adaptive Layout & Form Factors (`dev.nocturn.app.ui.adaptive`)

Layouts must design for the **available window width** and **platform form factor**:

| Window Width Class | Breakpoint | Shell Presentation | Layout Architecture |
|---|---|---|---|
| **Compact** | `< 600dp` | Bottom `ShortNavigationBar` | Portrait phone layout. Floating/docked `MiniPlayer`, full-screen swipeable `PlayerScreen` sheet overlay. |
| **Medium** | `600dp .. 839dp` | Left `ClientNavigationRail` | Foldables unfolded, small tablets, landscape phones. Bottom centered floating pill `MiniPlayer` (bounded to `760dp` max width). Content area adapts fluidly. |
| **Expanded** | `≥ 840dp` | Mobile: Left `ClientNavigationRail`<br>Windows Desktop: Left `DesktopSidebar` | Tablets & large screens use `ClientNavigationRail` with multi-column/two-pane content layouts (`DesktopScaffold` forced disabled on mobile). Windows forces `DesktopScaffold`: Left expandable sidebar, dynamic center view, right collapsible `DesktopLyricsPanel` inspector, full-width docked `DesktopPlayerBar`. |

- **Adaptive Rules**:
  - Windows platform forces desktop UI (`DesktopScaffold`).
  - Android and other mobile platforms force disable desktop UI (`DesktopScaffold`), preventing high-resolution tablets from being misjudged as desktop workstations.
  - Expanded space on tablets must improve productivity and context (e.g., two-pane lyrics & cover in `PlayerScreen`, multi-column song grids in playlists and albums), utilizing touch-friendly mobile/tablet navigation.
  - Safe insets (`WindowInsets.navigationBars`, `statusBars`) must be respected across all form factors.

### 4.4 Component Selection & Semantics

- **Buttons**:
  - Primary CTA: `Button` (Filled) using `primary` / `onPrimary`. Maximum one primary button per screen region.
  - Secondary / Supporting: `FilledTonalButton` or `OutlinedButton`.
  - Low emphasis / In-row: `TextButton` or `IconButton`.
- **Navigation Controls**:
  - Compact: `ShortNavigationBar` + `ShortNavigationBarItem` (M3 Expressive).
  - Medium: `NavigationRail` + `NavigationRailItem`.
  - Expanded: `DesktopSidebar` with expandable menu items.
  - **Prohibited**: Do NOT use `FilterChip` or generic buttons as primary navigation. Tabs (`PrimaryTabRow` / `SecondaryTabRow`) are strictly for switching parallel sub-views within a screen, not top-level navigation.
- **Lists vs Cards**:
  - Ordinary items (e.g. tracks in playlist or search results) must use flat `SongRow` items with dividers/padding.
  - Do NOT wrap every list item inside an elevated `Card`. Cards (`PlaylistCard`, `HeroCard`) are reserved for structured grouping, albums, playlists, and featured daily banners.
- **Song List Density (`SongListDensity` in `ui/components/SongListDensity.kt`)**:
  - One rhythm for every full-width track list: playlist, album, artist hot songs, daily picks, recent history, liked songs, downloads and search results. `SongRow` reads its metrics from this object — never re-introduce a per-screen "dense/roomy" flag or inline row dp literals.
  - Row: `46 dp` cover, `6 dp` vertical padding (`58 dp` row), `12 dp` inner horizontal padding plus the `8 dp` list inset, so every index lines up on the same `20 dp` gutter as heroes and `SectionHeader`.
  - Leading order: `26 dp` index gutter → `7 dp` gap → cover → `11 dp` gap → text; `2 dp` between title and artist line. The trailing edge carries a single `48 dp` "更多" target. Playlist track lists never render a song duration or an inline like toggle: liking, adding to a playlist, downloading and metadata all live in the shared 更多 sheet (`SongActionsSheet`). `showDuration` is opt-in for the playback queue only, and the downloads page keeps its own management trailing.
  - Columns: `songListColumns()` is width-driven — one row per line until the list offers `SongListDensity.minColumnWidth` (360 dp) per column (`≥ 744 dp` of list width after the navigation rail), then two, with an `8 dp` gutter between paired rows. A narrow or split window therefore never squeezes two columns in, even if its window class says Expanded. Lists emit rows through `LazyListScope.songListItems` so the rhythm, tags and keys cannot drift per screen.
- **Sheets & Feedback**:
  - `PlayerSheetDrag`: Modal draggable sheet for full-screen music player.
  - `PlayerQueueSheet`: Modal bottom sheet for queue management.
  - `SnackbarHost`: Non-intrusive transient feedback with recovery actions (e.g., dismiss or retry).

### 4.5 Motion, Fluid Transitions & Real-Time Lyrics Engine

- **Navigation Transitions (`PageTransitions.kt`, `PageTransitionController.kt`, `AppNavigation.kt`)**:
  - Navigation 3 `SceneState` / `rememberDecoratedNavEntries` with per-tab `SaveableStateHolder` decorators and one single-call-site `key(contentKey)` render loop (never move entries across call sites — avoids `SaveableStateProvider` duplicate-key crashes).
  - Continuous stack-coordinate `position` driven by critically damped (`dampingRatio = 1f`) M3 `fastSpatialSpec` stiffness spring; covering card full-width slide (mirrored in RTL) over 22% parallax + 0.94 underlying scale, alpha 1 (no ghosting). Position read in draw phase only.
  - Predictive back seeks finger progress linearly via sequential `snapTo` and keeps edge `slideSign` through commit/cancel; current route page is `RESUMED` immediately (not gated on spring tail), `NavigationBackHandler` is unconditional and 1:1 with `navigationEventState`.
  - Top-level tab switching: smooth crossfade (`defaultEffectsSpec`); reduced-motion: respect system `MotionDurationScale` (zero-duration instant swaps when animations are disabled). See `docs/NAVIGATION.md`.
- **Accompanist Fluid Lyrics Engine (`docs/LYRICS_UI.md`)**:
  - Fluid scrolling using 560ms fluid curve `CubicBezierEasing(0.22f, 0.12f, 0.2f, 1f)` paired with near-critically damped spring chains (`stiffness = 280f`, `damping = 32f`, `coupling = 0.28f`, `minResponse = 0.50f`). Chain toggles preserve row offsets and ease them to zero.
  - Motion/blur tuning is exposed via `LyricsMotionConfig` (optional trailing `motionConfig` on `KaraokeLyricsView`/`LyricsView`); prefer tuning existing `KaraokeLyricsView` parameters (`scrollAnimationSpec`, `scrollChain`, `blurDelta` in px, `topFade`/`bottomFade`) first.
  - Progressive blur is soft-knee capped (`maxRowBlurRadius`), RenderEffects come from the shared sub-pixel `LyricsBlurCache` (disabled below 0.5 px), and layer outsets scale with active blur instead of a fixed 24 dp.
  - Monotonic clock: Media3 playback sampling (`elapsedRealtimeNanos`) feeds a single Compose highlight clock; sweep position is monotone cubic across syllables.
  - Negative offset prevention: backward seeking, scrubbing, or repeat immediately bypasses the per-line spring chain to eliminate negative-offset row collisions.
- **Glassmorphism & Backdrop Blur (`GlassBars.kt`, `Blur.kt`)**:
  - Android 12+ (API 31+): hardware-accelerated `layerBackdrop` and `RenderEffect` blur (`blurAvailable`).
  - Android 10/11 fallback: elegant translucent tinted surfaces without blur.

### 4.6 Accessibility & Inclusive Design (WCAG 2.1 AA)

- **Touch Targets**: Minimum `48dp × 48dp` for all touchable controls. Visual icons (e.g. 24dp) must be padded to meet the 48dp boundary.
- **Contrast Ratios**: Minimum `4.5:1` for body/label text; minimum `3:1` for large headlines and essential graphical boundaries.
- **Screen Reader Semantics**:
  - Every `IconButton` and image action must supply an explicit `contentDescription` (localized or meaningful string).
  - Purely decorative images must pass `contentDescription = null`.
- **Non-Color State Communication**: Active/selected states must never rely on color alone; use icon changes, badges, container shapes, or bold typography.
- **Dynamic Font Scaling**: Text must use `sp` units and accommodate large scale factors (up to 200%) without clipping or truncation.
- **Tactile Feedback**: Haptics are centralized via `LocalHapticsEnabled` and `rememberHaptics()`, respecting user preference.

### 4.7 M3 Expressive Levers & Restraint

- Keep Nocturn's visual language quiet and compact. Use M3 Expressive selectively, with modest visual button sizes, full touch targets and restrained feedback. Avoid oversized calls to action and bouncy press animations.
- M3 Expressive is applied with intentionality to emotional anchors: the Now Playing player, vinyl/cover rotation, daily recommendation hero cards, and lyrics flow.
- Dense data surfaces, search inputs, settings lists, and form sheets remain calm, clear, and high-contrast.
- **Restraint Rule**: *If everything is expressive, nothing is emphasized.*

### 4.8 Self-Audit Checklist for UI & Code Reviews

Before submitting or approving UI changes, score each category `0` (fail), `1` (needs work), or `2` (ready):
1. **Task Clarity**: Primary goal and action are immediately obvious.
2. **Information Hierarchy**: Semantic grouping with coherent emphasis.
3. **Component Semantics**: Controls match their actual M3 behavior (no fake buttons, no chips as nav).
4. **Token Discipline**: Only semantic tokens used (`colorScheme`, `typography`, `shapes`), zero hardcoded hex colors.
5. **Adaptive Behavior**: Responsive across Compact (<600dp), Medium (600-839dp), and Expanded (≥840dp).
6. **States & Feedback**: Default, pressed, focused, disabled, loading, empty, and error recovery states defined.
7. **Accessibility**: 48dp hit targets, 4.5:1 contrast, `contentDescription`, dynamic text scaling, reduced motion.
8. **Expressive Restraint**: Expressive flourishes do not distract from readability or usability.

*Any score of `0` in Component Semantics, States & Feedback, or Accessibility blocks PR merge.*

---

## 5. API Documentation & Contract Updates

Use the deployed Docs (`https://ncmapi.rpixel.online/docs/`) and `home.md`, together with installed provider source. Read `docs/API_REFERENCE.md` and `docs/DOCS_REFRESH_2026-11-01.md` before extending LocalAPI.
- Preserve previous Docs snapshots before refreshing; record fetch time, content hash, and service version under ignored `build/reference/`.
- Verify npm modules independently: matching `/inner/version` does not guarantee matching modules. Pin exact reviewed commits or releases.
- Add routes simultaneously across Node's `src/endpoints.mjs`, `src/provider.cjs`, Kotlin's `LocalApiEndpoint`, operations, contract tests, and documentation.
- Preserve parameter allowlists, bounded batches, and string transport for 64-bit IDs.
- Music playlist edits MUST use `playlist-tracks.cjs`. Preserve its single submission, flat business result, and code 512 without retry.

---

## 6. Testing Guidelines

- **按改动范围测试（默认）**：非必要不跑全量测试、全量构建或全量 lint。只执行与本次改动直接相关的模块、任务或测试类，避免耗时；例如仅改歌词渲染时运行 `:lyrics-ui:jvmTest` 及受影响的 `:desktop:test --tests "*DesktopLyricsTest"`、`:app:testDebugUnitTest --tests "dev.nocturn.app.ui.Lyrics*"`，仅改 Node 某个适配器时只跑对应测试文件。
- **何时才全量**：仅当改动跨越多个模块、触及共享契约 / 公共 API、属于发布前检查，或用户明确要求时才跑完整测试、`assembleDebug` 和 lint。不要为了“保险”顺手执行与改动无关的任务。
- **验证汇报**：完成说明中只列实际执行过的测试与结果；未执行的测试不要暗示已通过。
- **Frameworks**: `kotlin.test`, Ktor `MockEngine`, coroutine `runTest`, Node `node:test`, AndroidJUnit4, and Robolectric + Compose UI tests.
- **Naming**: Kotlin suites `*Test.kt`, Node suites `*.test.mjs`, test methods named after observable behavior.
- **UI Screen Testing**: Compose tests render every screen with deterministic `PreviewData`. Host screenshots are saved to `app/build/screenshots/` (host renders, not device screenshots).
- **Determinism**: Offline suites must remain 100% deterministic. Smoke checks add timestamps to prevent upstream cache poisoning. Direct module calls bypass upstream caching.

---

## 7. Commit & Pull Request Guidelines

- Use concise imperative subjects, optionally scoped: e.g., `feat(ui): add desktop lyrics panel`, `fix(api): preserve unlike semantics`.
- PR descriptions must explain behavioral changes, link issues, detail validation steps, and update affected documentation.

### 7.1 Android Release Workflow

Publish each completed fix or feature by pushing it to `main` after validation:

- **Fix**: Keep `app/version.properties` as-is. GitHub Actions publishes the commit with the next `+fixN` suffix for the current base version, such as `v0.1.122+fix1`.
- **Feature**: Run `.\build.bat bump` once to increment the patch version and `versionCode` in `app/version.properties` (for example, `0.1.122` → `0.1.123`). Commit the version change and release notes with the feature before publishing.

Configure the same release keystore locally and in GitHub Actions to support in-place updates. Put the following settings in the ignored root `keystore.properties` or set them as environment variables. On Windows, use forward slashes in the keystore path.

```properties
NOCTURN_RELEASE_STORE_FILE=C:/path/to/nocturn-release.jks
NOCTURN_RELEASE_STORE_PASSWORD=<keystore password>
NOCTURN_RELEASE_KEY_ALIAS=<private key alias>
NOCTURN_RELEASE_KEY_PASSWORD=<private key password>
```

Add `NOCTURN_RELEASE_KEYSTORE_BASE64`, `NOCTURN_RELEASE_STORE_PASSWORD`, `NOCTURN_RELEASE_KEY_ALIAS`, and `NOCTURN_RELEASE_KEY_PASSWORD` as GitHub Actions repository secrets. On Windows, send the keystore directly to GitHub CLI without printing the encoded content.

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes('C:/path/to/nocturn-release.jks')) | gh secret set NOCTURN_RELEASE_KEYSTORE_BASE64
```

Before publishing, verify the APK's signing certificate with `apksigner verify --print-certs` and compare its SHA-256 digest to the intended signing key.

1. Run `.\build.bat` for Debug APKs or `.\build.bat release` for signed Release APKs. Both use the checked-in version by default. To prepare a new release version, run `.\build.bat bump`. This increments `versionCode` and the `versionName` patch number once in `app/version.properties` without building APKs.
2. Write user-facing update notes in `docs/releases/v<versionName>.md`, such as `docs/releases/v0.1.122.md`. Summarize notable features, fixes, and any applicable upgrade steps. Commit the notes and `app/version.properties` together so CI reads both from the same revision.
3. Merge the release commit into `main` or run **Build & Release** manually on the intended revision. CI publishes a new base version under `v<versionName>`. Further commits with the same base version get SemVer build metadata `+fix1`, `+fix2`, and so on in the tag and APK version name. A rerun for the same commit reuses its tag. The existing tags and Android `versionCode` stay unchanged. For a fix release, name the notes file after its tag, for example `docs/releases/v0.1.122+fix1.md`. CI includes the matching Markdown file alongside the generated notes. Docs-only changes require a manual run to publish.
4. After a successful release from `main`, the cleanup job removes the published notes file from `main` if it still matches the published revision. Verify that the GitHub Release shows the expected tag, APKs, and written update notes.

### 7.2 Release Notes Format (`docs/releases/`)

`docs/releases/v<versionName>.md`（修复发布为 `v<versionName>+fixN.md`）是面向用户的简明发布说明，不是提交日志、代码审查摘要或技术文档。

**分组与格式**

- 常规版本从 `## 更新内容` 开始，用 `###` 按变更大类分组，优先使用 `### UI与交互`、`### 功能与体验`、`### 修复与稳定性` 这类覆盖全篇的标题。所有页面布局、视觉、动画、徽标和控件交互的改动都统一放在 `### UI与交互`，不要再按「歌单」「我的」或单个页面拆节。
- 安卓与 Windows 桌面预览版都有重要差异时，可按 `## 安卓与平板`、`## Windows x64 桌面预览版` 分平台。单点小修复用一段简短说明或几条列表即可，不必勉强分节。
- 只有需要用户操作或可能影响数据、兼容性时才加 `## 升级说明`，否则省略。

```markdown
## 更新内容

### UI与交互

- <用户会看到或感受到的变化。>

### 功能与体验

- <新能力、行为变化或用户可感知的修复。>
```

**写法与篇幅**

- 用简洁自然的简体中文，从用户视角说明“更新了什么”和“对使用有什么影响”。页面、按钮和模式名称与界面一致，界面标签用「」，`ExoPlayer`、`Windows x64`、`VIP`、`SVIP` 等专有名称保留原写法。
- 只写结论和必要的适用条件。每条聚焦一件事，一般 1–2 句；每个大类只留最重要的几条，整篇通常不超过约 10 条。次要改动合并或省略，不按文件、提交逐项罗列。
- 不写内部实现、技术参数、类名、函数名、接口名、状态码、排查过程、测试细节或构建日志；不写空泛夸张和没有依据的承诺，尚未实现或未验证的能力不得写入。完整技术细节留在提交说明和工程文档。
- 修复条目直接说明原来的用户可见问题和现在的表现；Windows 共享的改动也应在对应平台说明中体现。

**升级与附件**

- 升级说明只写用户需要做的事，或可能受影响的登录状态、本地数据和设置，例如覆盖安装、重新登录、权限、备份恢复；没有适用内容时整节省略。
- 附件说明必须与本次 CI 实际产物一致。未提供 Windows 安装包时不要写成已附上，需要时沿用「本页附件为 Android APK，Windows 免安装版按 `desktop/README.md` 的说明构建」。
- 不写账号信息、本机路径或调试信息。

**落盘与提交前核对**

- 基础版本说明与 `app/version.properties` 的版本变更放在同一提交；修复发布按 CI 将使用的完整标签命名。名称必须与版本号或标签一致，否则发布时不会带上对应说明。
- 提交前对照未发布的代码、资源和文档核对关键事实，但不要照抄提交标题或逐项转述实现；也不要因只改文档而声称已完成构建验证。

---

## 8. Security & Runtime Constraints

- Enforce loopback-only binding (`127.0.0.1`), bearer token authentication, parameter allowlists, and credential redaction.
- Align Kotlin and Node route contracts strictly.
- Never commit user credentials, generated bundles, native binaries, or cache artifacts.
- Embedded Node runtime starts once per Android process and supports 4 KB memory pages only.
- Do not claim on-device hardware validation without actual execution.
