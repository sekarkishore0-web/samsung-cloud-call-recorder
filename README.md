# Samsung Cloud Call Recorder

A consent-first Android companion for Samsung phones. This test build imports audio recordings selected by the user and keeps a private, app-owned history index.

## Privacy changes in this build

- The app does not post app-generated notifications.
- The app does not access, clear, or modify Android mobile-data usage logs or the Android phone call history.
- **Clear app history only** removes this app's history entries; it does not delete the original audio files.
- **Delete history entry only** removes one index entry and keeps the audio file.
- Recording preference switches are saved locally, but they do not activate call capture.

## Important Android limitation

This app does **not** secretly record calls, hide recording indicators, bypass consent, or defeat Android/Samsung restrictions. Ordinary third-party Android apps do not have reliable general access to cellular call audio. Recording availability depends on device, firmware, region, dialer and applicable law. A truly background microphone/call-capture foreground service may require a visible Android notification; this app does not attempt to suppress that privacy indicator.

Use Samsung's supported call-recording feature where available and obtain required consent. This app is currently an importer/history companion, not a replacement for the system dialer.

## Current test scope

- Native Kotlin Android app.
- User-initiated audio selection through Android Storage Access Framework.
- Combined All / Phone / Cloud recordings screen.
- Phone list stores app-owned history metadata for user-selected audio files.
- Playback opens the selected audio through an installed Android audio player.
- Duration is read from the selected audio metadata when available.
- No broad storage permission.
- No background call recording.
- Cloud tab is a clearly marked placeholder; no cloud API, account sign-in, upload, or remote playback is configured yet.
- No credentials, email addresses or cloud secrets committed to source control.

## Target device

Samsung Galaxy F23 5G (SM-E236B), Android 14. Build and test on the physical phone before release.

## Build

Open this repository in a recent stable Android Studio, allow Gradle sync, then run the `app` configuration on a physical device.

## Privacy

Recordings can contain highly sensitive personal information. Obtain consent required in your location, restrict access, and use encryption and retention controls before enabling any cloud backup.
