# Contributing

English is the primary language for issues, commits and technical documents. Reports in Ukrainian, Spanish, German, French and Polish are welcome.

## Report a problem

Use [GitHub Issues](https://github.com/Trotsvitalya/UnboundWatch/issues/new/choose). Include the app build, Android version, watch model, firmware, what you tried, and what happened. For a graph issue, include the metric and selected period. For a connection or watch face issue, include the last message you saw and whether the watch stayed connected.

Please remove names, device addresses, webhook URLs, location, notification contents and private readings before attaching a screenshot or diagnostic export. If the watch restarted, a log from a later read-only connection is sufficient.

## Work on the app

1. Install JDK 17, Android SDK Platform 34 and Build Tools 34.0.0. Point `ANDROID_HOME` or `local.properties` to the SDK.
2. Follow the [build commands](README.md#build-and-contribute). Run unit tests and Android lint before opening a pull request.
3. Add user-facing strings to the default and five translated resource directories. Use sample values for screenshots and test fixtures.
4. Describe which checks ran in the PR and which watch behavior was confirmed on hardware. Check the [device checklist](docs/device-tests.md) for a repeatable starting point.

## Code map

The app is in `app/src/main`, with Kotlin tests in `app/src/test`.

| Area | Main files |
| --- | --- |
| Screens and navigation | `MainActivity.kt`, `Dashboard.kt`, `SleepStages.kt`, `Options.kt` |
| Watch connection and protocol | `WatchModel.kt`, `WatchLink.kt`, `Protocol.kt`, `HealthSync.kt` |
| Watch faces | `WatchFaces.kt`, `Catalogue.kt`, `PhotoFaceBuilder.kt`, `FaceUpload.kt` |
| Local storage and phone integration | `Journal.kt`, `PhoneBridge.kt`, `WeatherUpdates.kt`, `RemoteCamera.kt` |
| Translations | `app/src/main/res/values` and the corresponding locale directories |

See the [roadmap](ROADMAP.md), [watch face notes](docs/watch-faces.md) and [protocol notes](docs/protocol.md) for device-specific context.
