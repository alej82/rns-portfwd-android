## 1. Gradle project and toolchain

- [x] 1.1 Create root Gradle project files (`settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, wrapper) with pinned AGP/Gradle/Kotlin versions compatible with Chaquopy 17 and the available JDK.
- [x] 1.2 Create the `app` Android module with Kotlin, Jetpack Compose, Material 3, AndroidX lifecycle/activity-compose, serialization and Chaquopy 17.0.0 applied.
- [x] 1.3 Configure `minSdk = 24`, `targetSdk = 33`, `compileSdk` matching the installed SDK, `abiFilters += "arm64-v8a"`, Compose build feature and core library desugaring if needed.
- [x] 1.4 Configure Chaquopy with Python 3.11, `rns==1.6.0`, `cryptography>=42.0.0`, `pyc { src = false }` and Python source directory `python/`.
- [x] 1.5 Move `portfwd_android/` and `rns_portfwd/` from `app/` to `python/` without editing contents; verify the vendor tree still matches upstream per `vendor/VENDOR.md`.
- [x] 1.6 Update Python test/tool paths (`tests/conftest.py`, `tests/integration/harness.py`, `tools/headless_engine.py`, `pyproject.toml`) to use `python/` and confirm the existing pytest suite runs.
- [x] 1.7 Replace `scripts/setup-toolchain.sh`, `scripts/build-apk.sh` and `scripts/install-apk.sh` for Gradle/APK/adb flows, including SDK/NDK/JDK/Python 3.11 provisioning and `bin/` APK output.

## 2. Manifest and Python environment

- [x] 2.1 Create `AndroidManifest.xml` with launcher `MainActivity`, `allowBackup=false`, permissions `INTERNET`, `FOREGROUND_SERVICE`, `WAKE_LOCK`, `POST_NOTIFICATIONS`, non-exported `PortfwdService` with `foregroundServiceType="dataSync"`, and non-exported `StopReceiver`.
- [x] 2.2 Add a Python bootstrap that receives the app `filesDir` from Kotlin, sets `PORTFWD_HOME`/Android flag before engine imports, and keeps profiles/settings/identity under `<files>/portfwd` with `0600` permissions and RNS state under `<files>/rns`.
- [x] 2.3 Adapt `portfwd_android/paths.py` and `reticulum.py` Android detection to the explicit bootstrap flag while preserving desktop/headless behavior.
- [x] 2.4 Remove Kivy-only Python modules (`app/main.py`, `i18n.py`, `messages.py`, `settings.py`, `background.py`, `app/assets/i18n`) and ensure `engine.py`/`session.py` still start on the bridge without `jnius`.
- [x] 2.5 Verify `RNS.Reticulum` is never constructed before preflight and that no code path calls `RNS.Reticulum.exit_handler()`.

## 3. Engine host and typed bridge

- [x] 3.1 Implement `PortfwdApplication` and an application-scoped `EngineHost` that starts the engine once on a bridge executor after preflight.
- [x] 3.2 Implement the Python bridge module/entrypoint exposing JSON snapshot, event drain, connect, stop, list, probe, profile load/upsert/delete, identity hash and validation with `{code, field, params}` errors.
- [x] 3.3 Add Kotlin serializable models and a polling loop (~100 ms) that drains snapshots/events on the executor and publishes `StateFlow` UI state and event flows.
- [x] 3.4 Implement command dispatch for connect/cancel/stop/list/probe/profile operations on the serialized executor so no Python call runs on the main thread.
- [x] 3.5 Implement the notification stop flag in Kotlin (`StopSignal`) consumed by the bridge poll loop on the executor, with no socket I/O in the receiver.
- [x] 3.6 Add engine host lifecycle rules: survive Activity recreation/rotation, stop on explicit stop or terminal error cleanup, clean up listeners/notification on idle, leave RNS alive for reconnection.

## 4. Resources, theming and localization

- [x] 4.1 Create English and Spanish `strings.xml` resources covering every screen, dialog, action, status, error/state/event/drop code, notification, channel and accessibility label; add a test enforcing key/placeholder parity.
- [x] 4.2 Implement Kotlin code/param to string-resource mapping for errors, session states, events and drop reasons, including generic fallback for unknown codes and preserved backend diagnostic text.
- [x] 4.3 Implement the `system`/`es`/`en` language setting with AppCompat per-app locales (or equivalent API 24-compatible mechanism) and persistence independent of the Python engine.
- [x] 4.4 Implement `PortfwdTheme` with Material 3 dynamic light/dark color on API 31+ and a brand-derived fallback palette, edge-to-edge layout and typography.
- [x] 4.5 Update `tools/make_icons.py` to generate Android adaptive/legacy launcher icons and splash assets from the existing artwork; update asset tests.
- [x] 4.6 Wire the splash screen theme/background using the generated artwork and verify no Kivy presplash remains.

## 5. Compose screens

- [x] 5.1 Build `MainActivity` with Compose navigation/state for Connect, Session and Settings, dialog/sheet back handling and `BackHandler` that closes overlays then leaves a running session alive.
- [x] 5.2 Build the Connect screen: profile selector with ordered/disambiguated labels, new/save/delete, server hash, list password, identity switch/view dialog with copy, stamp mode segmented control and custom cost field, status/error banner, Connect/Cancel, List services and Settings actions.
- [x] 5.3 Build the forward list and `ModalBottomSheet` editor with name, port, TCP/UDP selector, public switch hiding/disabling password, row summaries without secrets, duplicate `(protocol,port)` validation, test/edit/remove and active-session locking.
- [x] 5.4 Build service listing bottom sheet with loading/empty/error states, protocol and translated auth labels, and tapping a service prefilling the editor.
- [x] 5.5 Build probe pending/result dialogs showing metadata or translated failure reason.
- [x] 5.6 Build the Session screen with state/link/transport/retry, forward cards (resolved port, protocol, public, streams, bytes, degraded), counters, bounded log and explicit Stop/Settings.
- [x] 5.7 Build the Settings screen with language choices, version, license and password notice; ensure changing language during a session leaves the engine running.
- [x] 5.8 Add Connect/Session view models using `SavedStateHandle` and engine state flows so unsaved form state and active screens survive rotation/recreation and session start/error/stop transitions navigate correctly.
- [x] 5.9 Handle Android 13+ notification permission request with non-blocking denied notice.

## 6. Foreground service and notification

- [x] 6.1 Port `PortfwdService` to Kotlin with channel `portfwd_session`, notification/session id 48, `dataSync` foreground start, partial wake lock, `START_NOT_STICKY`, task-removal cleanup and single-top launch intent to `MainActivity`.
- [x] 6.2 Port `StopReceiver` as non-exported broadcast receiver setting `StopSignal`.
- [x] 6.3 Implement host-driven start/update/stop of the notification from snapshots for connecting, listening with forward count and reconnecting; localize title/text/stop label and refresh on language change.
- [x] 6.4 Ensure terminal errors/stop remove the notification and close listeners, failed service start does not crash the session, and no secrets are ever passed to the service or notification.

## 7. Tests and cleanup

- [x] 7.1 Add Kotlin unit tests for error/state/event/drop resource mapping, locale parity, serialization and Connect/Session view-model validation/navigation state.
- [x] 7.2 Add Robolectric tests covering manifest invariants, StopSignal/StopReceiver, service intents/notification fields, back behavior and saved state.
- [x] 7.3 Add instrumented device tests for Chaquopy bridge startup, RNS 1.6 stamping via `job_android_persistent` with a real cost and child-process cleanup, and shared-instance preflight failure/recovery.
- [x] 7.4 Add/execute instrumented/manual checks for rotation, back/home/reopen with active session, foreground notification updates and stop, task removal, language switch during session and notification permission denial.
- [x] 7.5 Replace deleted Python tests (`test_i18n.py`, `test_messages.py`, `test_background.py`, `test_p4a_hook.py`) with Android equivalents and update `test_assets.py`; keep the engine unit/integration suites passing.
- [x] 7.6 Remove obsolete `buildozer.spec`, `tools/p4a_hook.py`, `android-java/`, Kivy/p4a references and build artifacts from the new build path.

## 8. Documentation, evidence and archive

- [x] 8.1 Update `README.md` and `AGENTS.md` for Chaquopy/Compose architecture, module layout, commands, invariants, device workflow and testing notes.
- [x] 8.2 Build a debug APK, install cleanly on the reference device, validate the complete feature checklist (profiles, forwards, public/UDP, identity, stamping cost, list/probe, session, notification stop, language, theme) and capture evidence under `evidence/`.
- [x] 8.3 Run `python3 -m pytest -q`, Kotlin unit/Robolectric tests, instrumented tests and lint/static checks; record results.
- [x] 8.4 Run `openspec validate native-android-ui --strict` and archive the change when implementation and evidence are complete.
