# Install and connect

## Install the development APK

1. Open the [0.3.17 development release](https://github.com/Trotsvitalya/UnboundWatch/releases/tag/v0.3.17-dev) on your Android device. Download `UnboundWatch-0.3.17-dev.apk` under **Assets**. GitHub’s source archives contain the project files.
2. Open the downloaded APK and follow Android’s installer. If Android asks, allow installs from the app that opened this file.
3. If you already have a compatible signed build, install over it to keep local data. Before replacing a build that Android reports as signed differently, export **More → Local data → JSON**. JSON restores summary readings. Export any walk routes you want to keep separately as GPX. Sleep intervals stay in the local database.

The GitHub release includes a SHA-256 checksum file for the APK. In PowerShell, run `Get-FileHash .\UnboundWatch-0.3.17-dev.apk -Algorithm SHA256` in the download folder and compare the hash with the release asset.

## Connect your X20

1. Turn on Bluetooth, wake the watch and close the other companion app. Keep an existing Android pairing.
2. Open **Home → Find my watch**, grant the requested permission and select the X20 from the scan results. On Android 8–11, BLE discovery also needs location access and enabled location services.
3. Tap **Refresh** and compare the charge reading to the watch. Check the last sync time before relying on the reading.
4. For supported commands, use the separate control toggle under **Watch**. If you enable **Remember controls for this watch**, the app can negotiate controls again on reconnect.

## Find the main features

| What you want to do | Where to go |
| --- | --- |
| Check the last reading and reconnect | **Home** |
| See the maximum or average | **Health** and select a date range. Tap a dot or bar to see its reading and timestamp. |
| Change the steps and calories chart ceilings | **More → Daily goal** |
| Inspect sleep phases or request earlier nights | **Health → Sleep**. Use **Past nights** for saved data and **Sync** to request data from the connected device. |
| Install a catalogue face | **Watch → Watch faces → MoYoung catalogue**. Select a face, download it, then follow the compatibility and install prompts. |
| Create a photo face | **Watch → Watch faces → Photo face builder**. Choose a background, adjust the composition and clock, then tap **Install on X20**. |
| Keep the watch connected in the background | **Watch → Keep connected in background**. Android shows an ongoing notification. Reopen the app after a force stop. |
| Forward phone notifications | **Alerts**. Enable Android notification access and select the apps and content to forward. |
| Pair for Bluetooth calls | Enable calls on the X20 and open **Watch → Bluetooth calls**. Pair the watch’s audio connection in Android. |

## Troubleshooting

| Symptom | Check |
| --- | --- |
| The X20 does not appear in the scan | Wake it, close the other companion, check Bluetooth permission and retry discovery. |
| An old reading remains on the dashboard | Check the timestamp, open the connection details and try a fresh sync while the watch is nearby. |
| An install button stays disabled | Read the condition shown below the selected face. The device, firmware, link or reported face format may need verification. See [watch face compatibility](watch-faces.md). |
| The watch restarted after a weather or notification command | Keep those commands off, reconnect in read-only mode and, if needed, export **More → Bluetooth log** after a normal sync. |
| Notifications or weather stop after reconnecting | Check the background connection setting and the separate alert or weather schedule controls. |

Use the [hardware checklist](device-tests.md) when reporting a device result. Include the app version, watch firmware and Android version, and remove personal data from logs and screenshots.
