# native-android-ui Specification

## Purpose
Defines the complete native Android interface for RNS Portfwd: profile and forward configuration, identity and stamping controls, discovery, the active-session view and settings, with Material theming, accessible semantics and localized copy while every existing engine capability remains reachable.
## Requirements
### Requirement: Complete native screen flow

The app SHALL provide a native Android interface covering profile selection and editing, server hash and list password, identity controls, stamp configuration, forward management, service listing, single-forward probing, the active session view and settings. Every action available before this change MUST remain reachable from the native interface.

#### Scenario: First launch without saved profiles
- **WHEN** the user opens the app with no saved profiles
- **THEN** the configuration screen is shown with an empty profile state, empty server and forward fields, and the shared-instance status

#### Scenario: Existing active session on launch
- **WHEN** the app is opened while a session is already listening or reconnecting in the background
- **THEN** the active-session screen is shown instead of the configuration screen

#### Scenario: Settings reachable from both states
- **WHEN** the user opens settings from the configuration or session screen
- **THEN** language, version, license and password-storage notice are shown, and back returns to the screen that was active

### Requirement: Profile management

The interface SHALL let the user choose, create, save and delete profiles. A profile selector MUST list saved profiles in last-used order, disambiguating duplicate labels with a hash prefix, and selecting a profile MUST populate the label, server hash, list password, identity switch, stamp configuration and forwards. A newly saved profile or the profile saved after a successful connection MUST become the selected profile, and a failed validation MUST display the translated error without losing entered values.

#### Scenario: Selecting a saved profile
- **WHEN** the user picks a profile from the selector
- **THEN** all of its configuration fields and forwards are populated and the previous transient status is cleared

#### Scenario: Saving an invalid profile
- **WHEN** the user saves a profile with an invalid hash or forward
- **THEN** the existing field values remain and a translated validation error is displayed

#### Scenario: Deleting the selected profile
- **WHEN** the user deletes the selected profile
- **THEN** the form resets to a new profile and the profile is removed from the selector

### Requirement: Forward editor and validation

The forward editor SHALL support service name, local port, protocol (`tcp` or `udp`), and either a password or a public-service switch; a public forward MUST hide and disable the password field and MUST NOT validate a password. Validation errors MUST be shown in translated form, duplicate `(protocol, port)` pairs MUST be rejected while a TCP and UDP forward may share a port, and forward add, edit and remove actions MUST be locked while a session is active. Forward rows SHALL show name, port or ephemeral indicator, protocol and public state without ever displaying a stored password.

#### Scenario: Editing a public UDP forward
- **WHEN** the user opens an existing public UDP forward
- **THEN** the protocol is UDP, the public switch is on, no password field is shown and saving keeps the forward passwordless

#### Scenario: Switching back to private without password
- **WHEN** the user turns the public switch off, leaves the password empty and saves
- **THEN** the editor refuses to save and shows the translated password-required error

#### Scenario: Duplicate port across protocols
- **WHEN** the user adds a UDP forward on the same port as an existing TCP forward
- **THEN** both forwards are accepted

#### Scenario: Add while connected
- **WHEN** a session is active and the user attempts to add or remove a forward
- **THEN** the action is refused with the translated locked-configuration message

### Requirement: Discovery and probe feedback

Listing services SHALL require the entered list password and SHALL present each returned service with its name, protocol and translated password-required or public label, plus a translated empty state. Selecting a service MUST open the forward editor prefilled with its name, protocol and public state. Probing a forward SHALL show a pending state and then either the service metadata or a translated failure reason; neither operation may block the interface.

#### Scenario: Listing services
- **WHEN** the user lists services against a server with exposed services
- **THEN** each row shows the service name, upper-case protocol and translated authentication requirement

#### Scenario: Listing rejected
- **WHEN** listing fails because the list password is wrong or enumeration is disabled
- **THEN** the specific translated message is shown and no service rows are invented

#### Scenario: Probe succeeds
- **WHEN** probing a passwordless public forward succeeds
- **THEN** the result shows the service name, protocol and public state

#### Scenario: Probe protocol mismatch
- **WHEN** probing fails because the service protocol differs from the configured forward protocol
- **THEN** the translated protocol-mismatch message naming both protocols is shown

### Requirement: Identity controls in the native interface

The identity switch SHALL be off by default for new profiles and per profile. The identity action MUST show the 32-hex device hash in a dialog with a copy action, MUST show a confirmation after copying, and MUST never expose private key material. Identity lookup failures MUST be shown as a translated error.

#### Scenario: View and copy device identity
- **WHEN** the user opens the identity dialog and presses copy
- **THEN** the dialog shows only the 32-hex hash, the clipboard receives it and a copied confirmation appears

#### Scenario: Identity lookup fails
- **WHEN** the identity hash cannot be read
- **THEN** a translated identity error is displayed without crashing the interface

### Requirement: Stamping controls and progress

The profile form SHALL offer automatic, disabled and custom-cost stamp modes. The custom cost field MUST be enabled only for custom mode, validated as a finite number from 0 to 16, and its label and hint MUST state that bound. While stamping runs, the interface SHALL show the resolved cost in the translated stamping progress text; a zero cost MUST not show a stamping state.

#### Scenario: Custom cost out of range
- **WHEN** the user selects custom cost and enters a negative, non-numeric or greater-than-16 value
- **THEN** connecting is refused with the translated range error and no session starts

#### Scenario: Stamp progress
- **WHEN** the session reports stamping at cost 8
- **THEN** the connect status shows the translated progress text containing cost 8

### Requirement: Active-session screen

The active-session screen SHALL show the session state, link status, shared-instance availability, retry attempt and countdown when applicable, each forward with name, bound port, protocol, public state, stream count, byte counters and IPv6-degraded marker, aggregate counters, and a bounded activity log. Log lines MUST be translated from structured event codes, MUST omit secrets and payload bytes, and MUST identify dropped datagrams with a translated reason. The screen SHALL offer an explicit stop action and settings.

#### Scenario: Listening session
- **WHEN** the session reaches listening state
- **THEN** the screen shows the translated listening state, link active, transport address and every forward with its resolved port

#### Scenario: Reconnect countdown
- **WHEN** the session is reconnecting with a retry delay
- **THEN** the translated retry attempt and remaining seconds are shown

#### Scenario: Dropped datagram log
- **WHEN** the engine discards buffered datagrams after a link failure
- **THEN** the log shows a translated drop line with the count and reason and no payload content

#### Scenario: Session error returns to configuration
- **WHEN** a session fails terminally before or during listening
- **THEN** the configuration screen is shown with the translated terminal error and the session is no longer active

### Requirement: Native theming and accessibility

The app SHALL use a Material 3 interface that follows the system light or dark theme, uses dynamic system color on Android 12 and newer and a brand-derived fallback palette otherwise. Interactive controls MUST expose accessible names, password fields MUST be masked, and the layout MUST remain operable under system font scaling.

#### Scenario: System dark theme
- **WHEN** the device switches between light and dark system theme
- **THEN** the interface updates without losing an active session or unsaved form values

#### Scenario: Dynamic color availability
- **WHEN** the app runs on Android 12 or newer with dynamic color available
- **THEN** the interface uses the system palette; on older versions it uses the brand fallback palette

#### Scenario: Password masking
- **WHEN** a private forward is opened in the editor
- **THEN** the password field masks its value and exposes a password-field accessibility label

### Requirement: Android resource localization

User-facing interface text SHALL be provided by Android resources in English and Spanish. The engine SHALL provide stable error, state, event and drop codes with parameters, and the interface SHALL translate them; identifiers such as profile labels, server hashes, service names, protocols and backend error strings MUST remain untranslated. Choosing system, Spanish or English in settings SHALL persist the preference, update all visible UI text, the notification and system-facing labels, and MUST NOT restart an active session.

#### Scenario: Switch to English during a session
- **WHEN** the user changes language from Spanish to English while listening
- **THEN** the interface and active notification text switch to English and the session stays connected

#### Scenario: Server name stays verbatim
- **WHEN** the server returns a service name with mixed case and punctuation
- **THEN** the name is displayed exactly as returned in both languages

#### Scenario: Unknown error code
- **WHEN** the engine reports an error code without a specific resource mapping
- **THEN** the UI shows a translated generic error and preserves the original code/message for diagnostics

### Requirement: Back navigation keeps sessions alive

System back from configuration or settings SHALL leave the app; back from an active session SHALL also leave the app while the session continues in the foreground notification. Back MUST close an open dialog, sheet or editor first. Stopping a session SHALL require the explicit stop action or the notification stop action; reopening the app while the session runs SHALL return to the active-session screen.

#### Scenario: Back during an active session
- **WHEN** the user presses system back on the active-session screen
- **THEN** the Activity leaves the foreground, the foreground notification remains and the listening session continues serving local ports

#### Scenario: Back closes a dialog first
- **WHEN** a forward editor or identity dialog is open and the user presses back
- **THEN** only the dialog closes and the underlying screen remains

#### Scenario: Explicit stop
- **WHEN** the user presses the stop action on the session screen
- **THEN** the session stops, the notification and listeners disappear and the configuration screen is shown

