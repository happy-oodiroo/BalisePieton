# Pedestrian Beacon (`Balise Piéton`)

**English** | [Français](README.fr.md) | [العربية](README.ar.md)

A lightweight, standalone Android application that turns your smartphone's LED camera flash into a **nighttime pedestrian visibility strobe beacon** (Android 7.0+ / API 24 → Android 15 / API 35, zero external dependencies).

## Features (v1.7)

- **Pinned Power Button Header** with animated amber pulse halo and live status pill above **2 clean tabs** (*Control* / *Settings*).
- **Blink Frequency & Light Modes:**
  - **Steady** light or adjustable strobe from **1 Hz to 15 Hz** (slider, `−`/`+` step buttons, and presets: `Steady`, `2 Hz`, `5 Hz`, `10 Hz`).
  - **Double Flash** mode (bicycle / aviation beacon burst rhythm for higher visibility with less LED heat).
  - **SOS** Morse code distress signal (`··· --- ···`).
- **Flash Power & Pulse Duration:**
  - Automatically uses the maximum hardware LED power (with hardware dimming levels on Android 13+ when supported by the device).
  - **Flash pulse duration** slider (`10%` to `90%`) that works on every Android device (regular strobe and Double Flash).
- **Quick Access:**
  - **Home Screen Widget** (`ON/OFF`, live status, and `−`/`+` frequency buttons).
  - **Android Quick Settings Tile** (*Quick Settings* panel toggle, even from the lock screen).
  - **Shake to Toggle** with 3 strength levels (*Light*, *Medium*, *Strong* anti-pocket).
  - Optional **Auto-start on launch**.
  - **Volume Button Controls**: short press (`±1 Hz`), long press (`ON/OFF`).
  - **Black Screen Mode** (pure OLED black battery saver; double-tap to exit).
- **Background Operation & Protection:**
  - Foreground service with an active notification (including a **STOP** action).
  - **Operational Auto-stop Timer** (`Off`, `5`, `10`, `15`, `30`, `60 min`) with live countdown (`MM:SS`).
  - **Configurable Battery Safety Cutoff** (`5%` to `50%`, ignored while charging).
- **Themes & Multilingual Support:**
  - **Dark**, **Light**, or **System** appearance (automatically synced with the home screen widget).
  - **7 Languages**: English (default fallback), Français, العربية (full RTL), Español, Português, Deutsch, Italiano.

## Project Structure

```text
app/src/main/
├── AndroidManifest.xml
├── java/com/balisepieton/flash/
│   ├── MainActivity.java          # 2-tab UI, volume keys, animations, live countdown
│   ├── StrobeController.java      # Camera2 LED control (Hz, pulse duration, Double Flash, SOS)
│   ├── StrobeService.java         # Foreground service, auto-stop timer, battery guard, notification
│   ├── BaliseWidgetProvider.java  # Home screen AppWidget provider
│   ├── BaliseTileService.java     # Android Quick Settings TileService
│   ├── ShakeDetector.java         # Accelerometer shake detection (3 sensitivity levels)
│   ├── ThemeHelper.java           # Dark / Light / System theme helper
│   └── LocaleHelper.java          # Runtime locale switching + RTL support
└── res/
    ├── drawable/                  # Vector icons and styled shapes
    ├── layout/                    # activity_main.xml, widget_balise.xml
    ├── mipmap-*/                  # Adaptive and PNG launcher icons
    ├── values*/                   # Translations (EN, FR, AR, ES, PT, DE, IT) & themes
    └── xml/                       # balise_widget_info.xml
```

## Build the APK

Requirements: JDK 11+ and Android SDK (`build-tools` 35.0.0 + `platforms/android-35`).

```bash
export ANDROID_HOME=/path/to/android-sdk
./build_apk.sh
```

The script compiles, aligns, signs, and verifies `BalisePieton.apk` at the project root (a local keystore is generated automatically in `build/balise-release.jks` if absent).

## CI/CD & Automatic Releases

This repository uses GitHub Actions for continuous verification and automated APK releases:

- **Pull Requests (`main` / `release`) & pushes to `main`** (`.github/workflows/ci-verify.yml`): validates XML resources and all 7 translation files (`./scripts/verify_project.sh`), compiles a preview APK, and uploads it as a downloadable workflow artifact.
- **Merging a PR (or pushing) to branch `release`** (`.github/workflows/release.yml`): builds the production-signed APK using GitHub Actions Secrets (`ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`), resolves the next version tag from `AndroidManifest.xml` (auto-incrementing `v1.7` → `v1.7.1` → `v1.7.2` if the tag already exists), and publishes a **GitHub Release** with `BalisePieton-v<version>.apk` and `SHA256SUMS.txt`.

## Safety Note

Intended for pedestrian nighttime visibility: signal your presence to drivers without aiming the flash directly into their eyes.
