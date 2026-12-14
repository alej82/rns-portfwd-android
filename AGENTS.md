# RNS Portfwd Android — agent notes

## What this is

Native Android (Kotlin + Jetpack Compose + Material 3) shell for the
`rns-portfwd` client. The forwarding engine is headless Python in
`python/portfwd_android/`; the protocol is an unmodified vendor copy in
`python/rns_portfwd/` (commit `ee2068a`). Chaquopy 17 embeds CPython 3.11 with
`rns==1.6.0`, `cryptography>=42` and `pyserial`; the app targets API 33, min API
24, `arm64-v8a`, and runs against the Reticulum shared instance on
`127.0.0.1:37428`.

## Architecture rules

- **Never edit `python/rns_portfwd/`.** Re-vendor from upstream and follow
  `vendor/VENDOR.md`. Run `diff -r` against upstream after any vendor update.
- **RNS is a process singleton.** Do not call `RNS.Reticulum.exit_handler()`.
  Do not construct `RNS.Reticulum` before a successful TCP preflight of the
  shared instance. Start it at most once, from the bridge executor (not the
  Android main thread). `bootstrap.apply_signal_patch()` makes
  `signal.signal()` a no-op off Python's main thread because
  `RNS.Reticulum.__init__` registers SIGINT/SIGTERM; without it Reticulum
  initialisation aborts under Chaquopy. `Reticulum` assigns its singleton
  before connecting; a failed handshake poisons the process.
- **RNS callbacks must not do socket I/O.** They may set an `Event`, update
  state under a lock and publish a bounded event. Session cleanup runs in the
  session worker.
- **The engine belongs to the process, not an Activity.** `PortfwdApplication`
  creates one `EngineHost`; it owns a single-thread executor for every Python
  call and polls `snapshot()`/`drain_events()` every ~100 ms, publishing a
  Kotlin `StateFlow<UiState>`. Activities/Composables only observe state and
  send commands; rotation, Back and language changes must never recreate or
  stop the engine. Never call a Python `PyObject` on the Android main thread.
- **The bridge is JSON primitives.** `python/portfwd_android/bridge.py` returns
  JSON strings for snapshots, events, profiles, validation and command
  results; Kotlin parses them with `kotlinx.serialization`. Pass JSON strings
  for lists rather than Kotlin collections (Chaquopy turns `ArrayList` into a
  Java object, not a Python list). Engine/validation errors cross as
  `{ok:false, error:{code, field, message, params}}`; UI copy lives in Android
  string resources and `UiText` maps codes/params to resources.
- **Back leaves the session running.** System Back closes dialogs/sheets first,
  then finishes the Activity; `PortfwdService` keeps the foreground notification
  and listeners alive. Stopping is explicit (top-bar/bottom Stop on the session
  screen) or via the notification action. Reopening the app while a session is
  active shows the session screen.
- **Notification stop is a broadcast**, not an activity extra:
  `PortfwdService` → `StopReceiver` → `StopSignal` → the `EngineHost` poll loop
  → `engine.stop()` on the bridge executor. The receiver does no I/O.
- **Transport liveness is live, not cached.** `Engine._transport_alive()`
  checks the `Local shared instance` interface `online` flag so the UI can show
  `Shared instance unavailable` while Columba is down. On the Connect screen the
  shared-instance banner appears only when `transport.state == "unavailable"`
  or `transport.error != null`; do not show a "Ready" banner when all is well.
- **One session at a time.** `Engine.connect()` rejects a second session.
  `Session.stop()` closes listeners, streams and the Link but leaves RNS alive.
- **Re-resolve on every attempt.** After a shared-instance outage the cached
  identity is still valid, but the RNS path table is not; always call
  `rns_ops.resolve_identity` before reopening the Link.
- **Listeners are loopback only**: `127.0.0.1` plus `[::1]` on the same logical
  port when available. Port `0` binds IPv4 first and reuses the real port for
  IPv6. Ports `1..1023` are rejected. A TCP and a UDP forward may share a port;
  duplicates are keyed on `(protocol, port)`.
- **UDP is one stream per local source.** `Session` keys datagram sessions on
  `(forward, listener socket, peer)` so replies leave from the socket the peer
  reached. The first datagram of a new peer is buffered (max 32, at most
  `max_streams` pending keys) while the stream opens. A first datagram that
  arrives while the session is rebuilding an idle Link is retried once on the
  replacement Link; the session compares `_rebuilds` before and after an
  attempt to tell "the Link is being replaced" from "there is no Link at all".
  A datagram that is finally discarded is counted in `stats["dropped"]` and
  published as `datagrams_dropped` with a reason, never dropped silently.
  Oversized datagrams are dropped, never fragmented or compressed; a full queue
  drops instead of blocking. Idle streams close after 60 s and reopen on the
  next datagram.
- **`password is None` means a public service.** Public forwards send an empty
  credential, are never registered as secrets, and the probe must not require a
  password. `/probe` decides the service protocol: a mismatch is a terminal
  `protocol_mismatch` configuration error, never an auth failure or a retry.
- **Secrets** live in the app sandbox under `files/portfwd/` (`profiles.json`,
  `0600`), are registered with `rns_portfwd.logging.register_secret()` and must
  never appear in logs, notifications or UI errors. The Kotlin bridge only
  receives forward passwords for profile editing; do not log them.
- **The device identity is opt-in and per profile.** `profiles.json` carries
  `identify` (default `False`); only then does `rns_ops.open_link` call
  `Link.identify()` on an established Link, from that callback and before
  `established.set()`, so no probe precedes the proof. The key lives in
  `files/portfwd/identity.id` (`0600`, one per device) and only its 32-hex hash
  is ever displayed. An identification race is expected: `/probe` is not
  deferred by the server, so `rns_ops.probe_request` re-identifies and retries
  a bounded number of times before reporting `auth`.
- **Link stamping is configured in one place.** `rns_ops.open_link` calls the
  vendor `configure_link_stamping()` right before creating the destination and
  the `Link`, for the session, every reconnect, `list` and `probe`.
  `stamp_mode` is `auto` (follow the advertised `stamp_cost`), `off` or `cost`.
  The vendor helper mutates process-global `Transport.ALWAYS_STAMP_LRS` /
  `LR_COST`, so never assume it survives a profile change: reconfigure on every
  attempt. An incapable local Reticulum is a terminal `stamp_unsupported`
  error, never a retry loop. Stamp generation happens in the session worker
  thread; on Android it forks workers (`Stamps.job_android_persistent`).
  A custom cost is capped at 16 by `validation.MAX_STAMP_COST` (cost N needs
  about 2**N attempts, so the vendor bound of 40 is days of work on a phone);
  `auto` still follows any advertised cost. `open_link(on_stamp=…)` reports the
  resolved cost before the `Link` is built so the session can publish the
  `stamping` state instead of an indeterminate "Opening Link…".
- **A Link that never carried a stream is rebuilt before its first use.** The
  vendored server tears down any Link that has not opened a stream within
  `--auth-timeout` (30 s by default), and neither `/probe` nor a Reticulum
  keepalive cancels that timer. `Session._wait_link()` therefore refreshes an
  unused Link older than `idle_refresh` (20 s default, `--idle-refresh` in the
  harness) through the normal reconnect path, and marks the Link as used once
  it is handed to a connection; a used Link is never refreshed.
- **UI strings live in Android resources**, `app/src/main/res/values/strings.xml`
  (English) and `values-es/strings.xml` (Spanish). Server names, hashes,
  backend names and backend log/error strings are never translated. The
  engine's `i18n.py`/`messages.py` and the Kivy translation catalog were
  removed; structured event/error/drop codes cross the bridge and `UiText.kt`
  maps them to resources. Keep both XML files key/placeholder-identical
  (`StringsParityTest` enforces it). Language selection (`system`/`es`/`en`) uses
  AppCompat per-app locales; changing it recreates the Activity, updates the
  foreground notification through `EngineHost.refreshLocalization()`, and must
  not restart the engine.
- **Icon/splash assets are generated, never hand-edited.** `tools/make_icons.py`
  derives Android legacy mipmaps, `drawable-nodpi/ic_launcher_foreground.png`,
  `mipmap-anydpi-v26/ic_launcher*.xml`, `drawable-nodpi/splash_logo.png` and
  `values/colors.xml` from `assets/icon/source/android_enchufe.png` (2x render
  of the SVG, plate centre 899.5,999.5 radius 860). `tests/unit/test_assets.py`
  enforces sizes, formats, transparency and theme wiring. `Theme.Portfwd.Splash`
  is a `Theme.SplashScreen` with white `windowSplashScreenBackground`; there is
  no Kivy presplash.
- **Manifest invariants**: `android:allowBackup="false"`, only the
  `INTERNET`/`FOREGROUND_SERVICE`/`WAKE_LOCK`/`POST_NOTIFICATIONS` permissions,
  the `dataSync` foreground service type on non-exported `PortfwdService`, and
  non-exported `StopReceiver`. They are declared directly in
  `app/src/main/AndroidManifest.xml`; there is no p4a hook. Target API stays 33
  for this change (API 34+ would need `FOREGROUND_SERVICE_DATA_SYNC` and faces
  Android 15 data-sync time limits).

## Layout

```
app/                                Android Gradle module
  build.gradle.kts                  Compose/Material3/Chaquopy config
  src/main/AndroidManifest.xml
  src/main/java/io/areche/portfwd/
    PortfwdApplication.kt           creates EngineHost once
    EngineHost.kt                   Python lifecycle, polling, command dispatch,
                                    service/notification sync, StopSignal
    Models.kt                       serializable bridge/snapshot/event models
    UiText.kt                       error/state/event/drop code -> resources
    LocaleHelper.kt                 per-app locale helper for contexts/resources
    MainActivity.kt                 Compose root + splash screen + view models
    ViewModels.kt                   ConnectViewModel (SavedStateHandle),
                                    SessionViewModel
    Theme.kt                        Material 3 dynamic/brand light+dark theme
    ui/PortfwdUi.kt                 screens, sheets, dialogs, root navigation
    service/PortfwdService.kt       foreground service, notification, wake lock
    service/StopReceiver.kt         non-exported stop broadcast receiver
    service/StopSignal.kt           one-shot flag consumed by EngineHost
  src/main/res/                     values/, values-es/, mipmaps, drawables
  src/test/                         JUnit + Robolectric tests
  src/androidTest/                  Chaquopy/RNS device tests
python/
  portfwd_android/
    bootstrap.py                    Android env/home + off-thread signal patch
    bridge.py                       JSON bridge used by EngineHost
    engine.py                       facade: transport, snapshot, events, list/probe
    session.py                      one session, probe, TCP streams, UDP datagram
                                    sessions, reconnect supervisor
    rns_ops.py                      resolve / open Link / identify / request helpers
    identity.py                     device identity file (0600) + public hash
    listeners.py                    dual IPv4/IPv6 loopback listeners (TCP and UDP)
    reticulum.py                    preflight + start-once RNS handling
    rns_config.py                   managed shared-instance config (0600)
    validation.py                   hash/name/port/protocol/password/stamp validation
    profiles.py                     profiles.json (0600)
    events.py                       bounded ordered event queue
    logbridge.py                    RNS/portfwd logs -> redacted events
  rns_portfwd/                      vendor (do not edit)
assets/icon/source/                 logo vector + 2x render
tools/make_icons.py                 regenerates Android icon/splash resources
tools/headless_engine.py            engine without Android
scripts/android-env.sh              resolves JDK/Python 3.11/SDK
scripts/                            setup-toolchain, build-apk, install-apk
tests/unit, tests/integration       Python engine tests
evidence/                           build/device evidence and checklist
vendor/VENDOR.md                    upstream commit + re-vendor procedure
```

## Commands

```bash
python3 -m pytest -q
python3 -m pytest -q -m "not integration"
ruff check python tools tests
scripts/setup-toolchain.sh
scripts/build-apk.sh
scripts/install-apk.sh
./gradlew :app:testDebugUnitTest
./gradlew :app:connectedDebugAndroidTest
openspec validate --all --strict
```

On this machine the `python3` shim can be broken for pyenv; use
`/home/areche/.pyenv/versions/3.11.14/bin/python` (or the working Python 3.11)
directly. `scripts/android-env.sh` finds a usable Python 3.11, JDK 17+/21,
and the Android SDK platform 36.

## Build notes

- Chaquopy pip pins live in `app/build.gradle.kts`: `rns==1.6.0`,
  `cryptography>=42.0.0`, `pyserial>=3.5`. They resolve to Android wheels from
  Chaquopy's index (`cryptography-42.0.8`, `cffi`, `chaquopy-libffi`).
  `pyc { src = false }` keeps Python source in the APK and avoids requiring an
  exact-minor host Python for precompilation.
- `app/src/main/python` is not used; `chaquopy { sourceSets { main { srcDir("../python") } } }`
  points at the repository `python/` tree.
- Gradle/AGP: Gradle 9.4.1, AGP 9.1.0, Kotlin 2.4.21, Compose BOM 2026.05.01.
  `compileSdk = 36`, `targetSdk = 33`, `minSdk = 24`, `arm64-v8a`.
- APK inspection:
  `unzip -l app/build/outputs/apk/debug/app-debug.apk | grep -E 'libpython|chaquopy'`;
  manifest: `/home/areche/Android/Sdk/build-tools/36.0.0/aapt2 dump xmltree ...`.

## Device workflow (POCO F2 Pro, `8ffbcdbf`)

- Columba must be running for the shared instance on `127.0.0.1:37428`.
  Verify with `adb -s 8ffbcdbf shell 'echo test | toybox nc -w 2 127.0.0.1 37428'`.
- Clean install: `adb -s 8ffbcdbf uninstall io.areche.portfwd` then
  `adb -s 8ffbcdbf install -t bin/portfwd-2.0.0-arm64-v8a-debug.apk` (the `-t`
  flag is needed for the debug test manifest on this device). Install with `-r`
  preserves profiles/identity because the sandbox layout is unchanged.
- `adb shell run-as io.areche.portfwd` inspects the sandbox:
  `files/portfwd/profiles.json`, `files/portfwd/identity.id` (both `0600`),
  `files/rns/` (RNS config/storage). Profiles can be seeded there to avoid
  typing on the device.
- Test a forward from the phone with
  `adb -s 8ffbcdbf shell 'printf hello | toybox nc -w 3 127.0.0.1 <port>'`;
  UDP with `toybox nc -u -w 3`.
- `adb shell input tap` coordinates are physical 1080x2400 pixels; use
  `uiautomator dump` bounds rather than eyeballing scaled screenshots.
- A notification stop can be exercised from the shade; the action is localized
  and uses a broadcast receiver. System Back from the session screen finishes
  the Activity while the session stays alive; reopening launches the session
  screen again.
- Language: top-bar Settings → System/Español/English. AppCompat recreates the
  Activity; the session and notification continue, the notification text
  changes language.
- Capture evidence in `evidence/` and update `evidence/README.md`.
- `pm clear io.areche.portfwd` removes profiles and the identity; reseed
  afterward if needed.
- When testing against a host `rns-portfwd-server` through `adb forward`
  (`tcp:37428` and `tcp:37429`), a server with `--allow-identity` needs working
  shared-instance RPC auth to see the identity proof; a bridged shared instance
  logs `digest sent was rejected` for RPC (portfwd forwarding itself does not
  use RPC). Verify allow-list integration on the Python harness/desktop rnsd.

## Known device facts

- App-uid `bind()` to port 80 fails with `EACCES`, so `<1024` stays invalid.
- Shared-instance RPC calls may log `digest sent was rejected`; portfwd does
  not use RPC and path resolution/forwarding/reconnection work.
- The foreground notification is `io.areche.portfwd` id 48, channel
  `portfwd_session`, with one localized «Stop»/«Detener» action.
- HyperOS auto-grants `POST_NOTIFICATIONS`; `pm revoke` reports an unknown
  permission, so the denied-permission branch is not reachable from adb on
  this ROM.
- Removing the task kills the process from `onTaskRemoved`; listeners and the
  notification disappear and the local port refuses connections.
- `TEST ONLY` `-t` is required when installing the debug APK on this device
  after `uninstall`.

## Testing notes

- Python unit tests must not initialize `RNS.Reticulum` directly (singleton).
  Use fakes for `reticulum.start_reticulum` or run the engine in a subprocess.
- Python integration tests launch a private `rnsd`, a real
  `rns-portfwd-server` and `tools/headless_engine.py`; they are marked
  `integration`. The harness can expose UDP and passwordless services
  (`udp_services`, `public_services`, `public_udp_services`) and drive UDP
  forwards (`udp_forwards`, `public_udp_forwards`); `tests/integration/test_udp_public.py`
  covers UDP round trips, per-source isolation, public forwards, protocol
  mismatches and UDP idle expiry.
- Identity tests use a temp `PORTFWD_CONFIG_DIR`; `identity.reset_cache()`
  between cases. `rns_ops` tests fake `RNS.Link`/`RNS.Destination`, never a
  `Reticulum` instance.
- Integration: `start_server(extra=["--allow-identity", "svc:<hash>",
  "--link-stamp-cost", "6"])` and `start_engine(extra=["--identity", path,
  "--stamp-mode", "auto"])` exercise both features without new harness
  helpers. The local `rns` must be 1.6.0 for stamping.
- Protocol-mismatch errors are terminal: assert the `protocol_mismatch` event
  and the exit code, not a retry.
- When changing UI strings, update `app/src/main/res/values/strings.xml` and
  `values-es/strings.xml` together; `StringsParityTest` enforces key and
  placeholder parity and `UiText` maps engine codes to those resources.
- Kotlin unit/Robolectric tests use `@Config(application = Application::class)`
  so the real `PortfwdApplication` does not start Chaquopy/EngineHost; do not
  launch `MainActivity` in Robolectric without providing a fake host.
- Instrumented tests (`connectedDebugAndroidTest`) need the real device and
  cover the Chaquopy bridge, `RNS.Stamps.job_android_persistent` stamping
  (cost 8.5, child cleanup) and preflight failure. They install/uninstall the
  app; reinstall the debug APK afterward.
- When changing the vendor or the protocol, re-run the full Python suite,
  Kotlin tests, device stamping test and rebuild; never patch
  `python/rns_portfwd/`.
