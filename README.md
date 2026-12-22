# MyRide Compare

Android e-hailing fare aggregator using Accessibility Services for **Grab**, **Bolt**, **Maxim**, and **inDrive** (Malaysia).

## Features
- **One-shot fare comparison**: Enter pickup (or use current GPS) and destination once; cycles through installed apps and compares standard car fares (`RM` / `MYR`).
- **Live place autocomplete**: Free GPS-biased place search powered by Photon (OpenStreetMap) with Android `Geocoder` fallback (no API key needed).
- **Safe booking handoff**: Tap any fare result to switch to that app and stop at the confirmation screen for manual booking.
- **Distance-aware matching**: Prefers nearby autocomplete results and strips invisible Unicode formatting characters (e.g. Maxim `RM\u200E19`).
- **In-app calibration inspector**: Capture live UI nodes and override selectors if an app updates its layout.

## Build
```bash
./gradlew assembleDebug
```
Requires JDK 17/21 and Android SDK 34.

## Setup on Android / One UI
1. Install `app-debug.apk`.
2. Open **Settings → Apps → MyRide Compare → ⋮ → Allow restricted settings**.
3. Open **Settings → Accessibility → Installed apps → MyRide Compare Automator → Turn on**.
