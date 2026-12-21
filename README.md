# UnboundWatch

**English** · [Українська](README.uk.md) · [Español](README.es.md) · [Deutsch](README.de.md) · [Français](README.fr.md) · [Polski](README.pl.md)

**0.3.1 safety update** — An X20 restarted after weather and notification transfers. Keep both off if this happened to your watch. Each connection starts in read-only mode. Forwarding requires a compatible connection and a message size limit from the watch.

**0.3.2** adds **Remember controls for this watch** and **Keep connected in background** in **Watch**. Open **Watch → Camera** and keep the preview open while pressing the shutter on the X20. Enable **Resume forwarding after reconnection** in **Alerts** if you want forwarding to resume automatically.

**0.3.3** adds a 30, 60 or 180 minute weather schedule in **Watch → Weather**, per-app rules and quiet hours in **Alerts**, and connection details in **Home**. **Watch → Camera** has 3 and 10 second timers. **Health → Walk history** keeps completed routes on the phone and exports GPX.

**0.3.4** adds readback for installed watch faces and a local preview gallery in **Watch → Watch faces**. The gallery can inspect a BIN header from an existing file. See the [X20 watch face notes](docs/watch-faces.md) for what the catalogue and cache reveal.

**0.3.5** adds local BIN installation for the detected JieLi X20 variant. Open **Watch → Watch faces → Local watch face files** with the watch connected. The app checks the board, template and block size before sending the file. See [supported files and transfer status](docs/watch-faces.md).

**0.3.6** restores categories and previews from the current MoYoung catalogue for the X20.

**0.3.7** lets you select a MoYoung watch face, download its BIN in the app, and install it after the connected watch passes compatibility checks.

**0.3.8** handles X20 units that return the file block size during the first compatibility query. A live template match is still required before sending the BIN.

**0.3.9** reads JieLi template IDs and the watch’s package size limit when the legacy watch face query returns an empty reply.

**0.3.10** matches Iowofit’s 20 ms spacing between file writes and reports the reason if a watch face transfer stops.

**0.3.11** adds a sleep timeline in **Health → Sleep**. Tap a phase to see its time and duration, or browse earlier synced nights. This release also corrects the order of the checksum bytes returned by the `JLQFNIPC1.0` X20 during watch face installation.

**0.3.12** requests up to six previous nights from the watch and opens details for each sleep phase and health reading. In **Health**, read the watch’s measurement interval to configure scheduled heart rate or SpO₂ measurements where supported. Sync the saved readings to see them in the charts.

**0.3.13** shows measurements and sleep intervals directly on the selected chart marker. For the reported JieLi X20 revision, a catalogue install sends the selected face ID after the CRC check, activates the catalogue slot, and reads back both values.

**0.3.14** adds a photo face builder in **Watch → Watch faces** with a round preview, clock color and position, and two optional fields. The supported X20 reports its photo format before the app sends the image. **Watch → Bluetooth calls** opens Android’s pairing settings.

**0.3.17** labels Health charts with a value scale, the maximum and the average. Daily step and calorie goals set the top of their charts.

**0.3.16** adds a graphite dashboard with connection status, battery and a daily step chart. Open a dedicated Sleep screen to explore past nights and tap sleep phases. The watch face studio groups background, composition and text settings and keeps the X20 install button within reach.

**0.3.15** adds background presets, drag and zoom, quarter-turn rotation, shading, an accent ring and custom colors to the photo face builder. Preview a GIF and select a frame to install as the X20 background.

UnboundWatch 0.3 is an independent Android companion for the Blackview X20. Bluetooth sync, charts and local history work without an account. Weather, watch face previews, update checks and Home Assistant are optional online tools.

**Device status** — The previous build displayed battery and step readings on a physical X20 with `MOY-J602-2.0.0`. The new commands, timing, measurement units and first-time setup still need hardware testing.

## Try it

1. On Android 8 or later, keep the current pairing, stop Iowolite and wake your X20. Tap **Find my watch**, grant Bluetooth access and select your device. On Android 8–11, enable location services for discovery.
2. **Sync** reads battery and steps together. **Health** displays the latest reading per interval. The distance, calories and sleep values are experimental.
3. Leave experimental controls off for a read-only check. **Watch** shows device information.
4. **Alerts** forwards only selected apps after you enable notification access. **More** includes language, themes, optional five-minute sync, backup and diagnostics.

## Data

Readings are stored in a local SQLite database. Save JSON to restore later or CSV for analysis. Exported files contain personal data. Network requests require a user action. A firmware check sends your Bluetooth address and firmware version to MoYoung. There is no firmware installation.

## Build and test

Use JDK 17, Android SDK Platform 34 and Build Tools 34.0.0. Set `ANDROID_HOME` or configure `sdk.dir` in `local.properties`. The Gradle wrapper is included.

**Windows (PowerShell)**

```powershell
.\gradlew.bat assembleDebug testDebugUnitTest lintDebug
```

**Linux / macOS**

```sh
./gradlew assembleDebug testDebugUnitTest lintDebug
```

The development APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

[Roadmap](ROADMAP.md) · [Protocol notes](docs/protocol.md) · [Device checklist](docs/device-tests.md) · [0.3](docs/0.3.md)
