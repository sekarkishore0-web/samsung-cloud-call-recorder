# Call Recorder Pro

A consent-first Android companion for managing call recordings already saved by Samsung Phone.

## Current app features

- Import one audio file or select a Samsung recordings folder using Android's Storage Access Framework.
- Scan the selected folder and nested folders for common audio formats.
- Keep a private, app-owned history of selected recording URIs.
- Play a selected recording using an installed Android audio player.
- Remove individual entries or clear the app list without deleting the original audio.
- No broad storage permission is requested.

## Samsung Galaxy F23 5G

Target device: Samsung Galaxy F23 5G (SM-E236B), Android 14 / One UI 6.1.

On the phone, open Samsung My Files and locate the folder where Samsung Phone saves call recordings. In Call Recorder Pro, choose **Import Samsung recordings folder**, then select that folder in Android's folder picker. Depending on firmware and region, the folder may be named **Call** or **Recordings**.

The app retains read access only to the folder selected by the user. If Samsung stores recordings in a protected location that Android does not expose through the folder picker, select the individual audio files with **Add file** instead.

## Important Android limitation

This app is a recordings library/importer, not a replacement dialer and not a cellular call-capture engine. It does not secretly record calls, hide recording indicators, bypass consent, or defeat Android/Samsung restrictions. Recording availability depends on device, firmware, region, dialer and applicable law. Use Samsung's supported call-recording feature where available and obtain required consent.

## Current test scope

- Native Kotlin Android app using Jetpack Compose.
- Android Storage Access Framework folder and audio-file pickers.
- Persistent user-granted URI access.
- Audio metadata/duration display and playback handoff.
- Cloud tab is a placeholder; cloud sign-in, upload, and remote playback are not connected.
- No background call recording and no app-generated recording notifications.

## Build

Open this repository in a recent stable Android Studio, allow Gradle sync, then run the `app` configuration on a physical device. The GitHub Actions debug APK workflow currently runs on pushes to `main`.

## Privacy

Call recordings may contain highly sensitive personal information. Obtain required consent, restrict device access, and use encryption and retention controls before enabling any cloud backup.
