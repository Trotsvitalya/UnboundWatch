# UnboundWatch roadmap

English is the primary language. The application and README also support Ukrainian, Spanish, German, French and Polish.

## Hardware evidence

- [x] Trace battery and current activity reads in the companion library. See [protocol notes](docs/protocol.md).
- [x] Confirm a battery read and an experimental step read on a physical X20 using the 0.2 prototype and firmware `MOY-J602-2.0.0`.
- [x] Confirm catalogue and photo face installation on the reported X20. See the [watch face notes](docs/watch-faces.md).
- [ ] Repeat the [device checklist](docs/device-tests.md) on 0.3. Record accuracy, reconnection, offline use and initial setup separately.

## 0.3 · Development build

- [x] Implement the five-tab interface, local SQLite history, charts, settings and exports.
- [x] Add optional background sync, watch controls, notifications, GPS, widget and external connections.
- [x] Test synthetic packets, daily counters and battery estimates. See [feature status and limitations](docs/0.3.md).
- [x] Add sleep history, chart markers, value scales and a configurable calorie goal.
- [x] Document the [installation path](docs/installation.md), [permissions and data](docs/privacy.md), and [version history](CHANGELOG.md).
- [ ] Compare decoded distance, calories, pulse, SpO₂, sleep and workout responses with the X20 display.
- [ ] Confirm the watch's FEE2/FEE3 behavior, feature list, time settings, vibration, reminders and notification handling.
- [ ] Test Android permission flows, widget refresh, backup and restore, foreground service, calendar and optional integrations on hardware.

## Next milestones

- [ ] Expand the compatibility matrix for watch face template IDs, dimensions, and transfer modes across firmware and hardware revisions.
- [ ] Validate daily boundaries and history completeness. Measure battery drain and reconnect reliability for seven days.
- [ ] Test clean installs and upgrades, prepare a compatibility matrix and produce a release-signed APK with a privately held key.

Custom firmware, firmware extraction and other research-only features are outside this build.
