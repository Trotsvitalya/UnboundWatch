# UnboundWatch

**English** · [Українська](README.uk.md) · [Español](README.es.md) · [Deutsch](README.de.md) · [Français](README.fr.md) · [Polski](README.pl.md)

An independent Android companion for the **Blackview X20**. Connect over Bluetooth Low Energy, check battery and activity, explore sleep history, and install watch faces. Bluetooth sync, charts and local history work without an account.

[**Download APK**](https://github.com/Trotsvitalya/UnboundWatch/releases/download/v0.3.17-dev/UnboundWatch-0.3.17-dev.apk) · [**0.3.17 development release**](https://github.com/Trotsvitalya/UnboundWatch/releases/tag/v0.3.17-dev) · [**Screenshots**](docs/screenshots/README.md) · [**Changelog**](CHANGELOG.md)

## What you can do

| Area | Features |
| --- | --- |
| Home and connection | Battery and steps, last sync, reconnect, optional background sync and Android widget. |
| Health | Day, week, month and year charts with value scales, maximums, averages and tap-to-inspect readings. Daily step and calorie goals set their chart limits. |
| Sleep | Tap a phase for its time and duration. Browse recorded nights or request up to six earlier nights from the watch. |
| Watch faces | Browse the MoYoung catalogue, download compatible faces, inspect a local BIN, or design a photo face with cropping, shading, an accent ring and optional watch fields. GIF preview lets you choose a still frame for the watch. |
| Phone features | Selected notifications, weather refresh, media controls, camera shutter with a preview open, and an Android Bluetooth pairing shortcut for calls. |
| Settings and data | Graphite, light and AMOLED themes, six languages, CSV and JSON exports, GPS walk history with GPX export, and optional Health Connect, Tasker and Home Assistant integrations. |

## Screenshots

<a href="docs/screenshots/x20-connection-uk.png"><img src="docs/screenshots/x20-connection-uk.png" width="220" alt="UnboundWatch displaying battery level and Bluetooth services for a connected X20"></a>
<a href="docs/screenshots/watch-faces-uk.png"><img src="docs/screenshots/watch-faces-uk.png" width="220" alt="MoYoung catalogue and local watch face tools in UnboundWatch"></a>

These are captures from earlier Ukrainian builds. The [full gallery](docs/screenshots/README.md) also contains the dark design reference for Home, Sleep and the watch face studio.

## Get started

1. Download the APK under **Assets** on the [development release](https://github.com/Trotsvitalya/UnboundWatch/releases/tag/v0.3.17-dev). Install it on an Android 8.0 or later phone with BLE support.
2. Keep the existing watch pairing. Close the other companion app, wake the X20 and choose **Home → Find my watch**. Grant Bluetooth permission. On Android 8–11, enable location services for BLE discovery.
3. Select your X20 and tap **Refresh** to check battery and steps. Start with read-only sync.
4. Open **Health** for charts or **Watch → Watch faces** for the catalogue and photo editor. Compatible watch commands require a separate opt-in.

The APK is a debug-signed development build. An in-place upgrade must have the same application ID and signing key. Export a JSON backup before replacing an installation signed with a different key. See [installation and troubleshooting](docs/installation.md).

## Compatibility and status

| Item | Status |
| --- | --- |
| Phone | Android 8.0+ (API 26), with Bluetooth Low Energy. Health Connect step export uses Android 14+. |
| Watch with field reports | Blackview X20, firmware `MOY-J602-2.0.0`. The app also recognizes the reported `J6O2` spelling for compatible face transfers. |
| Observed on an X20 | Battery and steps, catalogue face installation and custom photo face installation. Earlier field reports cover selected phone features. |
| Needs more testing | Other hardware revisions, initial setup without a previous pairing, measurement accuracy, sustained background operation and scheduled sensor reads. |

Watch functions vary by firmware and hardware revision. See [feature status](docs/0.3.md), [watch face compatibility](docs/watch-faces.md) and the [device checklist](docs/device-tests.md).

## Data and connections

Readings and GPS walk history are stored on the phone. The app can export health readings as CSV or JSON and routes separately as GPX. Weather, the face catalogue, a firmware availability check, and a user-configured Home Assistant webhook use network connections. See [data, permissions and external services](docs/privacy.md).

## Build and contribute

Use JDK 17, Android SDK Platform 34 and Build Tools 34.0.0. Set `ANDROID_HOME` or configure `sdk.dir` in `local.properties`.

| Platform | Command |
| --- | --- |
| Windows PowerShell | `.\gradlew.bat assembleDebug testDebugUnitTest lintDebug` |
| Linux or macOS | `./gradlew assembleDebug testDebugUnitTest lintDebug` |

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

[Contributing](CONTRIBUTING.md) · [Roadmap](ROADMAP.md) · [Protocol notes](docs/protocol.md) · [Report an issue](https://github.com/Trotsvitalya/UnboundWatch/issues/new/choose)

UnboundWatch is an independent project. Contact the repository owner about source licensing and reuse.
