# Data and permissions

## Stored on your phone

- Readings and synced sleep timelines go into a local SQLite database. Walk history stores recorded route coordinates and timings. Connection preferences, goals and alert rules stay in app settings.
- JSON exports contain restorable summary readings. CSV exports are for analysis. Export routes separately as GPX. Treat these files as personal data.
- Android grants the listener access to incoming notifications. UnboundWatch applies app rules locally to decide what to forward over Bluetooth. The local journal keeps readings and routes.
- Bluetooth diagnostic exports contain device and connection metadata, firmware and operation status. Review exports and screenshots before sharing them.

## Android permissions

| Permission or access | Purpose |
| --- | --- |
| Bluetooth and Nearby devices | Find, connect to and communicate with the watch. |
| Location | BLE discovery on older Android versions and foreground GPS walks. |
| Notifications | Show optional sync and alert notifications. |
| Notification access | Read selected phone notifications for watch forwarding and supported media actions. This is separate from permission to show notifications. |
| Camera | Capture a photo when the watch triggers the in-app camera preview. |
| Calendar | Read upcoming events when you choose to transfer a calendar reminder. |
| Health Connect step write | Export today’s step total when requested on Android 14 or later. |

## Optional connections

| Feature | What it shares |
| --- | --- |
| Open-Meteo weather | City query for geocoding and coordinates for forecast requests. An enabled schedule repeats those requests automatically. |
| MoYoung watch face catalogue | The firmware version and supported template information. When you select a face, the app requests its preview or package from the catalogue. |
| MoYoung firmware availability check | Watch Bluetooth address and firmware version when you select the check. It reports availability. |
| Home Assistant webhook | Steps and battery percentage sent to the HTTPS address you enter, when you request it. |
| Tasker | An optional Android broadcast for supported local automations with the most recent steps and battery. |

See the [detailed feature notes](0.3.md#optional-connections) for more about timing, app controls and export scope.
