# UnboundWatch

**English** · [Українська](README.uk.md) · [Español](README.es.md) · [Deutsch](README.de.md) · [Français](README.fr.md)

An independent, offline Android companion for the Blackview X20. This development build can scan for Bluetooth LE devices, list their services and request a battery reading. A step counter is available on devices exposing a compatible characteristic.

**First X20 test.** UnboundWatch displayed battery and step readings on a Blackview X20 running `MOY-J602-2.0.0`. Accuracy, reconnection and first-time setup without Iowolite still need testing.

## Try it

1. Use an Android 8.0+ phone with Bluetooth LE. Keep the existing pairing, stop Iowolite and wake your watch.
2. Tap **Find my watch**, grant Nearby devices access and select your X20. Android 8–11 requires location permission and location services for discovery.
3. Check the percentage and timestamp. **Refresh** requests a new reading. **Read steps (experimental)** appears after a successful battery read if the step characteristic is readable.
4. Use the top-right menu to switch languages or return to the system default.

The app closes the BLE connection when it leaves the foreground. It keeps readings in memory, requests no Internet permission and makes no changes to watch settings. It does not yet sync history, sleep or heart rate.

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

[Roadmap](ROADMAP.md) · [Protocol notes](docs/protocol.md) · [Device checklist](docs/device-tests.md)
