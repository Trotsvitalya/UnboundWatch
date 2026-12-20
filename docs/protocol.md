# X20 protocol notes

These notes combine static observations from Iowolite `com.band.iowofit` version `v1.0.3-6` (20658) with a [first hardware report](device-tests.md) from a Blackview X20 running `MOY-J602-2.0.0`.

The analysis used [JADX](https://github.com/skylot/jadx) 1.5.7 on the base APK, without resources. It reported 173 errors across the application. The specific paths below were readable. Obfuscated names are version-specific. The app builds independently of the original APK and its libraries.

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
- UnboundWatch performs explicit reads only. It rejects malformed values using the [Bluetooth Battery Service range](https://www.bluetooth.com/wp-content/uploads/Files/Specification/HTML/BAS_v1.1/out/en/index-en.html), clears stale results and does not enable notifications or write watch settings.

## Experimental current steps

The library's `syncStep()` uses the same read queue with selector 16. The service index maps that selector to `FEEA` / `FEE1`. The response parser (`f5.f0`) reads groups of three bytes. Its integer helper in `com.crrepa.h1.c` interprets the first byte as the least significant.

UnboundWatch checks the Bluetooth base UUID forms `0000feea-0000-1000-8000-00805f9b34fb` and `0000fee1-0000-1000-8000-00805f9b34fb`. It accepts 9- and 12-byte frames and uses only bytes 0–2 as an unsigned little-endian count. A synthetic example of 10,000 steps is `10 27 00 00 00 00 00 00 00`. Other frame lengths, the remaining fields, day rollover and history remain unverified.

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

Iowolite's firmware presenter checks the MoYoung `/v2/upgrade/factory` endpoint. A separate, one-time check of that endpoint and its legacy counterpart for `MOY-J602-2.0.0` returned code `300012` with no download URL. This only describes the offer at the time of the check. UnboundWatch makes no network requests and has no flashing functionality.

## Scope of verification

Unit tests exercise synthetic payloads, including all single-byte battery values. The first report confirms displayed readings. Raw frames, accuracy, required bonding, extra setup and differences between firmware versions remain unverified.
