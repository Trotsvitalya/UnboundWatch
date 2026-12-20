# Blackview X20 hardware checklist

Status — awaiting the first physical test. A successful build or a battery reading from another BLE device does not establish X20 compatibility.

1. Note the watch firmware and Android version. Keep the current pairing and stop Iowolite. Do not reset the watch.
2. Disable Wi-Fi and mobile data. Leave Bluetooth on. On Android 8–11, enable location services for BLE discovery.
3. Open UnboundWatch and tap **Find my watch**. Grant the requested permission, wake the watch and select the correct device. The scan lists other BLE devices too.
4. Compare the percentage with the watch display. Tap **Refresh** after a few seconds. Check that the time advances. Expand **Bluetooth services** and note whether `0000180f-0000-1000-8000-00805f9b34fb` appears.
5. Disconnect, restart the app and read again. Then toggle Bluetooth off and on and repeat. Keep the app in the foreground while reading.
6. Test denied permissions and disabled Bluetooth. Check that a previous value is never presented as a fresh reading.
7. Switch languages in the top menu. Check the scan, permission, error and battery messages. Select the system default to restore the device language.
8. If **Read steps (experimental)** appears after a battery read, compare it with the watch before and after a walk. Repeat across midnight before treating this value as a daily total. Record missing support separately from a zero count.

| Run | Firmware | Android | Watch % | App % | Fresh time | Result or error |
| --- | --- | --- | --- | --- | --- | --- |
| Existing pairing | — | — | — | — | — | Pending |
| App restart | — | — | — | — | — | Pending |
| Bluetooth restart | — | — | — | — | — | Pending |

First-time setup without Iowolite remains a separate question. Test only with an already unpaired device. Share only relevant service UUIDs and the error message. Remove device addresses, names of nearby devices and any personal information from screenshots.
