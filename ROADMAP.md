# UnboundWatch roadmap

Build an offline Android companion for the Blackview X20. English is the working language of this repository. Keep the app and README available in English, Ukrainian, Spanish, German and French.

## 0.1 · Understand the battery protocol

- [x] Identify the Android package, version, Bluetooth library and relevant APIs.
- [x] Trace battery reads and subscriptions from the app to the GATT operation.
- [x] Document service identifiers, expected data and open questions in [Protocol notes](docs/protocol.md).

## 0.2 · Prove the connection on a watch

- [x] Build a Kotlin and Compose client with a separate application ID.
- [x] Add permission handling, a bounded scan, manual device selection and GATT discovery.
- [x] Implement a read-only battery screen with explicit failure states and timestamps.
- [x] Confirm a battery read and an experimental step read on a physical X20 running `MOY-J602-2.0.0`.
- [ ] Compare three fresh reads with the watch display using [the device checklist](docs/device-tests.md).
- [ ] Record existing-pairing results separately from first-time setup. Keep the existing pairing intact.

**Decision point.** If the watch needs vendor setup, document that dependency before promising an independent setup flow. If the battery read fails, compare service discovery results and check supported vendor SDK options before adding more commands.

## 0.3 · Offline MVP

- [x] Add an experimental read for the current step count when the characteristic is available.
- [ ] Verify step synchronization before and after a walk and across midnight.
- [ ] Display the step total, battery and last sync on one screen.
- [ ] Store daily totals in Room. Repeated syncs must replace the daily total without double counting.
- [ ] Test offline restart, stale readings, permission loss, reconnection and local history deletion.

## 0.4 · History and preferences

- [ ] Verify the time format and history range of step, heart rate and sleep records independently.
- [ ] Chart day and week views, including missing samples, time-zone changes and overnight sleep.
- [ ] Only after read operations are stable, offer opt-in time and step-goal updates and verify them on the watch.

## 1.0 · Daily use

- [ ] Run a seven-day device trial covering phone and watch battery drain, sync and reconnection.
- [ ] Extend automated tests to partial records, day boundaries and duplicate history.
- [ ] Verify clean installation and upgrades with preserved data. Review permissions and logs.
- [ ] Publish a signed build, setup instructions and a compatibility matrix. Keep signing keys private.

## Later

Evaluate background sync, per-app notifications, data export, Home Assistant and compatible watch faces separately. Firmware updates and call control are outside version 1.0.
