# MyRide Compare

Open-source Android e-hailing fare aggregator using Accessibility Services for **Grab**, **Bolt**, **Maxim**, and **inDrive** (Malaysia).

## Features
- **One-shot fare comparison**: Enter pickup (or use current GPS) and destination once; cycles through installed apps and compares standard car fares (`RM` / `MYR`).
- **Live place autocomplete**: Free GPS-biased place search powered by Photon (OpenStreetMap) with Android `Geocoder` fallback (no API key required).
- **Safe booking handoff**: Tap any fare result to switch to that app and stop at the confirmation screen for manual booking.
- **Distance-aware matching**: Prefers nearby autocomplete results and strips invisible Unicode formatting characters (e.g. Maxim `RM\u200E19`).
- **Settings & Themes**: System / Light / Dark mode, 4 accent colors, per-app toggles, and 1-tap **Auto-Calibrate**.
- **Universal DPI scaling**: All screen-row and suggestion bounds use density-independent pixels (`dp`) so automation adapts across 720p, 1080p, 1440p, and foldable displays.

## Compatibility
- Android 8.0 (`API 26`) through Android 16/17 (`One UI`, `Pixel UI`, `HyperOS`, `ColorOS`, `FuntouchOS`, `OxygenOS`).
- Requires installed versions of any combination of **Grab**, **Bolt**, **Maxim**, or **inDrive** set to English.

## Setup (Sideloaded APK)
1. Download and install the APK from [Releases](https://github.com/fuyumura2ono/MyRide-Compare/releases).
2. **Android 13+ / One UI / HyperOS / ColorOS**: Open **Settings → Apps → MyRide Compare → ⋮ → Allow restricted settings**.
3. Open **Settings → Accessibility → Installed apps → MyRide Compare Automator → Turn on**.
4. Open **MyRide Compare**, enter a destination, and tap **Compare Fares**.

## Build from Source
```bash
./gradlew assembleDebug
```
Requires JDK 17 or 21 and Android SDK 34.

## License
Released under the [MIT License](LICENSE).
