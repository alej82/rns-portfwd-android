## Why

The current Kivy UI is not a native Android experience: it has custom-drawn widgets, a desktop-style layout, no Material semantics, and keeps form/lifecycle logic coupled to the Python process. Replacing the shell with Jetpack Compose while retaining the proven Python forwarding engine keeps protocol behavior intact and gives users native navigation, accessibility, per-app language, dynamic color and proper background-session behavior.

## What Changes

- **BREAKING (build)**: replace the Buildozer/python-for-android/Kivy toolchain with a Gradle Android app using Kotlin, Jetpack Compose and Material 3. Embed the existing Python 3.11 engine in the app process with Chaquopy, installing `rns==1.6.0` and `cryptography` from the Android package index. Remove `buildozer.spec`, Kivy `app/main.py`, pyjnius-based wrappers, p4a hook and their Kivy-specific tests.
- Build a native interface covering the full existing feature set with a complete Material 3 redesign: profiles, server hash, list password, per-profile identity switch and hash dialog, stamp mode/cost, forward list and editor, probe, service list, connect/cancel, active session with counters/log, stop, and settings (language, version, license, password notice).
- Use Android string resources for UI copy (`values/` and `values-es/`) and have the engine exchange error/state codes plus parameters; keep engine log events structured so the UI localizes them. Remove UI copy from the Python translation catalog.
- Move engine ownership to an application-level host independent of any Activity; expose a narrow typed bridge (snapshot, events, commands) and keep all Python calls off the main thread. Preserve the RNS singleton discipline, TCP preflight, `0600` files in `filesDir`, and secret redaction.
- Implement the foreground service, notification, wake lock and stop receiver in Kotlin. Back leaves the Activity and keeps an active session running in the foreground notification; stopping is explicit or via the notification action. Sessions survive rotation and Activity recreation; task removal still ends the process and session.
- Adopt Material 3 with dynamic color on Android 12+ and a brand-derived fallback palette, honoring system light/dark themes.
- Clean installation is acceptable: no migration of profiles or identity from existing Kivy installs is required.
- Update build/install scripts, manifest invariants, tests and documentation for the new stack.

## Capabilities

### New Capabilities

- `native-android-ui`: complete native screen flow, Material 3 theming, Spanish/English resource localization, accessibility, validation display, and back navigation that leaves background sessions running.
- `native-app-runtime`: Gradle/Chaquopy packaging, in-process Python engine hosting, typed bridge and event flow, lifecycle independent of the Activity, foreground service/notification/stop broadcast, session continuity and secret/path handling.

### Modified Capabilities

None. Forwarding, identity, stamping, UDP, public-service and link-liveness requirements are unchanged; the new shell must preserve them.

## Non-goals

- No protocol, wire-format or vendor changes: `app/rns_portfwd/` stays unmodified and RNS remains pinned to 1.6.0.
- No rewrite of the Python forwarding engine in Kotlin.
- No migration or compatibility guarantee for data written by Kivy installs.
- No new forwarding features, server-side work or changes to identity/stamping semantics.
- No iOS, desktop, additional ABI or emulator support commitment beyond the existing arm64-v8a, API 24+ target.
- No Kivy-style custom-drawn look-alike theme.

## Impact

- Build: replaces `buildozer.spec`, `scripts/build-apk.sh`, `scripts/install-apk.sh`, `tools/p4a_hook.py` with Gradle project, wrapper and APK scripts; adds Chaquopy, Compose/Material 3 and AndroidX dependencies.
- App: replaces `app/main.py` and `android-java/` with Kotlin Activity/Compose UI, `EngineHost`, Chaquopy bridge, service, receiver, resources and Compose Theme; Python engine stays under `app/portfwd_android/` with path/environment and background/i18n adaptations.
- Assets: launcher icon and presplash move to Android resource/adaptive-icon format from the same generated artwork.
- Tests/docs: Kivy/p4a/i18n-Python tests are replaced by Kotlin unit/instrumented tests plus existing engine tests; `README.md`, `AGENTS.md`, `evidence/` and OpenSpec config get updated.
