# RNS Portfwd for Android

A native Android client for [`rns-portfwd`](https://github.com/areche/rns-portfwd):
it forwards local TCP and UDP ports to named services exposed over Reticulum,
using the shared Reticulum instance already provided by Columba, MeshChat or
another Android app.

The UI is a Kotlin/Jetpack Compose/Material 3 Android app; the forwarding engine
is the headless Python engine under `python/portfwd_android/` plus an
unmodified vendor copy of `rns_portfwd` (`python/rns_portfwd/`, commit `ee2068a`).
The Python engine runs in-process with Chaquopy, and the UI only talks to it
through a typed JSON bridge.

Current version: `2.0.0` · License: GPL-3.0-or-later · Target: Android 7.0+,
`arm64-v8a`.

## Features

- Native Material 3 interface with dynamic color on Android 12+, brand palette
  fallback, system light/dark themes, per-app language (system / Español /
  English), accessibility labels and layout that survives rotation.
- One server at a time, one Reticulum `Link`, and many local forwards.
- TCP and UDP forwards, including passwordless public services; a TCP and a
  UDP forward may share the same local port.
- `forward`, `/list` and `/probe` from the phone; the service list shows each
  service's protocol and whether it asks for a password, and tapping a service
  prefills the forward editor.
- Local listeners only on `127.0.0.1` and `[::1]`; the logical port is shared
  by both families when IPv6 is available.
- Ephemeral local port `0`.
- Saved profiles with label, hash, forwards, optional list password and
  last-used ordering.
- Opt-in device identity per profile for servers that allow-list identity
  hashes; the app shows the 32-hex hash so it can be copied to the server, and
  stays anonymous when the switch is off.
- Automatic link-request stamping from the cost the server advertises, with a
  per-profile override (automatic, disabled or a custom cost up to 16), and a
  visible «Generating link stamp (cost N)…» state while the proof-of-work runs.
- A Link that has never carried a stream is rebuilt before its first forward
  once it is older than 20 s, so a server's authentication timeout cannot
  expire the Link while the app waits.
- Foreground service, persistent notification, wake lock and a localized
  «Stop»/«Detener» action; the session survives screen-off, backgrounding and
  leaving the app with Back. Stopping is explicit from the session screen (top
  bar or bottom button) or from the notification.
- Automatic path re-resolution and Link recovery after the shared-instance
  provider restarts.
- Secrets are stored only in the app sandbox (`profiles.json`, `0600`) and
  redacted from logs, errors and notifications.
- Launcher icon, adaptive icon and splash artwork generated from the project
  logo by `tools/make_icons.py`.

## How it works

```
app/                                Gradle Android module
  src/main/java/io/areche/portfwd/
    PortfwdApplication.kt           creates the process-wide EngineHost
    EngineHost.kt                   Chaquopy bridge, polling/events, service sync
    Models.kt / UiText.kt           typed bridge models and code -> resource text
    LocaleHelper.kt                 system/es/en per-app locale
    MainActivity.kt                 single Activity + Compose root
    ViewModels.kt                   Connect/Session view models (SavedStateHandle)
    Theme.kt                        Material 3 dynamic/brand theme
    ui/PortfwdUi.kt                 Connect, Session, Settings, sheets and dialogs
    service/PortfwdService.kt       foreground service, notification, wake lock
    service/StopReceiver.kt         notification stop broadcast -> StopSignal
  src/main/res/                     strings (en/es), mipmaps, splash theme
python/
  portfwd_android/
    bootstrap.py                    Android home/env + off-thread signal patch
    bridge.py                       JSON bridge for the UI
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
  rns_portfwd/                      vendor copy (do not edit)
assets/icon/source/                 logo vector + 2x render
tools/make_icons.py                 generates Android launcher/splash resources
tools/headless_engine.py            engine without the Android shell
scripts/                            setup-toolchain, build-apk, install-apk
tests/unit, tests/integration       Python engine tests
openspec/                           capability specs and change history
evidence/                           build/device evidence and checklist
vendor/VENDOR.md                    upstream commit + re-vendor procedure
```

Sequence: validate → TCP preflight of `127.0.0.1:37428` → start or reuse the
RNS singleton → resolve the server identity by hash → open one `Link` → probe
each service (and confirm its protocol) → open loopback listeners → multiplex
each accepted TCP socket as a stream, or map each local UDP peer to its own
datagram stream. If the Link dies, live streams close, listeners stay open, and
the engine re-resolves the path and reopens the Link with 1–60 s backoff. The
Activity observes an application-scoped `EngineHost`; rotation, Back and
language changes do not restart the engine or stop a listening session.

## Requirements

- Android 7.0 (API 24) or newer, `arm64-v8a`. Target API 33.
- A provider with a Reticulum shared instance listening on TCP
  `127.0.0.1:37428` (Columba is tested).
- A server running `rns-portfwd-server` reachable over the mesh.
- For building: JDK 17+ (JDK 21 recommended), Android SDK platform 36 and
  build-tools 36.0.0, and a host Python 3.11 with pip. `scripts/android-env.sh`
  locates them; see Build.

The client is anonymous by default: it resolves the server's public identity by
hash and sends no identity of its own. Enabling «Identify this device» on a
profile creates a device identity in the app sandbox
(`files/portfwd/identity.id`, `0600`) and presents it on every Link for that
profile, which is what a `--allow-identity SERVICE:HASH` allow-list checks. The
app only ever shows the 32-hex hash, so it can be copied to the server
operator. Server-side enumeration is private and needs the server's
`--list-password`.

## Build

The toolchain is pinned in Gradle/Chaquopy: Gradle 9.4.1, Android Gradle Plugin
9.1.0, Kotlin 2.4.21, Chaquopy 17.0.0 with Python 3.11, `rns==1.6.0`,
`cryptography>=42.0.0` (Android native wheel) and `pyserial>=3.5`.

```bash
scripts/setup-toolchain.sh   # resolves JDK, Python 3.11, Android SDK/NDK
scripts/build-apk.sh         # → bin/portfwd-2.0.0-arm64-v8a-debug.apk
scripts/install-apk.sh       # installs and launches on the connected device
```

The first build downloads the Chaquopy Python runtime and Android wheels (and
Gradle dependencies if not cached). `scripts/android-env.sh` can also be
sourced manually to export `JAVA_HOME`, `ANDROID_HOME` and a working
`python3.11`. `local.properties` is machine-local and ignored by git.

The APK bundles CPython 3.11 and the Python packages under
`assets/chaquopy/`; verify what was packaged with:

```bash
unzip -l bin/portfwd-2.0.0-arm64-v8a-debug.apk | grep -E 'libpython|chaquopy'
```

The app permissions are only `INTERNET`, `FOREGROUND_SERVICE`, `WAKE_LOCK` and
`POST_NOTIFICATIONS`. `android:allowBackup="false"` is set in the manifest.

## Use

1. Start Columba (or another shared-instance provider) and wait until it is
   connected to the mesh.
2. Open **RNS Portfwd**, enter the server hash, add at least one forward
   (service name, local port, TCP or UDP, and either a service password or the
   public switch), and press **Connect**.
3. Connect any app on the phone to `127.0.0.1:<local port>` (or `[::1]`).
4. Use the top-bar or bottom **Stop** button, or the notification action, to
   stop. Back leaves the app while a listening session continues.

«Identify this device» is off by default. Switching it on presents the device
identity on every Link of that profile; press «View identity» to read the
32-hex hash that the server needs in `--allow-identity SERVICE:HASH`.
«Link stamping» defaults to «Automatic», which follows the cost the server
advertises; use «Disabled» for diagnostics or «Custom cost» (0-16) when the
announcement is missing. The cap is deliberate: cost N needs about 2**N stamp
attempts, so 16 is a fraction of a second and 40 would be days; «Automatic»
still follows any advertised cost.

`List services` needs the server's `--list-password`; each row shows the
protocol and whether the service asks for a password. `Probe` (play icon on a
forward row) validates one forward: with a public forward it sends an empty
credential, and a service that still wants a password is reported as an
authentication failure. Tapping a listed service pre-fills the forward editor,
including the protocol and the public switch. Profiles are saved on the first
successful connection and can also be saved explicitly.

A forward whose protocol does not match the server's service fails before any
local port is opened and is reported as a configuration error, so a UDP service
is never silently reached over TCP.

Service passwords are stored in clear text inside the app's private sandbox
(`files/portfwd/profiles.json`, mode `0600`). Public forwards store `null`.
Android backup is disabled. Uninstalling the app removes the profiles and the
identity. The data layout is not migrated from older Kivy installs; a clean
install is expected.

## Tests

```bash
python3 -m pytest -q                      # Python engine unit + integration
python3 -m pytest -q -m "not integration" # engine unit only
ruff check python tools tests
./gradlew :app:testDebugUnitTest          # Kotlin/Robolectric unit tests
./gradlew :app:connectedDebugAndroidTest  # device bridge/stamping tests
```

Python integration tests start a private `rnsd`, a real `rns-portfwd-server`
and the headless engine; they cover `list`, `probe`, two concurrent forwards, a
4 MiB binary transfer, half-close, authentication failure, port conflicts,
disabled enumeration, UDP round trips (IPv4 and IPv6), per-source UDP isolation,
public TCP/UDP forwards, mixed public/private links, protocol mismatches, UDP
idle expiry, identity allow-lists and link-request stamping. Python unit tests
cover validation, profiles, events, redaction, listeners (TCP and UDP), RNS
startup, identity storage, and the Link identify/stamp wiring.

Kotlin unit tests cover `UiText` code/parameter mapping, English/Spanish
string-resource parity, snapshot/profile/event serialization, Connect/Session
view models with `SavedStateHandle`, navigation, manifest invariants,
`StopReceiver`/`StopSignal` and the foreground service intent/notification
basics. Instrumented tests on the device cover the Chaquopy bridge, RNS 1.6
stamping through `job_android_persistent` (real cost 8.5, child cleanup), and
the shared-instance preflight failure path.

`tools/headless_engine.py` runs the engine without Android against a private
Reticulum instance:

```bash
python3 tools/headless_engine.py <hash> \
  --forward echo:2222:secret \
  --forward-udp dns:5353:secret \
  --forward-public web:8080 \
  --configdir /path/to/private-rns \
  --shared-port <port> --control-port <port>
```

`--udp-idle-timeout` shortens the datagram idle timeout for tests.
`--identity PATH` identifies the Link with a saved identity (created if
missing), `--stamp-mode auto|off|cost` with `--stamp-cost <0-16>` mirrors the
profile stamp controls, and `--idle-refresh SECONDS` overrides the 20 s
unused-Link refresh so a server with a short `--auth-timeout` can be tested
quickly.

## Device verification

Verified on a POCO F2 Pro (Android 13 / HyperOS) with Columba as the shared
instance and a `rns-portfwd-server` over Reticulum:

- clean install and native Material 3 UI;
- profile load/save/edit and compact forward rows;
- stamped Link (server `--link-stamp-cost 8`);
- private and public TCP/UDP round trips;
- `list` and `probe`;
- identity hash dialog, clipboard copy and `0600` identity file;
- language switch during an active session with localized notification;
- Back leaves a listening session alive; reopening returns to the session;
- rotation keeps the session and form state;
- notification stop action removes listeners and the service;
- task removal kills the process from `onTaskRemoved`;
- opening the app before Columba shows the shared-instance error, then
  connecting works without restarting after Columba starts.

Evidence, logs and the checklist are in [`evidence/README.md`](evidence/README.md).

## Known limitations

- The server, reverse forwarding, multiple simultaneous servers, TCP
  resumption after a link loss, VPN, LAN exposure and autostart are out of
  scope.
- UDP datagrams are never fragmented: anything larger than the negotiated
  channel maximum is dropped and logged, and a full queue drops instead of
  blocking. There is no per-forward UDP tuning.
- A UDP stream with no traffic for 60 s is closed; the next datagram from the
  same local source opens a fresh stream, so applications see a pause, not an
  error.
- A UDP datagram that arrives while the session is rebuilding an idle Link is
  retried once on the replacement Link, so the first datagram after a pause is
  normally delivered. When it cannot be delivered the forward's dropped counter
  grows and the activity log says how many datagrams were discarded and why.
- Local ports below 1024 are rejected. On the reference device an app-uid
  `bind()` to port 80 fails with `EACCES`, so the conservative validation is
  correct.
- The shared instance may log `RPC failed ... digest sent was rejected` while
  setting destination data use. Portfwd does not use RPC; path resolution,
  forwarding and reconnection still work.
- HyperOS auto-grants `POST_NOTIFICATIONS` and does not expose it to
  `pm revoke`; the denied-permission fallback is implemented but was not
  triggerable in device testing.
- `rns` is pinned to `1.6.0`: identity allow-lists need `Link.identify()`
  (already in 1.5) and link-request stamping needs the native stamp modules
  from 1.6. On Android, stamp generation forks worker processes; the Chaquopy
  instrumented test verifies `RNS.Stamps.job_android_persistent` and child
  cleanup, and a pin change must be re-validated on the device.
- Stamp cost is taken from the server announcement (portfwd app data or the
  native announce). If a server enforces stamps without advertising a cost,
  the connection times out; set a custom cost in the profile.
- A server closes any Link that has not opened a stream within its
  `--auth-timeout` (30 s default). The app rebuilds a Link that has never
  carried a stream before the first forward, so a session left idle still
  works; only a first forward that arrives in the last seconds before the
  server deadline could hit the old race, which is why the refresh threshold
  stays at 20 s.
- Target API remains 33 for this change; moving to API 34+ adds
  `FOREGROUND_SERVICE_DATA_SYNC` declarations and Android 15 data-sync
  foreground-service time limits.

## License

GPL-3.0-or-later. The app includes the GPL-licensed `rns-portfwd` package;
see `LICENSE` and `vendor/VENDOR.md`.
