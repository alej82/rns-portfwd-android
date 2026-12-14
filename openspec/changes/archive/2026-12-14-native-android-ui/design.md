## Context

See `proposal.md` for motivation. The existing split is already close to what the new app needs: `portfwd_android.engine.Engine` exposes a headless facade (`snapshot()`, `drain_events()`, `connect()`, `stop()`, `list_services()`, `probe()`), and the Kivy layer in `app/main.py` only renders snapshots/events, owns form state and drives the Java foreground service. The Python engine and the vendored `app/rns_portfwd/` stay as they are.

Current constraints that carry over:

- `RNS.Reticulum` is a process singleton and must not be constructed before a successful TCP preflight of the shared instance; a failed handshake poisons the process. Sessions never call `RNS.Reticulum.exit_handler()`.
- Stamping on Android uses RNS 1.6.0's `job_android_persistent` (`multiprocessing` fork + Manager); it must run in the same process and not on the main thread.
- The background service is same-process, uses a `dataSync` foreground type, a persistent notification with a localized stop action delivered by broadcast to a non-exported receiver, and kills the process on task removal.
- Secrets are in `profiles.json` (`0600`); the engine redacts registered secrets from logs and events.

A sibling Android app in this workspace (`columba` / `rns-backend-py`) proves the stack we need: Chaquopy 17.0.0, Python 3.11, `cryptography>=42`, RNS 1.6.0, and an instrumented test that observes `RNS.Stamps.job_android_persistent`, verifies an independently computed proof, and checks that child processes are reaped after cancellation and runtime stop. It also shows the main Chaquopy pitfalls: Kotlin collections must be converted to Python lists before crossing `callAttr`, every `PyObject` call must stay off the main thread, and Python needs stubs for `jnius` imports it does not use on Chaquopy.

## Goals / Non-Goals

**Goals:**
- One Activity with Jetpack Compose/Material 3 screens and a single application-scoped engine host.
- Preserve the engine as the only place that knows RNS, forwards, validation, profiles and identity.
- Work with Android process death, rotation, Activity recreation, language change, screen-off and task removal without special-case saves for each screen.
- Keep the existing engine tests as the protocol regression suite; add Android-side unit and instrumented checks for the bridge, lifecycle, service and UI semantics.
- Keep the build reproducible from the command line on a machine with the Android SDK/NDK and JDK, without Android Studio.

**Non-Goals:**
- No changes to the wire protocol, vendor copy, Reticulum pin or engine session logic.
- No migration of Kivy-era profiles/settings/identity: a clean install is acceptable.
- No multi-module architecture, DI framework, custom design system or Kivy-look emulation.
- No change to target API 33 for this change: moving to API 34+ would add `FOREGROUND_SERVICE_DATA_SYNC` requirements and Android 15 data-sync time limits, which is a separate decision.

## Decisions

### Stack and module layout

Use a conventional Gradle root with:

```
settings.gradle.kts, build.gradle.kts, gradle.properties, gradlew
app/                          # single Android application module
  build.gradle.kts            # Kotlin, Compose, Material 3, Chaquopy
  src/main/AndroidManifest.xml
  src/main/java/io/areche/portfwd/
    PortfwdApplication.kt
    EngineHost.kt
    PythonBridge.kt
    service/PortfwdService.kt, StopReceiver.kt, StopSignal.kt
    ui/...                    # screens, sheets, dialogs, theme, viewmodels
  src/main/res/               # values/, values-es/, mipmaps, splash
python/                       # Python engine + vendor, packaged by Chaquopy
  portfwd_android/
  rns_portfwd/
tests/, tools/                # existing engine tests/harness, paths updated
```

Pin versions to the known-good combination: Chaquopy `17.0.0`, Python `3.11`, `rns==1.6.0`, `cryptography>=42.0.0` (Chaquopy resolves the Android native wheel), Compose BOM + Material 3, AGP/Gradle/Kotlin versions compatible with Chaquopy 17 and the available SDK. If the chosen AGP requires JDK 21, provision it in the setup script like the sibling app does; otherwise stay on JDK 17. `compileSdk` matches the installed SDK, `minSdk = 24`, `targetSdk = 33`, `abiFilters += "arm64-v8a"`. Configure Chaquopy with `pyc { src = false }` (source form for tracebacks and no build-host exact-minor requirement) and `sourceSets` pointing at `python/`.

Alternative considered: keep `app/` as the Python directory and name the Android module differently. Rejected: moving Python to `python/` is a one-time path change (update `tests/conftest.py`, `tests/integration/harness.py`, `tools/headless_engine.py`, `pyproject.toml`) and leaves a conventional Android module layout. The vendor tree is moved byte-for-byte and verified with the existing upstream diff procedure.

Alternative considered: keep p4a and attach native Views. Rejected: p4a is built around `PythonActivity`/SDL and cannot sensibly host Compose/Material 3 with modern Gradle dependencies.

### Engine host and bridge

`PortfwdApplication` creates a singleton `EngineHost` (application scope, not Activity scope). `EngineHost` owns a single-thread `Executor`/coroutine dispatcher for all Python calls plus a polling loop that every ~100 ms calls `snapshot()` and `drain_events()` in one bridge callback and publishes a typed `UiState` and a `Flow<EngineEvent>`; commands (`connect`, `stop`, `list`, `probe`, profile CRUD, validation?) are submitted to the same serial executor. The UI only sees Kotlin data classes; dicts/lists from Python are serialized with `json.dumps` in Python and parsed with `kotlinx.serialization` in Kotlin, avoiding Chaquopy collection and `PyObject` lifetime pitfalls. Python callbacks never cross into Kotlin: the existing EventBus remains Python-side and is drained by the poller, preserving the "callbacks do not do socket I/O" rule.

Commands that are synchronous in the engine (`profiles.ordered`, `profiles.upsert/delete`, `identity_hash`, validation) run on the bridge executor and return typed results; long operations are already worker threads in `Engine` and only publish events. Validation can stay in Python and return `{code, field, params}` so the two validators cannot drift; Kotlin maps codes/params to string resources.

Lifecycle rules in `EngineHost`:

- `start()` is called once from the Application (or lazily on first Activity/service creation via a guarded init) and invokes preflight + engine state start on the bridge executor. It never constructs `Reticulum`.
- `require_stop_from_notification`: `StopReceiver` sets an atomic flag in `StopSignal`; the bridge poll loop observes it and calls `engine.stop()` on the executor, matching the current Kivy tick design and keeping socket I/O off the receiver.
- `onTrimMemory`/Activity destruction do not stop the engine; only `stop()`, terminal session error cleanup and task removal do.
- Process death simply loses the in-memory session, as today; a new process starts idle.

Python environment adaptation: Kotlin calls a small `portfwd_android.bootstrap.configure(home_dir)` before any engine import (or sets `PORTFWD_HOME` via a Python-side init function) so `paths.py` uses `filesDir` (`<files>/portfwd/profiles.json`, `settings.json`, `identity.id`, `<files>/rns`). `is_android()` is made true by an explicit flag from that bootstrap; `i18n.py`, `messages.py`, `settings.py`, `background.py`, `logbridge`'s translation coupling and `app/assets/i18n` are removed. The Kotlin bridge models `EngineError` codes and event types; raw RNS log lines remain backend strings and are never translated.

### Compose UI structure

Single Activity (`MainActivity`) with edge-to-edge Compose, a small navigation state machine or Navigation Compose for three destinations: **Connect**, **Session**, **Settings**. Dialogs/sheets are local Compose state: forward editor as `ModalBottomSheet`, service list as a list bottom sheet, identity and probe results as `AlertDialog`. The Connect screen is a `LazyColumn` of cards/sections: profile selector + new/save/delete, server hash + list password, identity switch + "View identity", stamping segmented control + cost field, forwards list with add/test/edit/remove, status/error banner, Connect/Cancel, List services/Settings. Session screen shows status header, transport line, retry text, forward cards, aggregate counters, expandable log, Stop/Settings.

Form state lives in a `ConnectViewModel` backed by `SavedStateHandle` and synchronized with `EngineHost`; it survives rotation and Activity recreation. On first composition, if `EngineHost` has a wanted/listening/reconnecting session, navigate to Session; on terminal error, return to Connect with the error banner; on stop, clear the session and return to Connect. Compose "back" uses `BackHandler`: close sheet/dialog first, otherwise finish the Activity (leaving a foreground session alive); Session and Settings never intercept back to stop a session.

Theming: `PortfwdTheme` chooses `dynamicLightColorScheme`/`dynamicDarkColorScheme` on API 31+ and falls back to a brand palette derived from the icon seed, in both light and dark system themes. Icon/splash assets are generated from the existing artwork into `res/mipmap-*` and AndroidX splash-screen resources; update `tools/make_icons.py` and its test rather than hand-editing PNGs.

### Localization

UI copy lives in `res/values/strings.xml` (English) and `res/values-es/strings.xml`. Language selection is `system` / `es` / `en`, stored and applied with AppCompat per-app locales (or the same mechanism chosen for API <33), with a small settings store; changing it recreates Activities and updates the service notification/action text, but does not touch the engine. Engine-originated errors/states/events carry codes and params; Kotlin maps `code`/`field`/event type/drop reason through resource lookup and format arguments. Unknown codes fall back to a translated generic message that includes the raw diagnostic code/message for logs. Existing translation catalog keys are used as the source for the Android string names so wording stays consistent; remove the catalog and Python UI tests.

### Foreground service lifecycle

`PortfwdService` is Kotlin, same process, started/updated/stopped by an `EngineHost` state observer through static methods (`start(context, title, text, stopLabel)`, `update(...)`, `stop(context)`, `isRunning()`), mirroring the existing proven service. It keeps channel id `portfwd_session`, notification id/session id `48`, partial wake lock, `dataSync` foreground type, `START_NOT_STICKY`, `onTaskRemoved` self-stop + process kill, and a `PendingIntent` that opens `MainActivity` with single-top/clear-top flags. `StopReceiver` is non-exported, sets `StopSignal`, and notification `PendingIntent` uses immutable flags. Notification title/text/stop label come from Android resources and are refreshed when language changes; no secrets are ever passed to the service.

The host observes the snapshot to start the service before a connect attempt and updates it for connecting/listening(count)/reconnecting; if a session becomes idle/error it removes the notification. If service start is refused, the session still runs in-process and the UI is informed (matching current fallback logging) rather than crashing.

### Engine changes kept minimal

Most `portfwd_android` modules stay untouched. Changes are limited to: `paths.py` bootstrap/Android flag; remove Kivy-only `i18n.py`/`messages.py`/`settings.py`/`background.py` (or retain `messages.py` codes mapping for tests? remove once Kotlin owns mapping); add a tiny bridge-facing module exposing plain-dict snapshots/events and commands (or use `Engine` directly from Python bootstrap); update tests paths and remove UI-specific Python tests. `engine.py`, `session.py`, `rns_ops.py`, `listeners.py`, `identity.py`, `profiles.py`, `validation.py`, `events.py`, `logbridge.py`, `rns_config.py`, `reticulum.py` and the vendor tree keep their behavior. Existing engine unit/integration tests remain the guarantee.

### Build, manifest, tests

`scripts/setup-toolchain.sh` provisions Gradle wrapper, Android SDK platform/build-tools matching `compileSdk`, NDK (Chaquopy needs NDK for native wheels/Python), JDK, and a build-host Python 3.11; `scripts/build-apk.sh` runs `./gradlew assembleDebug` with a timeout/offline-friendly flags and copies the APK to `bin/`; `scripts/install-apk.sh` uses `adb install -r` and launches `io.areche.portfwd/.MainActivity`. Manifest declares `allowBackup=false`, permissions `INTERNET`, `FOREGROUND_SERVICE`, `WAKE_LOCK`, `POST_NOTIFICATIONS`, service with `foregroundServiceType="dataSync"` non-exported, stop receiver non-exported, no exported Activity except the launcher. Keep `tools/p4a_hook.py` deleted; the manifest is checked by a Kotlin/Robolectric or aapt2-based test.

Tests: keep Python pytest engine suite; add Kotlin unit tests (resource/error-code mapping parity with Spanish/English keys, event line formatting, view-model validation, theme/locale logic), Robolectric tests (manifest, StopReceiver flag, service start/update intents, back behavior/viewmodel state), and instrumented tests on the reference device (Chaquopy bridge + RNS stamping via `job_android_persistent`, rotation/back/reopen session continuation, notification stop, task removal, language change, clean install; screenshots in `evidence/`). `tests/unit/test_i18n.py`, `test_messages.py`, `test_background.py`, `test_p4a_hook.py` are replaced by Android tests; `test_assets.py` is adapted to Android resource outputs.

## Risks / Trade-offs

- **Chaquopy/native wheel availability** → Chaquopy 17 with Python 3.11 and `cryptography>=42` is proven in the sibling app; pin Chaquopy and add a build-time check that imports `RNS`, `cryptography`, `serial` and runs stamping in the instrumented test. If a wheel is missing, build it once with the Chaquopy wheel builder or pin a known-good version.
- **RNS fork/Manager under Chaquopy** → proven pattern exists, but validate with cost >8 on the device and check `multiprocessing.active_children()` cleanup; if a regression appears, do not patch RNS: choose a supported RNS 1.6 build or isolate stamping in a small helper process rather than editing vendor.
- **JNI/GIL main-thread stalls** → all Python calls go through one bridge executor/poller; UI never touches `PyObject`; instrumented test asserts UI remains responsive during stamping.
- **Activity vs Application lifetime** → EngineHost in `PortfwdApplication`; Activities observe flows only; service observer lives in application scope, not a composable.
- **Language change vs active session** → app locale recreation does not recreate EngineHost or session; service notification update is verified on device.
- **Target API 33 kept** → simplest foreground-service semantics for this change; API 34+ (`FOREGROUND_SERVICE_DATA_SYNC`, Android 15 timeouts) is explicitly a follow-up decision.
- **Clean install / package identity** → same `io.areche.portfwd` package name is kept but no migration code is written; existing installs should uninstall/reinstall, and `files/portfwd` layout stays conventional without guaranteeing Kivy files.
- **No Android Studio** → verify Gradle build and wrapper work headlessly, including SDK/NDK licenses and JDK provisioning, before deleting the old scripts.

## Migration Plan

1. Land the Gradle app module and cross Compose screens using a minimal `EngineHost`/bridge behind the existing Python engine; keep the old build files in the branch until the new APK passes engine tests and a device smoke test.
2. Move Python packages to `python/`, update test/tool paths, bootstrap paths; remove Kivy UI and pyjnius/Kivy-only modules; verify vendor diff and full pytest suite.
3. Replace resources/i18n, service/receiver, assets/icon/splash and build/install scripts; remove `buildozer.spec`, p4a hook and deleted scripts.
4. Device validation: clean install, launch with/without Columba, profile/forward/public/UDP flows, stamping cost 8, identity allow-list, list/probe, rotation, back/home/reopen, notification stop, task removal, language switch, notification permission.
5. Update `README.md`, `AGENTS.md`, `evidence/README.md` and archive the change. Rollback is reverting this change branch and reinstalling the previous p4a APK (clean install; no data migration path is promised).

## Open Questions

None blocking; the exact AGP/Gradle/Kotlin versions and splash implementation can be chosen during the build spike without changing the specs or architecture.
