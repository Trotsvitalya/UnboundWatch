# X20 protocol notes

These notes combine static observations from Iowolite `com.band.iowofit` version `v1.0.3-6` (20658) with a [first hardware report](device-tests.md) from a Blackview X20 running `MOY-J602-2.0.0`.

The analysis used [JADX](https://github.com/skylot/jadx) 1.5.7 on the base APK, without resources. It reported 173 errors across the application. The specific paths below were readable. Obfuscated names are version-specific. The app builds independently of the original APK and its libraries.

## Sleep history and scheduled measurements

The companion requests the previous two sleep records with `33 03` and `33 04`. Replies use the same prefix followed by stage, hour and minute triplets. It also requests `B6 01 <day>` for day offsets 1 through 6. These replies echo the selector and offset before two-byte little-endian records with the stage in the low four bits, hour in the next six bits and minute in the high six bits. UnboundWatch accepts both forms and uses the triplet reply when both formats contain valid readings for the same night during one sync. The companion advances the local reference date at 20:00 for both current and past sleep.

Heart rate uses `2F` for the interval readback and `1F <interval>` to set it. SpO₂ uses `8E` for readback and `7E <interval>` to set it. For these settings a byte of zero disables the schedule and a positive byte counts five-minute units. The app waits for an interval reply before enabling edits and reads the setting again after a write. Stored heart rate uses `B6 02 <day> <page>` (days 0 and 1, pages 0 through 3). Stored SpO₂ uses `3C <page>` (pages 0 through 3 for today, 4 through 7 for yesterday). Both record series use five-minute slots. Availability of these commands, retained nights and schedule readback on the Blackview X20 remain to be verified on hardware.

## Connection

The companion's `BandConnectService` invokes a connection manager (`com.crrepa.band.my.ble.band.connect.f`). That manager looks up the device by address with `getBleDevice`, invokes `CRPBleDevice.connect()` and registers a connection listener. The BLE transport uses a direct LE connection. The library indexes characteristics after service discovery.

UnboundWatch lets the user choose a device. It uses [Android GATT service discovery](https://developer.android.com/develop/connectivity/bluetooth/ble/transfer-ble-data), checks the read property and allows one outstanding read. It times out each connection, discovery or read after 15 seconds. The scanner stops after 12 seconds or on selection. A name containing X20 is only a sorting hint.

## Battery

| Item | Identifier or format |
| --- | --- |
| Battery Service | `0000180f-0000-1000-8000-00805f9b34fb` |
| Battery Level | `00002a19-0000-1000-8000-00805f9b34fb` |
| Value | Exactly one byte, 0 to 100 inclusive. Example — `4B` means 75%. |
| Optional notification descriptor | `00002902-0000-1000-8000-00805f9b34fb` |

- In the library, `queryDeviceBattery()` queues a read. Internal selector 18 maps to the Battery Level characteristic in `com.crrepa.q.b` and `com.crrepa.m.e`. The latter calls Android's `readCharacteristic` and forwards the first byte to the battery listener.
- `setDeviceBatteryListener()` registers a local callback. `subscribeDeviceBattery()` follows a separate path through the notification descriptor. Internal queue selectors are local dispatch values. They are never sent as battery commands.
- Battery reads are explicit. The parser enforces the [Bluetooth Battery Service range](https://www.bluetooth.com/wp-content/uploads/Files/Specification/HTML/BAS_v1.1/out/en/index-en.html). Optional watch controls use separate characteristics.

## Experimental current steps

The library's `syncStep()` uses the same read queue with selector 16. The service index maps that selector to `FEEA` / `FEE1`. The response parser (`f5.f0`) reads groups of three bytes. Its integer helper in `com.crrepa.h1.c` interprets the first byte as the least significant.

UnboundWatch checks the Bluetooth base UUID forms `0000feea-0000-1000-8000-00805f9b34fb` and `0000fee1-0000-1000-8000-00805f9b34fb`. It accepts 9- and 12-byte frames and uses bytes 0–2 as an unsigned little-endian count. The following three-byte groups are interpreted as distance in metres and calories pending confirmation on the X20. A synthetic example of 10,000 steps is `10 27 00 00 00 00 00 00 00`. Other frame lengths, the remaining fields, day rollover and history remain unverified.

## Services observed on MOY-J602-2.0.0

The reported session listed nine services using the Bluetooth base UUID. Service discovery alone does not establish which characteristics support reads or notifications.

| Short UUID | Observation |
| --- | --- |
| `1800`, `1801` | Generic Access and Generic Attribute |
| `180A` | Device Information. The companion library looks for Software Revision String (`2A28`). Reading this value on the X20 remains untested. |
| `180D` | Heart Rate. No measurements verified. |
| `180F` | Battery Level read succeeded. |
| `FEEA` | Experimental step read succeeded. |
| `190E`, `AE00`, `FEE7` | Present. Their roles on this firmware are unverified. |

## Firmware availability

The [DaFlasher discussion](https://github.com/atc1441/DaFlasherFiles/issues/7) describes obtaining a vendor update package for other watches. The package comes from a server. It cannot establish the exact contents of a watch's flash memory.

Iowolite's firmware presenter checks the MoYoung `/v2/upgrade/factory` endpoint. A separate, one-time check of that endpoint and its legacy counterpart for `MOY-J602-2.0.0` returned code `300012` with no download URL. This only describes the offer at the time of the check. The update check in 0.3 is optional and sends the watch address and version to MoYoung over HTTPS. This client cannot flash firmware.

## Experimental control channel

Each connection starts with reads only. Experimental controls require opt-in, a known manufacturer string (180A / 2A29) and a successful FEE3 subscription. Since 0.3.2, the user can remember opt-in for the same Bluetooth address, manufacturer profile and reported firmware revision. The app renegotiates the connection before accepting commands. FEE2 carries writes under FEEA. Each frame has a three-byte prefix, total length, opcode and payload. The client validates the full batch before queueing and sends each frame in **one** GATT write. It never splits oversized frames.

- `MOYOUNG` uses `FE EA 10` with a 20-byte ceiling. Weather, notifications and music text are blocked.
- `MOYOUNG-V2` and `MOYOUNG-V3` require a negotiated capacity above 20 bytes and use `FE EA 20`. Capacity is `min(MTU, 250) - 3`, rounded down to a multiple of four.
- Weather requires capacity of at least 28 bytes. Current conditions and the seven-day forecast are separate commands. Notifications require at least 24 bytes of capacity and a valid message limit in the `BB 0B` response. The app removes unsupported characters and truncates UTF-8 at character boundaries.
- Weather and text writes have an 800 ms cooldown. Disconnecting clears the queue and active authorization. Notification forwarding resumes only with separate opt-in and a fresh message size limit. Transport success cannot establish firmware compatibility.

These are conservative client rules. The cause of the reported restarts remains unconfirmed.

## Scope of verification

Unit tests exercise synthetic payloads, including all single-byte battery values. The first report confirms displayed readings. Raw frames, accuracy, required bonding, extra setup and differences between firmware versions remain unverified.
