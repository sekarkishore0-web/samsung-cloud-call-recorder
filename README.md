# Samsung Cloud Call Recorder

A consent-first Android companion for Samsung phones. The initial MVP imports audio recordings that the device's supported recorder has already created, then provides a foundation for secure cloud backup and email notifications.

## Important Android limitation

This app does **not** secretly record calls, hide recording indicators, bypass consent, or attempt to defeat Android/Samsung restrictions. Android does not provide ordinary third-party apps with reliable access to cellular call audio. Recording availability depends on the device, firmware, region, dialer, and applicable law.

Use Samsung's supported call-recording feature where it is available, and obtain the consent required in your location. This app is an importer/backup companion, not a replacement for the system dialer.

## Current starter scope

- Native Kotlin Android app.
- User-initiated audio-file selection through Android's Storage Access Framework.
- No broad storage permission and no hidden background recording.
- No credentials, email addresses, or cloud secrets committed to source control.
- Cloud upload and email notification require a backend endpoint and account configuration; these are not enabled until configured.

## Target device

Samsung Galaxy F23 5G (SM-E236B), Android 14. The project uses a conservative Android compatibility baseline and should be built/tested on the target phone before release.

## Build

Open this repository in Android Studio (recent stable version), allow Gradle sync, then run the `app` configuration on a physical device.

## Next configuration needed

1. The destination email address for notifications.
2. Preferred cloud storage/backend (or approval to use a managed backend).
3. Whether recordings should be uploaded only on Wi-Fi, or on mobile data too.

Do not put SMTP passwords, API keys, signing keys, or cloud service credentials in this repository. Store secrets in backend environment variables or a secure secret manager.

## Privacy

Recordings can contain highly sensitive personal information. Use encryption in transit and at rest, authenticated access, short-lived download links, retention controls, and a clear deletion process before enabling production uploads.
