# SoundMasterPro DJ v3 — Futuristic Compact UI

## UI update
- Replaced the single-screen DJ landing view with a five-section Compose shell:
  - Overview
  - Equalizer
  - Bass & Volume
  - Effects
  - Devices
- Added a compact futuristic header with DSP status, output-device summary, sample-rate/playback status, live visualizer permission shortcut, and master DSP power control.
- Added a compact five-item bottom navigation bar.
- Updated the shared palette to AMOLED black, electric cyan, violet, and magenta.
- Reduced shared panel padding and screen spacing for compact layouts.

## Existing audio functionality retained
The UI is wired to the existing `StudioViewModel` and screen implementations. The update does not replace the native C++ DSP engine, audio player, preset storage, system audio effects, telemetry, equalizer math, or device discovery.

## Build
The repository already contains `.github/workflows/build-apk.yml`. Push the project to the `main` branch or manually run **Build SoundMasterPro APK** from GitHub Actions. The workflow runs unit tests, assembles the debug APK, and uploads `SoundMasterPro-debug-apk`.

Expected APK output:
`app/build/outputs/apk/debug/app-debug.apk`

## Local verification note
This source package was updated, but a local Android build could not be executed in the current environment because Gradle/Android SDK tooling is not installed. Use the included GitHub Actions workflow for the actual Android compile and APK verification.
