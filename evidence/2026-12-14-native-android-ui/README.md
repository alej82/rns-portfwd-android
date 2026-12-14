# 2026-12-14 — native Android UI (Kotlin/Compose + Chaquopy)

Device: POCO F2 Pro (`8ffbcdbf`), Android 13 / HyperOS, `arm64-v8a`.
Build: `bin/portfwd-1.0.0-arm64-v8a-debug.apk`, Gradle 9.4.1 / AGP 9.1.0,
Kotlin 2.4.21, Compose BOM 2026.05.01, Chaquopy 17.0.0 / CPython 3.11,
`rns==1.6.0`, `cryptography 42.0.8`.
Shared instance: Columba (`network.columba.app`) on `127.0.0.1:37428`.
Test server: `rns-portfwd-server` attached to the device shared instance
(`adb forward tcp:37428`/`tcp:37429`), hash
`95229629d9c803ba289eae3fd17e1088`, four services (`echo`, `uecho`, `web`,
`upub`), `--list-password listpass`, `--link-stamp-cost 8`.

## What is verified here

| # | Check | Result |
| --- | --- | --- |
| 1 | Clean uninstall/install and native Material 3 launch | pass — `connect-compact-forwards.png` |
| 2 | No "Ready" banner when the shared instance is available; error banner when unavailable | pass |
| 3 | Seeded profile loads label, hash, list password, identity switch and forwards | pass |
| 4 | Compact single-row forward cards with probe/edit/delete icons | pass — `connect-compact-forwards.png` |
| 5 | Probe dialog succeeds against a stamping server (`echo`) | pass — `probe-dialog.png` |
| 6 | Service list sheet shows protocol and password requirements | pass — `service-list-sheet.png` |
| 7 | Auto stamping resolves the advertised cost 8 and reaches listening | pass — server log `link established` on a `--link-stamp-cost 8` server; `session-listening-top-stop.png` |
| 8 | Private TCP and public TCP round trips | pass — `echo` 2222 and `web` 2224 echoed payloads |
| 9 | Private UDP and public UDP round trips | pass — `uecho` 2223 and `upub` 2225 echoed payloads; server log shows `stream uecho opened`, `stream upub opened` |
| 10 | Top-bar and bottom Stop buttons stop the session and remove the service | pass — top-bar Stop visible in `session-listening-top-stop.png`; Stop returns to Connect and `PortfwdService` disappears |
| 11 | Foreground notification shows localized listening text with forward count | pass — `Reenviando 4 puerto(s)` (es) and `Forwarding 4 port(s)` (en) |
| 12 | Notification stop action stops the session while the Activity exists | pass — shade action `Stop`, service count 0, UI shows `Stopped` |
| 13 | Language switch during an active session updates UI and notification, keeps session | pass — `session-english-during-switch.png`, `en-session` still forwarded |
| 14 | Back leaves a listening session alive; reopening shows Session | pass — Activity left, service remained, `after-back` forwarded, reconnect screen showed `Listening` |
| 15 | Rotation keeps the session and screen | pass — `session-landscape.png` |
| 16 | Identity file created `0600`; hash dialog shows 32-hex hash and copy | pass — `identity-dialog.png`; `files/portfwd/identity.id` 64 bytes `-rw-------` |
| 17 | Manifest invariants in built APK | pass — allowBackup=false, dataSync service, non-exported StopReceiver, four permissions only |
| 18 | Chaquopy bridge + RNS 1.6 Android stamper (`job_android_persistent`, cost 8.5, child cleanup) | pass — `connectedDebugAndroidTest` 3/3 |
| 19 | Shared-instance preflight failure does not construct Reticulum | pass — instrumented test |
| 20 | Clean install APK without Kivy/p4a | pass — APK is 45 MB debug, CPython/Chaquopy assets, no libpybundle/SDL |

Notes:

- The task-removal path (`PortfwdService.onTaskRemoved` → stop + kill process) was
  ported 1:1 from the previous Java service; the existing device fact still
  applies (MIUI Recents swipe is not reliably automatable via adb input). The
  notification stop and explicit stop paths were verified directly.
- A allow-list end-to-end pass against a bridged shared instance is sensitive
  to shared-instance RPC auth (`digest sent was rejected`), which portfwd does
  not use for forwarding; identity allow-list integration is covered by the
  Python integration suite against a private rnsd/server.
- `POST_NOTIFICATIONS` is auto-granted by HyperOS, so the denied-permission UI
  branch could not be triggered from adb.

## Build and test commands

```
$ scripts/setup-toolchain.sh
python3.11: .../.build-venv/bin/python3.11 (Python 3.11.14)
JAVA_HOME: /usr/lib/jvm/java-21-openjdk-amd64 (openjdk 21.0.13.1)
ANDROID_HOME: /home/areche/Android/Sdk (platform 36, build-tools 36.0.0)
NDK: /home/areche/Android/Sdk/ndk/27.2.12479018
wrapper: Gradle 9.4.1, Android Gradle Plugin 9.1.0, Kotlin 2.4.21, Chaquopy 17.0.0

$ scripts/build-apk.sh
BUILD SUCCESSFUL
built: bin/portfwd-1.0.0-arm64-v8a-debug.apk

$ python3 -m pytest -q
197 passed in 72.04s

$ ruff check python tools tests
All checks passed!

$ ./gradlew :app:testDebugUnitTest
BUILD SUCCESSFUL

$ ./gradlew :app:connectedDebugAndroidTest
Starting 3 tests on POCO F2 Pro - 12
Finished 3 tests on POCO F2 Pro - 12
BUILD SUCCESSFUL
```

## Screenshots

- `connect-compact-forwards.png` — Connect screen with compact forward rows.
- `probe-dialog.png` — successful probe result for `echo`.
- `service-list-sheet.png` — server service list with protocol/password labels.
- `identity-dialog.png` — 32-hex device identity dialog.
- `session-listening-top-stop.png` — listening session with top-bar Stop.
- `session-english-during-switch.png` — active session after language switch.
- `session-landscape.png` — session in landscape.
- `host-server.log` — host test server log showing stamped Links and streams.
