# Development

The [contributing guide](../../CONTRIBUTING.md) covers the commit and pull request conventions and CI. This page covers the app's build, its tests, Android Studio, its code conventions, running each platform, the checks on a TV and snapshot builds.

## Build and test

Use JDK 21, the Android SDK with API 37.1 and the checked-in Gradle wrapper. The app's build lives in `app/`; run every command on this page from there. Point the build at the SDK by setting `ANDROID_HOME` (or `ANDROID_SDK_ROOT`), as CI does, or by writing `sdk.dir=/path/to/sdk` in the ignored `local.properties` file. Then build and test:

```sh
./gradlew :core:allTests :ui:jvmTest :ui:testAndroidHostTest :androidApp:lintDebug :androidApp:assembleRelease :androidApp:testDebugScreenshotTestDefaultTestSuite
```

`:core:allTests` runs the data layer's tests on the JVM, Android, Linux, js and wasm (on Node); Apple targets run theirs only on a Mac. The UI's common tests run on the JVM and as Android host tests. Before a change to common code, also compile the Native tests, which reject what the JVM accepts (commas or parentheses in backtick test names, JVM-only APIs):

```sh
./gradlew :core:compileTestKotlinLinuxX64 :core:compileKotlinLinuxArm64
```

Unit tests cover the API client, catalog and guide mapping, the server connection's bootstrap backoff and server changes, the playback session lifecycle, cache, settings, the Apple TV's settings storage and its move out of Caches (`tvosTest`, which only macOS runs), captions, remote-control key mapping, the launch and focus decisions, channel re-resolution, the preview's rest timers and network cancellation. Server interactions run against Ktor's `MockEngine` in common code on every target, and against MockWebServer on the JVM where a real socket matters, so no server is needed. Screen tests in `ui`'s `jvmTest` drive the composables with Compose's ui-test (`runSkikoComposeUiTest`), pressing keys and finding nodes by semantics on a virtual clock. `RenderSmokeTest` draws the guide, settings, the settings lock page, the player's info bar and its channel list headless at TV size and writes them to `ui/build/screenshots`.

`AppKeyFuzzTest` and `AppJourneyTest` run the whole app, paired through a pairing link to `FakeServer`, a server on loopback with a lineup, a day of guide, a movie and a show library and a few recordings, whose streams go nowhere. `AppDriver` presses the remote's keys and reads what they left focused. Keys go through the scene as a window sends them, so an open popup, menu or sheet takes them first, and an Escape, or a Back, that nothing took is a back event; a held key repeats. Each test starts the app in the desktop layout or, with the `sofaking.tv` system property, the TV layout, and leaves libVLC out without looking for it, so the player shows its failure card.

`AppJourneyTest` walks the focus items of the [checks on a TV](#test-on-a-tv) key by key: the guide's Back ladder, Info and a held OK on a cell and on the chips, the Library tab and a card's page, a card's menu, the empty DVR tab, Menu into a guide whose filter has no channels, Settings, and Down from the guide's chips on a desktop. `MultiviewPickerJourneyTest` walks the Multiview picker: it stops at four ticked channels, Watch stays off and Right leaves the list alone until two are ticked, Search narrows the list, and OK on a match starts its pane. Each step names where focus must land; a failure's screen and semantics tree go to `ui/build/journeys`.

`AppKeyFuzzTest` presses 300 random remote keys, weighted toward the D-pad, once in each layout. It fails when a key throws, focus is lost for more than 3 seconds, or the app holds more than one playback session, live or library, and names the seed and the last keys pressed; the screen and its semantics tree go to `ui/build/fuzz/desktop` or `ui/build/fuzz/tv`, beside a trace of every key and what it left focused. Replay a failure or run a longer soak with the seed and the number of keys, or press a fixed list of keys by the names the trace uses:

```sh
SOFAKING_FUZZ_SEED=7 SOFAKING_FUZZ_STEPS=2000 ./gradlew :ui:jvmTest --tests 'dev.jamesrich.sofaking.AppKeyFuzzTest' --rerun
SOFAKING_FUZZ_KEYS=Down,Back,Down,Up ./gradlew :ui:jvmTest --tests 'dev.jamesrich.sofaking.AppKeyFuzzTest.random remote*' --rerun
```

The screenshot tests are Google's [Compose Preview Screenshot Testing](https://developer.android.com/studio/preview/compose-screenshot-testing-with-testsuites), run as the `androidApp` module's `screenshotTest` test suite. `androidApp/src/screenshotTest` holds `@PreviewTest` previews of the guide, a program's details, the player's info bar, the live and library player bars and icons, Now playing, the Library tab, a show's page and Settings, on a 1080p TV and a phone, and the [design system](design-system.md)'s tokens and components on one page in each scheme; the screens and their sample data are in `ui`'s `androidMain` (`dev.jamesrich.sofaking.previews`), on a clock stopped at one evening in UTC. Android Studio shows them as previews. `:androidApp:testDebugScreenshotTestDefaultTestSuite` renders them with the Android layout library on the JVM and fails on a pixel that differs from the reference images in `androidApp/src/screenshotTestDefaultDebug/reference`; its report, with the differences, is in `androidApp/build/reports/tests/testDebugScreenshotTestDefaultTestSuite`. CI's Linux job compares against the references and never rewrites one on its own. After an intended change to how a screen looks, the references need to be written again and committed with the change. A Mac renders some screens differently, and CI compares on Linux, so take the Linux renders:

- Label the pull request `screenshots`, and CI commits fresh Linux renders to the branch (same-repository branches only).
- Or, after a failed comparison on any branch, including a fork's, run `scripts/take-references.sh <run-id>` from `app/`, which copies the run's `reports-linux` renders into `androidApp/src/screenshotTestDefaultDebug/reference/`.
- On a Linux machine, `./gradlew :androidApp:updateDebugScreenshotTestDefaultTestSuite` writes them directly.

Look at each image before committing it.

To look at the TV layout without a TV, run the desktop app with `./gradlew :ui:run -Psofaking.tv=true`; the keyboard's arrows, Enter and Escape are the remote's.

### TV emulator monkey

[`tv-monkey.yml`](../../.github/workflows/tv-monkey.yml) runs [`scripts/tv-monkey.py`](../scripts/tv-monkey.py) every night in a headless Android TV 36 emulator on a GitHub runner. The script starts the server's installed distribution through [`scripts/fixture_server.py`](../scripts/fixture_server.py), with eight fixture channels (one HLS, seven endless MPEG-TS streams of a clip FFmpeg makes, sent at the clip's pace), six hours of guide with the categories, team games and repeats On later, Record team and More airings read, a short fixture show and the 84 fixture movies. It pairs the debug app through a `sofaking://pair` link to `10.0.2.2`, waits for the guide's preview to open a session, runs the [Maestro](https://maestro.dev) flows in [`maestro/`](../maestro) (below), then presses 1,500 random remote keys a quarter second apart, weighted as `AppKeyFuzzTest` weighs them, through `monkey` key scripts of 25 keys. Back on the Live tab leaves the app, as it should, so the app is brought back to the front before each script; the summary counts how often. It fails when a flow fails, when the app crashes or stops responding, or when a playback session is still open once the app is behind the home screen. A debuggable build turns StrictMode on with logging only, so the job's summary counts the violations and `strictmode.txt` lists them; the artifact also holds the logcat, the server log, the key scripts and the last screen. Replay a run from the Actions tab with its key count and seed, or locally against a booted emulator, with the server's distribution and the debug APK built:

```sh
SOFAKING_MONKEY_SEED=1234 python3 scripts/tv-monkey.py --apk androidApp/build/outputs/apk/debug/androidApp-debug.apk --flows maestro --out build/tv-monkey
```

For the monkey, the fixture server also adds a library holding a short show of two 20-second episodes, and the Movies library of `--movies`, whose first movie, Amber Road, has a 30-second trailer, two actors with roles and a collection with the third movie, Amber Sky. The script gives each flow those two movies' ids as `${FIRST_MOVIE}` and `${SECOND_MOVIE}`, for `openLink: "sofaking://item/${FIRST_MOVIE}"`. The flows run in name order on the freshly paired app, each a short script of remote keys and what should then be on screen: `guide.yaml` leaves a player the guide's rest (Settings → Live TV → Open focused channel automatically) may already have opened, waits for the rest to open the next channel full screen and comes back to the guide with Back; `guide_captions.yaml` turns captions on in Settings, opens the HLS channel by its link and waits for the clip's CEA-608 captions, then turns them off again; `guide_more_airings.yaml` opens a Classics program's details and its More airings list; `guide_on_later.yaml` opens On later and finds a program under each of Movies, Sports, Kids and Premieres; `item_cast.yaml` opens Amber Road's page, finds its cast cards with their roles and searches for an actor from a card; `item_collection.yaml` finds the Amber Collection's other movie on the page, opens it, and narrows the Movies grid to the collection with its menu; `item_trailer.yaml` plays the page's trailer from the Trailer button and returns to the page with Back; `library_player_keys.yaml` checks that Play/Pause and Rewind leave the library player's bar down, with Paused and the step badge showing; `library_up_next.yaml` plays the first episode to its end and takes Up next to the second. `multiview.yaml` opens Multiview on one channel, ticks a second, which must start a pane of its own, and moves the sound between the two with both still up. `player_ad_break.yaml` sets During ads to Logo, muted, tunes the marked first channel, whose breaks the monkey serves a minute apart, and waits for the break screen to come up and clear; `player_stream_card.yaml` opens the HLS channel, walks the bar's buttons to Stream info and finds the card's Audio out line and the server's health line; `search.yaml` searches for Sofa Sports from the header, finds it On now and its programs On later, watches it from the first result's sheet and comes back to the results and then the tab with Back; `settings_surround.yaml` plays the surround sound test in Settings → Playback and stops it. A flow named `library_` starts with the first episode playing, which the script opens through a `sofaking://vod` link. Each flow's Maestro report, output and a screenshot of a failure are in the artifact. `--flows` needs the [Maestro CLI](https://docs.maestro.dev) on the `PATH`; the workflow pins its release. Match flows by the text on screen or by a test tag (`id:`, which the Android app exposes as a resource id), and wait with `extendedWaitUntil` rather than a fixed pause, since the emulator's speed varies.

For a check by hand in an emulator or simulator, run `scripts/fixture_server.py --out build/fixture` and connect the app to the address and token it writes to `server.env` (from an Android emulator, use `10.0.2.2` for the host). With `--shows` it also serves a TV shows library of four six-minute episodes that share a theme, about 10 to 55 seconds in, and end credits, the last 30 seconds, each with English subtitles beside it and a summary that gives it away, and waits until the server has found the intros and credits and made the scrub thumbnails: for Skip intro, Skip credits, Up next, the subtitle settings and timing, Hide spoilers and scrubbing. That needs an FFmpeg built with Chromaprint, which the script checks for. With `--movies` it serves a Movies library of 84 titles from # and A to Z, each with two of three genres, the first (Amber Road) with a trailer and a featurette, for the letter jump, More like this and Extras. With `--music` it serves a Music library of Fixture Band's two albums (First Light with a `cover.png`, Night Shift with its cover inside its songs) and the compilation Fixture Hits with no cover, seven 15-second FLAC songs of a tone each, for Now playing, the mini player, the queue and playing on behind the app. `--quiet` silences the channels' tone, for a simulator that plays through the Mac's speakers. The first channel, News Now, is a live HLS playlist of 2-second segments (a sliding 20-second window of the looped clip, no end tag) with a program date time on its first segment, and in every window that overlaps a 30-second break at the start of each four minutes of wall clock, a standard ad mark (`EXT-X-DATERANGE` of the app's ad class) and the same break's `EXT-X-CUE-OUT` and `EXT-X-CUE-IN`, so a player that stays tuned sees the break begin and end; `--mark-every SECONDS` moves the breaks closer; it is for the break screen's checks and the monkeys. `python3 -I -m unittest discover -s scripts -p 'test_*.py'` in `app/` tests its playlist.

### Phone touch tests

[`phone-tests.yml`](../../.github/workflows/phone-tests.yml) runs the debug app's instrumented tests in [`androidApp/src/androidTest`](../androidApp/src/androidTest) every night in a headless Android 36 phone emulator, against the same fixture server, which the emulator reaches at `10.0.2.2`. Each test pairs the app through a `sofaking://pair` link, drives it with UI Automator and checks what it did through the server's API. `pictureInPicture` plays Sofa Sports, goes to the Home screen, which must shrink the player into picture-in-picture still playing, and brings it back full screen. `predictiveBack` lets go of a back swipe at the screen's edge, which must leave the player as it was, then carries one through, which must return to the guide and close the channel. `rotation` turns the phone while a channel plays and checks that the app holds one session. `walkWithRandomTouches` makes 300 weighted random taps, swipes, back swipes, long presses, turns and trips to the Home screen. After each test the app closes, which must release every session; a crash fails the run. Android Test Orchestrator runs each test in its own instrumentation with the app's data cleared, so a walk that changes settings cannot break the tests after it. The artifact holds the test report, the logcat (with the walk's seed) and the server log. Replay a walk from the Actions tab with its step count and seed, or locally against a booted phone emulator with the fixture server running:

```sh
python3 scripts/fixture_server.py --out build/phone-tests &
./gradlew :androidApp:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.sofakingServer=http://10.0.2.2:PORT \
  -Pandroid.testInstrumentationRunnerArguments.sofakingToken=TOKEN \
  -Pandroid.testInstrumentationRunnerArguments.sofakingWalkSeed=1234
```

with the port and token from `build/phone-tests/server.env`. Without the server's address the tests skip.

### Desktop monkey

[`desktop-monkey.yml`](../../.github/workflows/desktop-monkey.yml) runs [`scripts/desktop-monkey.py`](../scripts/desktop-monkey.py) every night on a GitHub runner: the desktop app's distribution (`:ui:createDistributable`) in an Xvfb display under a session bus from `dbus-run-session`, so the app registers its MPRIS media session as it does on a desktop, paired by a settings file written before it starts, against the same fixture server, with libVLC playing the channels into ALSA's null device. It presses 1,000 random keys 150 ms apart through xdotool, weighted as `AppKeyFuzzTest` weighs the remote's, with a held Return now and then. Before the keys, `--break-check` (which the workflow passes) starts the app on News Now with During ads on Logo, muted, written to the settings file, against a fixture server whose breaks come every minute. It reads the app's `break screen up` and `break screen down` log lines. The screen must come up 15 seconds after a mark's start (the desktop's placement behind the live edge, 10 more allowed) and clear 15 seconds after its end, and Back during the next break must clear it until that break ends (OK would open the channel list there, since the player's bar stays up in that display). The summary gives the offsets from the mark, and the artifact holds a screenshot at each edge. Then it closes the window the way a window manager's close button does. It fails when the app exits, logs an uncaught exception or an unhandled failure, draws two blank screens in a row, does not register its MPRIS media session on the bus, or does not quit and release its session when its window closes. The summary counts Compose's warnings about focus requests made before their target was placed. A JVM that will not quit prints its threads to `app.log`, which the artifact keeps with the server log, the keys and the last screen. Replay a run from the Actions tab with its key count and seed, or locally with Xvfb, xdotool, ImageMagick, python-xlib, libVLC, FFmpeg and both distributions built:

```sh
SOFAKING_DESKTOP_MONKEY_SEED=1234 python3 scripts/desktop-monkey.py --break-check --out build/desktop-monkey
```

### Apple TV remote tests

`appleApp/SofaKingTVUITests` drives the Apple TV app with the Siri Remote (`XCUIRemote`) in a tvOS simulator, against the same fixture server, and checks what the remote did through the server's API. `testPlayerTransportMenu` plays Sofa Sports from the list, presses Record in the player's transport bar until the DVR holds the recording, switches to Movies through Channels › All channels, and leaves with Menu, which must release the session. `testDownChangesChannelWithTheBarHidden` presses Down with the transport bar hidden, which must open a session for the next channel. `testUpWithTheBarShowingKeepsTheSession` and `testHoldingSelectOnABarButtonKeepsTheSession` check that Up with the bar showing and a held Select on a bar button leave the channel and its session as they were. `testMenuLeavesAPlayerThatIsStillLoading` presses Menu before the picture plays, which must leave the player and release its session. `testTabs` moves along the tab bar, into each tab and back. `testStartOnDvr` opens DVR, goes on to Settings and ends the app, whose next start must reopen DVR, then moves along the tab bar. `testKeyboardWithRandomKeys` presses 120 random arrows, Select and Play/Pause on the Server address keyboard, which reopens whenever it closes (`SOFAKING_KEYBOARD_KEYS` sets how many), and `testPlayPauseOnSettingsFields` presses Play/Pause on each of Settings' text fields. Each fails if the app stops. `testWalkWithRandomKeys` presses 200 weighted random buttons (`SOFAKING_WALK_KEYS` sets how many), brings the app back when Menu leaves it, fails if the app stops, and checks that the session is released once the app is in the background. A failure's message holds what had focus and the element tree. CI's `apple-tv` job runs them after building the Apple TV host, tries a failed test once more (`-retry-tests-on-failure`), and runs shorter walks on a pull request: 60 keys on the keyboard and 100 in `testWalkWithRandomKeys`. On a Mac, with the server's distribution built and FFmpeg installed, start the fixture server and pass its address to the test runner; without it the tests skip:

```sh
python3 scripts/fixture_server.py --out build/tvos-ui &
set -a; . build/tvos-ui/server.env; set +a
cd appleApp && xcodegen
TEST_RUNNER_SOFAKING_SERVER=$SOFAKING_SERVER TEST_RUNNER_SOFAKING_TOKEN=$SOFAKING_TOKEN TEST_RUNNER_SOFAKING_WALK_SEED=1234 \
  xcodebuild -project SofaKing.xcodeproj -scheme SofaKingTV -destination 'platform=tvOS Simulator,name=Apple TV' CODE_SIGNING_ALLOWED=NO test
```

### iOS touch tests

`appleApp/SofaKingUITests` drives the SwiftUI iPhone app by touch in a simulator, in portrait, against the fixture server (`scripts/fixture_server.py`). The debug app takes `-serverUrl`, `-apiToken` and `-muted YES` as launch arguments, so a test saves its server and mutes the player without typing, and the views carry accessibility identifiers (`channel-list`, `channel-<name>`, `player-close`, `settings-about`). `testPlayChannel` taps Sofa Sports in the channel list and checks that the session opens and is released once the app is behind the home screen; `testOpenAbout` scrolls Settings to its About section, whose version line reads a resource file, and checks that the app keeps running; `testPlayerMenuKeepsTheSearchKeyboardAway` taps Sofa Sports while the channel search's keyboard is up, opens the player's menu and checks that the keyboard stays away; `testWalkWithRandomTouches` makes 150 weighted random touches against the same server (taps anywhere and on buttons, swipes across the middle of the screen, the back swipe from the left edge and long presses), seeded so `SOFAKING_WALK_SEED` replays a walk, brings the app back when a touch leaves it, declines the keyboard's Enable Dictation? alert, fails if the app stops, and checks that the session is released behind the home screen. Both tests that leave the app press Home until it is behind the home screen, since a system alert over the app takes a Home press for itself. CI's `apple` job runs all four after building the app, with a 60-touch walk on a pull request (`SOFAKING_WALK_STEPS`, 150 by default); run the CI workflow by hand from the Actions tab with a failed walk's seed as `walk_seed` to replay it there. A replay draws the same touches, but a tap on a button picks from the buttons on screen at that moment, so it follows the first walk only while the screens match; the failed run's screen recording is the surer record. `testBreakScreen` watches a real channel on the server the simulator is already paired with, for `SOFAKING_BREAK_MINUTES` (10 by default), and logs each time the break screen comes and goes with a screenshot at each edge; it runs only when `SOFAKING_BREAK_CHANNEL` names the channel:

```sh
cd appleApp && xcodegen
TEST_RUNNER_SOFAKING_SERVER=$SOFAKING_SERVER TEST_RUNNER_SOFAKING_TOKEN=$SOFAKING_TOKEN xcodebuild -project SofaKing.xcodeproj -scheme SofaKing \
  -destination 'platform=iOS Simulator,name=iPhone 17' CODE_SIGNING_ALLOWED=NO test
TEST_RUNNER_SOFAKING_BREAK_CHANNEL='CSI' xcodebuild -project SofaKing.xcodeproj -scheme SofaKing \
  -destination 'platform=iOS Simulator,name=iPhone 17' CODE_SIGNING_ALLOWED=NO -only-testing:SofaKingUITests/TouchTests/testBreakScreen test
```

### Web key fuzz

[`scripts/web-fuzz.py`](../scripts/web-fuzz.py) serves the production web build to a headless browser through [Playwright for Python](https://playwright.dev/python/), with the page paired to the same fixture server, and presses 400 random keys 150 ms apart, weighted as `AppKeyFuzzTest` weighs the remote's. It fails when the page keeps the focus on its body (the app then takes no keys until a click), on an uncaught error, a console error (but the policy refusing an address other than the page's own, which Backspace in Settings' Address field and Save lead to), a failed request (but the 404 for a new device's preferences, the 410 for a released session's media and a 401 once Backspace in Settings' API token field and Save leave a token the server refuses, which the page must meet with "This device is signed out"), a crashed page, or two blank screens in a row; the summary also counts the sessions left open after the page closed. The Linux CI job runs it with the server serving the build at `/app/` (the keys include Tab and Backspace) in Google Chrome, which plays the fixture's H.264 where Playwright's own Chromium does not, and uploads the console, server log, keys and last screen when it fails. Locally, with the server's distribution, FFmpeg, Playwright and the web build (below):

```sh
SOFAKING_WEB_FUZZ_SEED=1234 python3 scripts/web-fuzz.py --channel chrome --served --dist web/dist --out build/web-fuzz
```

`--served` has the server serve the build at `/app/` (`SOFA_WEB_DIR`); without it a static server on another origin does, through CORS.

### Web app

`web/` is the browser app: TypeScript and hls.js, bundled by esbuild, on `core`'s JS library. Build the library first, then the app; the Node version CI uses is in [dependencies](dependencies.md#node):

```sh
./gradlew :core:jsBrowserProductionLibraryDistribution
cd web && npm ci && npm run build && npm test
```

`npm run build` type-checks and writes `web/dist` with hashed bundle names; `npm test` compiles `src/**/*.test.ts` and runs them with `node --test`. `npm run dev` serves a watched build at `http://localhost:8000/`; it is another origin than the server, so start the server with `SOFA_CORS_ORIGINS=http://localhost:8000`. The library is `core/build/dist/js/productionLibrary/sofa-king-core.mjs` with its `.d.mts`, which esbuild and `tsc` resolve as `@sofaking/core`. A new call for the page goes in `core/src/jsMain` (`@JsExport`, `Promise`s, no `Long`) and then in `web/src`.

## Android Studio

Open the repository root, not `app/`. The root `settings.gradle.kts` imports the app, the server and the contract as one composite build named `sofa-king-monorepo`, and the root `gradle.properties` holds the Gradle settings the IDE's sync uses. Use an Android Studio release that supports the catalog's `agp` version, with its bundled Kotlin Multiplatform plugin enabled, and the SDK set as above. A preview `agp` (an alpha or beta) syncs only in the Android Studio Canary or Beta built with it; a stable Studio stops at the last stable plugin, and a nightly expects a plugin preview that Google Maven may not have published yet. Either refuses the sync with "The project is using an incompatible version" (or "incompatible preview version") of the Android Gradle plugin, under Gradle Sync issues in the Build window. To see which plugin a Studio build accepts, read `buildVersion` in `com/android/version.properties` inside the app's `plugins/android/lib/libagp-version.jar`.

- **Gradle JDK.** The Gradle daemon runs on JDK 21, which `gradle/gradle-daemon-jvm.properties` asks for; Gradle downloads one if the machine has none. If Settings → Build, Execution, Deployment → Build Tools → Gradle offers a Gradle JDK, pick a JDK 21 (Studio's own `jbr-21` will do).
- **Run.** After the first sync, Studio adds an `androidApp` configuration; run it on a TV, a phone or an emulator. The `.run/` folder adds **Desktop**, which runs `:ui:run`. iOS and Apple TV run from Xcode, as the next section says.
- **Previews.** Compose previews in `androidApp` need its unit tests enabled with Android resources; `androidApp/build.gradle.kts` keeps both, and the sync fails without them.

When a sync fails, read the error in the Build window's Sync tab; Studio's `idea.log` keeps only "Unknown cause". Most sync failures also show from the command line, because a sync registers every task, so run `./gradlew tasks --all` from the repository root. `org.gradle.tooling.parallel` stays off in every `gradle.properties`. With it on, Studio builds each project's model on its own thread, and the Kotlin plugin's web setup creates tasks in every project from whichever thread gets there first, so the sync failed with a `ConcurrentModificationException` while creating `:app:core:jsTest`, `:app:ui:jvmTest` or `:app:rootPackageJson`. If the Project view lists modules with a `~1` suffix, or the sync reports `Resolved source set not found` for `androidMain`, Studio still holds modules from an older import: quit Studio, delete the project's folder under `~/Library/Caches/Google/AndroidStudio<version>/projects/`, reopen the repository root and sync again.

## Code

The constraints are in [AGENTS.md](../AGENTS.md), the code's layout in [architecture](architecture.md) and the formatting and detekt rules in [CONTRIBUTING](../../CONTRIBUTING.md#formatting-and-static-analysis). Every Kotlin compile fails on a compiler warning (`sofaking.warningsAsErrors` in `gradle.properties`): fix it or opt in to the API it names.

## Run each platform

| Platform | Command | Needs |
| --- | --- | --- |
| Android TV, Google TV, phones | `./gradlew :androidApp:assembleRelease`, then sideload `androidApp/build/outputs/apk/release/androidApp-release.apk` | `adb` |
| Desktop | `./gradlew :ui:run`; `:ui:packageDistributionForCurrentOS` builds a `.deb`, `.dmg` or `.msi` under `ui/build/compose/binaries/main/` | VLC 3 installed for playback |
| Web | `cd web && npm ci && npm run dev` after `./gradlew :core:jsBrowserProductionLibraryDistribution`; see [web app](#web-app) | The page's origin allowed by the server (`SOFA_CORS_ORIGINS=http://localhost:8000`); HLS streams |
| iPhone, iPad | On a Mac: `cd appleApp && xcodegen && open SofaKing.xcodeproj`, then run the SofaKing scheme | Xcode, XcodeGen; HLS streams |
| Apple TV | The same project: run the SofaKingTV scheme | Xcode, XcodeGen; HLS streams |

The iOS and tvOS frameworks link only on macOS. Every other target, including `core`'s iOS klibs, builds on Linux.

The Swift apps take their version from the catalog's `sofaking` through `tools/version-xcconfig.sh`, declare the Entertainment App Store category and no non-exempt encryption in `project.yml`. Each has an `Assets.xcassets` with the app icon (`AppIcon.appiconset` on iOS; the layered `AppIcon.brandassets` with Top Shelf images on tvOS), the amber accent color and the launch color, which `project.yml` names through `ASSETCATALOG_COMPILER_APPICON_NAME` and `ASSETCATALOG_COMPILER_GLOBAL_ACCENT_COLOR_NAME`.

## Test on a TV

The journeys and the fuzz walk focus in the TV layout on the JVM, but not Android's own key dispatch, how focus looks, a remote's extra keys or a real decoder. Check these on a real Android TV or Google TV device before a change that touches playback, focus or the remote:

Each check names the behavior's section in [usage](usage.md); the step here is what a device adds.

- [ ] Cold start ([guide](usage.md#guide)): the last watched channel opens, and a cold start from Library or DVR reopens that tab with nothing playing.
- [ ] The Guide, Menu and Search keys work (the launcher may claim Guide on some devices), and voice search finds a channel.
- [ ] D-pad focus moves through the guide without losing its place, including rapid changes over the preview, and the stream carries over between preview, player and guide. Focus is visible on every button, chip, switch and field.
- [ ] [Preview](usage.md#preview): captions show over it. With music playing from another app, the muted preview leaves it playing and the preview's sound stops it.
- [ ] Held OK on a guide cell opens the program details, and releasing it does not play the channel.
- [ ] Background and foreground transitions resume the same channel; Home and back in a library item resumes where it was, and a far jump in a converted file restarts there.
- [ ] Audio, captions and decoder recovery work on the full-screen player. Previous and Next on a remote that has them step the channel number.
- [ ] Every key in [Remote controls](usage.md#remote-controls) does what the table says, including Audio track, Zoom, Stop, Record and a gamepad's L1/R1. With the CC, Play/Pause and Info keys unused, the info bar's buttons reach the same actions.
- [ ] [Library player](usage.md#library-player): with the bar down, Right and Fast Forward show the seek badge ("+30 s to 12:34"), and Play/Pause shows the center disc and Paused with no bar.
- [ ] A 4:3 channel fills the screen on Zoom Fill, and the zoom holds across a zap and into a library item.
- [ ] [Caption timing](usage.md#captions): CC then Left/Right moves it both ways and the toast follows.
- [ ] [Settings](usage.md#settings): focus opens on the first page's row with no Back button drawn, Down walks every row, and Back returns to the list with the page's row focused. Open on start follows its choice on a cold start. Save & reload is off until the server fields change. Reload shows Reloading while the lineup loads. Guide rows Compact applies at once, and times follow the TV's 12- or 24-hour setting. Open system caption settings opens the TV's captioning page.
- [ ] [Manage channels](usage.md#channel-manager): a group switched off empties its chip and leaves the channel list; hidden channels leave Channel Up/Down only once Skip hidden channels is on.
- [ ] [Settings lock](usage.md#settings-lock-and-kids-mode): the lock page focuses the PIN field, and a wrong PIN says so.
- [ ] Match frame rate on: a 29.97 or 25 fps channel switches the TV's refresh rate (the panel may blank for a moment), the launcher's rate returns on Back, and playback keeps running (logcat shows "ignored a media-session pause" on a box that sends one). Decoder Software and Buffer Smoother still play the channel.
- [ ] Back and tab focus ([Remote controls](usage.md#remote-controls)): the ladder from the guide, Library and DVR ends in an exit, Down from the Live tab focuses the guide on the last channel and starts the preview, and the Guide key on a Library page opens the guide at Now. Back from a recording focuses it, Back to a tab scrolls its page to the top, and a cold start into Library or an empty DVR tab focuses the tab.
- [ ] [Library tab](usage.md#library-tab): [Search](usage.md#search) takes typed and spoken queries (the Search key starts it by voice). The spotlight never takes focus (not on a cold start, not when Down leaves the header) and cross-fades its backdrop, and the page behind the shelves drifts to the focused card's color while the spotlight still never takes focus.
- [ ] Info bar tint: a channel whose logo has a transparent background, one with a white logo and one with no logo each leave the live info bar readable, and the bar's lower edge takes the logo's color. Zap fast through a dozen channels and watch for dropped frames.
- [ ] Zap dip: zap with Up and Down, a digit entry and Last channel. The dip never holds more than 400 ms, never covers the failure card, the break screen is not dimmed twice, the new number shows large for 2 seconds, and with Remove animations on there is no black. With Match frame rate on, the panel's mode switch does not add a second black.
- [ ] A show's page opens with its title in view; Down from the buttons lands on the season's chip.
- [ ] A trailer ([item pages](usage.md#item-pages)): focus stays on Play and moves normally while it plays, and no other app's sound stops. Play, Back, Home and starting a song end it and free its session (the server's Watching now lists nothing afterwards).
- [ ] [Skip intro](usage.md#skip-breaks-intros-and-credits) on an episode whose intro the server found (the Jobs page's Intro detection lists the shows): the bar comes up with Skip intro focused as the intro starts, from the beginning or a resume inside it; going back into the intro leaves Skip intro on the bar unfocused.
- [ ] Watch Next ([Back and Watch Next](usage.md#back-and-watch-next)): after stopping an episode part way, the home screen's row (a Google TV or Shield launcher; the emulator's launcher has none) shows it with its artwork and progress. Selecting it plays from there, with the app closed and with it open on another tab, and finishing it moves the row on to the next episode.
- [ ] With the [Engage verification app](https://developer.android.com/guide/playcore/engage/tv/getting-started#testing) on a debug build (its Toggle sets the service available), logcat shows `engage: publishing Continue watching` and the same shelf shows under Sofa King's package with no red errors (each card warns that it has no Android Mobile link, which a TV-only app leaves out). Toggled back off, logcat shows `engage: writing Watch Next instead`. The TV provider answers `adb shell content query` with nothing, since it lists only the calling app's rows.
- [ ] [Sleep timer](usage.md#remote-controls): set to 15 minutes from the live bar's More menu, the player returns to the guide on time with no preview playing. Let three episodes play into each other untouched: the third Up next card asks Still watching?. At 15 minutes a card comes up with 60 seconds left, OK moves the exit 15 minutes later, Back dismisses it and the player still leaves on time, and the card does not take focus from the bar. With TalkBack on, the card reads once.
- [ ] First picture on an HDHomeRun channel from the guide: time it on Android TV before and after the server packages MPEG-TS channels as HLS for Android (the preview opens a session on every focus rest). The emulator's numbers come from a software decoder and a deep link, so the real TV's number is the one that counts.
- [ ] Ad breaks: the break screen comes up within one segment of a marked break on Android TV, a desktop, an iPhone and an Apple TV, and its countdown ends within a second of the picture (a desktop's within 15 seconds). Show picture holds through the break and covers the next one, and a zap during a break clears it. Against a previous-release server Android still covers the break from the `SOFA-AD` tag, and the other players show nothing and no error.
- [ ] During ads: with Logo, muted on, a marked channel shows the break screen with its countdown, OK shows the picture until the break ends, and the screen goes at the break's end
- [ ] Library player: Left and Right scrub and apply once released, holding them jumps further, and Back cancels a scrub.
- [ ] With TalkBack on: every button in the player's bars, Settings and the program details reads a name (the arrow and step buttons say what they move); Record, Record series, a team's Record, Add to watchlist and Mark watched read their new label after a press, Paused and Up next are read as they show, and the channel does not open by itself from the guide.

On an Apple TV (the simulator does not show the Top Shelf of a sideloaded app reliably), check the [differences](usage.md#apple-tv):

- [ ] A Top Shelf channel opens on Live from any tab, and leaving from Library reopens Library.
- [ ] Show picture still appears in the player's transport bar while a break is up.
- [ ] With VoiceOver on, the tab bar, a channel row, a card and the player's transport bar each read a name.
- [ ] Holding the touch surface opens the program details on a channel, the card menu in the Library and the episode menu on a show's page.
- [ ] The library player scrubs in the transport bar and after Home and back picks up where it was.
- [ ] The transport bar's menu in the live player records, stars and switches channels, and Skip break and Skip intro show over the picture.
- [ ] After watching a few channels and stopping a library item partway, the Top Shelf shows Continue watching with its progress and then the channels newest first; selecting the item plays it where it stopped, from a cold start too, and selecting a channel opens the app on it. The app and the extension must be signed with the `group.dev.jamesrich.sofaking` app group for the list to reach the extension.

### Over adb

Focus, keys and playback can be probed from a computer connected to the TV with `adb`:

- Send remote keys with `adb shell input keyevent`, by name: `KEYCODE_DPAD_DOWN`, `KEYCODE_DPAD_CENTER`, `KEYCODE_BACK`, `KEYCODE_GUIDE`.
- Find what has focus in `adb shell uiautomator dump` (the node with `focused="true"`), or with Google's `android` command-line tool, `android layout --flat`, which prints the screen's nodes as JSON with their `FOCUSED` state and center coordinates.
- Read the app's log with `adb logcat -s SofaKing`; the CLI has no logcat command.
- `adb exec-out screencap -p` captures the interface, but on some TVs the video is black in it, so judge playback from the log and the media session's playback state in `adb shell dumpsys media_session`, and sound from `adb shell dumpsys audio`.

`android layout` installs a helper app, `com.android.cli.interact.instrumentation`, and leaves it running, which kills `uiautomator dump`. Stop it before using `uiautomator` again:

```sh
adb shell am force-stop com.android.cli.interact.instrumentation
```

On an emulator image with Play Protect, the helper's install waits for verification and `android layout` hangs with no timeout. Turn off the verification of `adb` installs first:

```sh
adb shell settings put global verifier_verify_adb_installs 0
```

The CLI's `android docs search` and `android docs fetch` answer from the Android developer documentation, including its TV pages. Its `input key` takes only numeric key codes, so `adb shell input keyevent` stays the way to send keys.

## Baseline Profile

The release APK ships a Baseline Profile, so Android compiles the code a cold start, the guide and a channel change run ahead of time instead of interpreting it on the first launches. `:baselineprofile` records it with Macrobenchmark's `BaselineProfileRule` in two runs, the cold start alone for the startup profile that lays out the first dex file and the guide-and-zap journey for the rest, and the `androidx.baselineprofile` plugin writes both files under `androidApp/src/release/generated/baselineProfiles`. CI does not regenerate them.

Regenerate it after a large change to startup, the guide or the player, with one device connected over `adb` that already has the app installed and its server set up, since the journey needs a lineup to draw:

```sh
./gradlew :androidApp:generateBaselineProfile
```

The device needs Android 13 or later, or root. The run installs the generator's build over the existing app, which must therefore be signed with the same key, and `android.injected.androidTest.leaveApksInstalledAfterRun` in `gradle.properties` keeps it installed afterwards, with its settings. Commit the regenerated profile files.

## Classic visualizer pack

`ui/src/commonMain/composeResources/files/presets.txt` is the pack the Visualizer cycles through after its built-in looks, one `@@ name` line per preset, then the preset as `MilkPreset.toText` writes it. It is made from a folder of `.milk` files, such as a clone of the projectM classic pack, by `PresetPackTest` in `core`, which does nothing without its first variable:

```sh
SOFAKING_VIS_PACK_IN=/path/to/milk-files SOFAKING_VIS_PACK_OUT=/tmp/pack.txt ./gradlew :core:jvmTest --tests '*PresetPackTest*' -i
```

The test runs each file against a made-up song and keeps the ones whose equations all compile, that draw something neither black nor washed out, that move, and that render in under 700 ms at 64 by 36. The log counts what it dropped and why. Take every second one of what is left to keep the file to a few megabytes, then drop presets whose equations repeat another's under a new name; the app reads the whole file the first time the Visualizer shows, off the main thread. `ClassicPackTest` in `ui` checks the bundled file: every preset parses, none repeats, and each compiles and draws a few frames. Credits and the takedown line are in [dependencies](dependencies.md).

## Signing

Release APKs are minified with R8. With a release key they are signed with it; without one they are signed with the local debug key, so a local `assembleRelease` still works and its APK is for testing. The build reads the key from Gradle properties or the matching environment variables:

| Gradle property | Environment variable | Value |
| --- | --- | --- |
| `sofaking.keystore.path` | `SOFAKING_KEYSTORE_PATH` | The keystore file |
| `sofaking.keystore.password` | `SOFAKING_KEYSTORE_PASSWORD` | Its password |
| `sofaking.key.alias` | `SOFAKING_KEY_ALIAS` | The key's alias |
| `sofaking.key.password` | `SOFAKING_KEY_PASSWORD` | The key's password, when it differs from the keystore's |

Make the key once and keep a copy somewhere other than the machine that made it: Android installs an update only when it carries the same key, so a lost key strands every installed app.

```sh
keytool -genkeypair -keystore sofa-king-release.p12 -alias sofa-king -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Sofa King"
```

Snapshots sign with it once the repository has three secrets: `ANDROID_RELEASE_KEYSTORE` (the keystore in base64), `ANDROID_RELEASE_KEYSTORE_PASSWORD` and `ANDROID_RELEASE_KEY_ALIAS`:

```sh
base64 -w0 sofa-king-release.p12 | gh secret set ANDROID_RELEASE_KEYSTORE --repo jamesarich/sofa-king
gh secret set ANDROID_RELEASE_KEYSTORE_PASSWORD --repo jamesarich/sofa-king
gh secret set ANDROID_RELEASE_KEY_ALIAS --repo jamesarich/sofa-king --body sofa-king
```

The snapshot job prints the APK's signer and fails when the release key is set but the APK carries the debug key. Devices that installed a debug-signed snapshot refuse the first release-signed one, so uninstall the app on each of them once, as [troubleshooting](troubleshooting.md#why-will-a-snapshot-apk-not-install-over-my-build) describes.

## CI and snapshots

[CONTRIBUTING](../../CONTRIBUTING.md#ci) describes the CI jobs and the snapshot release, which adds the web app as `sofa-king-snapshot-web.zip`. With the `APT_SIGNING_KEY` secret (an armored GPG secret key without a passphrase) the snapshot is also a flat apt repository: `Packages`, a `Release` signed as `InRelease` and `Release.gpg`, and the public key as `sofa-king-archive-keyring.gpg`, beside the `.deb`.

The app version is `sofaking` in [the version catalog](../../gradle/libs.versions.toml). Snapshots build every package with `-Psofaking.versionCode` (the build number) and `-Psofaking.versionSuffix` (`-dev.BUILD+COMMIT`, the build number and the short commit), which [`.github/version.sh`](../../.github/version.sh) prints. The build number is the count of commits behind the build, so it grows with every merge to `main`, and the server image built from the same commit carries the same version. A rerun on a commit already published takes one more than the published build, so it still installs over it. Android's `versionName` and the About row of every snapshot build append the suffix. Only the catalog version is compiled in; the suffix is written to `files/version-suffix.txt` among the UI module's Compose resources and read at runtime, so a snapshot reuses the compile outputs the CI run just cached. The desktop packages carry the catalog version too: a snapshot's `.deb` is 0.1.0 plus the suffix and its MSI is 0.1.BUILD, so each installs over the last. jpackage refuses a macOS version whose first number is 0, so the macOS app is built as 1.1.0 and its `Info.plist` repeats `CFBundleShortVersionString` as 0.1.0; macOS reads the later key, so Finder and About This Mac show 0.1.0, with 1.1.BUILD as the build version.

Without the release key, set the `ANDROID_DEBUG_KEYSTORE` repository secret to a base64 debug keystore so every snapshot APK installs over the last:

```sh
base64 -w0 ~/.android/debug.keystore | gh secret set ANDROID_DEBUG_KEYSTORE --repo jamesarich/sofa-king
```

## Screenshots

The screenshots in the [README](../../README.md#screenshots) come from [`scripts/screenshots.py`](../scripts/screenshots.py), which starts the server's installed distribution with the showcase lineup from [`scripts/showcase.py`](../scripts/showcase.py): twelve made-up channels playing as live HLS, a day of made-up programs, and a Movies and a TV Shows library, all cut from the Blender Foundation's open movies (CC BY). Nothing in them comes from a real server or provider. The first run downloads the movies and cuts them into `~/.cache/sofa-king-showcase` (about 300 MB, around ten minutes); later runs reuse it until the lineup or the cutting changes.

[`screenshots.yml`](../../.github/workflows/screenshots.yml) takes them on every platform a runner can show without a screen, and uploads one artifact per runner: the web app in Chrome and the Linux desktop app on a virtual display, the Android phone, tablet and TV apps in emulators, and the iPhone, iPad and Apple TV apps in simulators. It runs every Monday on `main`, by hand from the Actions tab after a visible change, and on a pull request that changes its scripts. The app's Appearance is pinned to Dark, and the desktop, Android phone and Android tablet runs take the tour again in Light as `<platform>-<screen>-light.png` (the TV is always dark, and the simulators have no light pass). The Android status bar is in demo mode with the clock at 16:30; the iOS simulator's reads 9:41. The guide's times and the DVR's dates follow the runner's clock and change from run to run. The Linux job also takes the server's admin portal (Home, Channels, DVR, Devices, Library and Settings, 1440x900) in Chrome in both color schemes as `admin-<page>[-light].png`, with three recordings scheduled. Each platform tours the guide with its preview, a channel full screen, the Library tab, a show's page and a movie's page as far as a script can drive it: the simulators take no keys or taps from one, so iPhone, iPad and Apple TV stop at the Library tab, and Apple TV, which asks before a link opens the app, has no channel full screen; the web app shows the Library tab and a show's page. Locally, with the server's distribution, FFmpeg and what each platform needs (the script's header lists it):

```sh
python3 scripts/screenshots.py web --channel chrome --app web/dist --out build/screenshots
python3 scripts/screenshots.py desktop --app "ui/build/compose/binaries/main/app/Sofa King/bin/Sofa King" --out build/screenshots
python3 scripts/screenshots.py android-phone --app androidApp/build/outputs/apk/debug/androidApp-debug.apk --out build/screenshots
```

The images job then converts the pictures that [`scripts/doc-images.json`](../scripts/doc-images.json) names (each PNG's name, the `docs/images` file it becomes and its width) to WebP at quality 80 with [`scripts/doc_images.py`](../scripts/doc_images.py), and uploads them as the `docs-images` artifact laid out as `docs/images/`. On `main` the propose job copies the ones that are new or differ from the committed file in more than 0.5% of their pixels (each channel allowed to move 2%) to the `bot/docs-screenshots` branch and opens or updates a pull request with a table of them. Add a row to the mapping for any picture a page should show. The job needs the repository setting "Allow GitHub Actions to create and approve pull requests"; without it the branch is still pushed and the run's log links the comparison. A branch pushed with the workflow token starts no checks, so auto-merge would never fire: when every file in the pull request is a modified WebP under `docs/images`, the job squash-merges it with `gh pr merge`, deletes the branch, then dispatches `docs.yml` because a token merge triggers no workflow. An added or removed image leaves the pull request open with its files listed in the body: add the page that draws a new image to that branch first, since the docs build fails on an image no page draws. Locally, `python3 scripts/doc_images.py convert --src build/screenshots --out build/docs-images` does the conversion (ImageMagick with WebP).

[`docs/site/check_images.py`](../../docs/site/check_images.py) runs in `docs.yml` before MkDocs, which checks only Markdown links: it fails on a page whose `<img src>` or `![](path)` names a file Git does not track, and warns about a `docs/images` file no page draws.

The desktop run uses a display of its own (Xvfb), and Android and Apple runs use an emulator or simulator already booted, so run those headless (`emulator -no-window -noaudio`) rather than in front of you.

## Banner

Regenerate the TV banner after changing the vector mark. Requires ImageMagick and Noto Sans:

```sh
tools/render-banner.sh
```

## Icons

Regenerate the desktop and web icons after changing the vector mark. Requires ImageMagick 7:

```sh
tools/render-icons.sh
```

It writes `ui/icons/sofa-king.png`, `.ico` and `.icns` for the Linux, Windows and macOS packages, and `favicon.svg`, `icon-192.png`, `icon-512.png` and `apple-touch-icon.png` under `web/public` for the web page and its manifest. The packaging tasks use jpackage's default icon while a file is missing.

