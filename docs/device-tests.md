# Blackview X20 hardware checklist

## First device report

A user-provided screenshot of UnboundWatch on a physical Blackview X20 shows a connection, nine GATT services, a timestamped battery level and a decoded step count. The owner reported firmware `MOY-J602-2.0.0`. No screenshot, device address or personal readings are stored here.

The report establishes that both read paths returned data in one session. It does not record the phone's Android version, network state, initial pairing conditions or a comparison with the watch display. The repeatability checks below remain open.

## Repeatability checklist

Keep experimental controls and forwarding off throughout. If your watch restarted after receiving weather or notifications, export **More → Bluetooth log** after connecting in read-only mode. Skip any attempt to reproduce the restart.

1. Note the watch firmware and Android version. Keep the current pairing and stop Iowolite. Do not reset the watch.
2. Disable Wi-Fi and mobile data. Leave Bluetooth on. On Android 8–11, enable location services for BLE discovery.
3. Open UnboundWatch and tap **Find my watch**. Grant the requested permission, wake the watch and select the correct device. The scan lists other BLE devices too.
4. Compare the percentage with the watch display. Tap **Sync** after a few seconds. Check that the time advances. Expand **Bluetooth services** and note whether `0000180f-0000-1000-8000-00805f9b34fb` appears.
5. Disconnect, restart the app and read again. Then toggle Bluetooth off and on and repeat. Keep the app in the foreground while reading.
6. Test denied permissions and disabled Bluetooth. Check that a previous value is never presented as a fresh reading.
7. Switch languages in the **More** tab. Check the scan, permission, error and battery messages. Select the system default to restore the device language.
8. After **Sync**, compare the step count with the watch before and after a walk. Repeat across midnight before treating this value as a daily total. Record missing support separately from a zero count.

| Run | Firmware | Android | Watch % | App % | Fresh time | Result or error |
| --- | --- | --- | --- | --- | --- | --- |
| Existing pairing | — | — | — | — | — | Pending |
| App restart | — | — | — | — | — | Pending |
| Bluetooth restart | — | — | — | — | — | Pending |

First-time setup without Iowolite remains a separate question. Test only with an already unpaired device. Share only relevant service UUIDs and the error message. Remove device addresses, names of nearby devices and any personal information from screenshots.
