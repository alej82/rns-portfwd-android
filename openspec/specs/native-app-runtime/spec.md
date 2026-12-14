# native-app-runtime Specification

## Purpose
Defines how the native Android app hosts the existing Python forwarding engine in-process, runs sessions independently of the Activity, maintains the foreground service and notification lifecycle, and preserves the engine's singleton, threading, secret and stop semantics.
## Requirements
### Requirement: Bundled engine and protocol parity

The Android app SHALL embed the existing Python forwarding engine and its pinned RNS 1.6.0 protocol stack in the application process. The vendored protocol copy MUST remain unmodified, and all existing TCP, UDP, public-forward, identity, link-stamping, link-refresh, reconnect and error behaviors MUST continue to produce the same engine snapshots and events as before the UI replacement.

#### Scenario: Existing engine integration suite
- **WHEN** the engine unit and integration test suites run against a private Reticulum instance and server
- **THEN** they pass without protocol or behavioral changes

#### Scenario: Stamped Link on Android
- **WHEN** the user connects to a server that advertises a link-request stamp cost
- **THEN** stamp generation runs through the bundled RNS Android worker path without blocking the UI and the session reaches listening

#### Scenario: Shared instance unavailable
- **WHEN** no Reticulum shared instance is listening on `127.0.0.1:37428` at startup
- **THEN** the app starts normally, displays the translated unavailable status, allows profile editing and reports the translated error if connecting is attempted

### Requirement: Process-wide engine ownership

The engine SHALL be owned by an application-level runtime shared by Activities and the foreground service, not by an Activity or composable. It MUST start at most once per process after the shared-instance preflight succeeds or reports unavailable, MUST keep the RNS singleton discipline, and MUST deliver state and events to the UI without requiring the Activity to be alive.

#### Scenario: Rotation during configuration
- **WHEN** the device rotates while the user has unsaved form values
- **THEN** the Activity is recreated with the same form state and the engine is not restarted

#### Scenario: Activity destroyed while listening
- **WHEN** the Activity is destroyed while a session is listening
- **THEN** the engine session continues running and a newly created Activity observes the current session state

#### Scenario: Failed preflight is not retried as a poisoned singleton
- **WHEN** the shared-instance preflight fails
- **THEN** the RNS stack is not initialized and a later connection attempt performs a fresh preflight

### Requirement: Non-blocking typed bridge

Communication between the UI layer and the Python engine SHALL cross a narrow typed boundary carrying engine snapshots, structured events and explicit commands. Snapshot polling or event consumption MUST run off the main thread, and engine callbacks MUST NOT perform socket I/O. The UI MUST remain responsive during connection, slow stamping, listing, probing and reconnection.

#### Scenario: Slow stamp generation
- **WHEN** stamping takes several seconds
- **THEN** the visible stamping progress updates and scrolling or navigation remains responsive

#### Scenario: Listing in progress
- **WHEN** listing services is in flight
- **THEN** the UI shows a pending indicator and can be cancelled or dismissed without blocking other UI actions

#### Scenario: Engine command error
- **WHEN** a command is rejected with an engine error code and field
- **THEN** the bridge returns the structured code/field/params to the UI instead of a pre-localized string

### Requirement: Foreground session lifecycle and notification

An active session SHALL be accompanied by a foreground service with a data-sync service type, a low-importance notification channel, a partial wake lock and a localized persistent notification. The notification MUST show connecting, listening with forward count, or reconnecting text, MUST open the app when tapped, and MUST include a localized stop action implemented as a broadcast to a non-exported receiver. Notification and system-facing strings SHALL update when the app language changes.

#### Scenario: Session enters foreground
- **WHEN** a connection attempt starts
- **THEN** the foreground service starts before the attempt and the notification shows the translated connecting state

#### Scenario: Listening notification
- **WHEN** the session reaches listening with three forwards
- **THEN** the notification shows the translated listening text including the forward count and the localized stop action

#### Scenario: Reconnect notification
- **WHEN** the link is lost and the session enters reconnecting
- **THEN** the notification text updates to the translated reconnecting state

#### Scenario: Notification stop
- **WHEN** the user taps the notification stop action while the app Activity is resumed
- **THEN** the receiver signals the runtime, the session worker stops the session, listeners close and the notification is removed

#### Scenario: Secrets never in notification
- **WHEN** a forward has a password or a profile has a list password
- **THEN** neither appears in any notification, notification channel label or log

### Requirement: Session continuity and termination

An active session MUST continue when the user leaves the app with back, home or screen-off. Task removal from Recents SHALL stop the session and process as before. A stopped or terminally failed session SHALL remove the foreground notification and close listeners. Stopping MUST be idempotent and must not call the RNS exit handler or poison the singleton.

#### Scenario: Back then reopen
- **WHEN** the user presses back during a listening session and reopens the app
- **THEN** the session is still listening and the active-session screen shows its current counters

#### Scenario: Task removed
- **WHEN** the user swipes the app task from Recents during a session
- **THEN** the process terminates, the notification disappears and local ports refuse connections

#### Scenario: Terminal error cleanup
- **WHEN** the session fails with an authentication or protocol-mismatch error
- **THEN** the notification is removed, listeners are closed and reopening the app shows the translated error on the configuration screen

#### Scenario: Stop while stopped
- **WHEN** stop is requested more than once or after the session already stopped
- **THEN** no error is shown and RNS remains alive for a later connection

### Requirement: On-device file layout and secret handling

The app SHALL pass its private files directory to the Python engine so profiles, settings and identity remain under the app sandbox with owner-only `0600` permissions, and RNS/runtime state stays inside a writable app directory. The UI MUST NOT log or display stored passwords or private identity material; public identity hashes, server hashes and service names may be shown.

#### Scenario: Profile file permissions
- **WHEN** the user saves a profile containing a private forward password
- **THEN** `profiles.json` is written with mode `0600` in the app private files directory

#### Scenario: Identity persistence
- **WHEN** the user enables identifying, restarts the app and connects again
- **THEN** the same identity hash is presented and only the 32-hex public hash is visible in the UI

#### Scenario: Crash or log inspection
- **WHEN** application logs, UI state dumps or notification content are inspected after a private connection
- **THEN** no forward password, list password or private key material appears

### Requirement: Android manifest and permission invariants

The app manifest SHALL keep `android:allowBackup="false"`, declare the `dataSync` foreground service type, keep the stop receiver non-exported and request only the internet, foreground-service, wake-lock and notification permissions. Notification permission SHALL be requested on Android 13 and newer; a denied permission MUST not prevent a session from running and SHALL show the translated informational notice.

#### Scenario: Fresh install on Android 13
- **WHEN** the user first starts a connection
- **THEN** the app requests notification permission and proceeds with the session regardless of the answer

#### Scenario: Manifest inspection
- **WHEN** the built APK manifest is inspected
- **THEN** backup is disabled, the service declares the `dataSync` foreground-service type, the stop receiver is not exported and no extra dangerous permissions are requested

#### Scenario: Task removal keeps foreground service semantics
- **WHEN** the app is swiped from Recents
- **THEN** task removal terminates the session rather than leaving an orphaned foreground service

